using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text;
using LagCheck.WinUI.Diagnostic;

namespace LagCheck.WinUI.Catalog;

public enum CatalogLoadState
{
    Loading,
    Ready,
    Stale,
    Unavailable,
}

public enum CatalogPlatformFilter
{
    All,
    InstalledPc,
    PcAndConsole,
    Mobile,
}

public enum CatalogSortOrder
{
    NameAsc,
    NameDesc,
    LastTested,
}

/// <summary>
/// Regras puras do catálogo remoto: filtro, ordenação, 6 populares na ordem do servidor
/// e formação de lotes de capas (até 12 IDs por chamada). Sem dependência de XAML.
/// </summary>
public static class CatalogLogic
{
    public const int MaxPopularCount = 6;
    public const int MaxArtworkBatchSize = 12;

    public static (string? PlatformKey, bool OnlyInstalled) MapFilterToEngineArgs(CatalogPlatformFilter filter) => filter switch
    {
        CatalogPlatformFilter.PcAndConsole => ("pc_consoles", false),
        CatalogPlatformFilter.Mobile => ("mobile", false),
        CatalogPlatformFilter.InstalledPc => (null, true),
        _ => (null, false),
    };

    public static string MapSortToEngineArg(CatalogSortOrder sort) => sort switch
    {
        CatalogSortOrder.NameDesc => "za",
        CatalogSortOrder.LastTested => "last_tested",
        _ => "az",
    };

    public static CatalogLoadState ResolveLoadState(EngineCatalogSnapshot? snapshot, bool isLoading, bool loadFailed)
    {
        if (snapshot is null)
        {
            return isLoading && !loadFailed ? CatalogLoadState.Loading : CatalogLoadState.Unavailable;
        }

        if (snapshot.Games.Count == 0 && (loadFailed || string.Equals(snapshot.Status, "missing", StringComparison.OrdinalIgnoreCase)))
        {
            return isLoading ? CatalogLoadState.Loading : CatalogLoadState.Unavailable;
        }

        if (string.Equals(snapshot.Status, "stale", StringComparison.OrdinalIgnoreCase) || loadFailed)
        {
            return CatalogLoadState.Stale;
        }

        return CatalogLoadState.Ready;
    }

    /// <summary>
    /// Preserva exatamente os 6 primeiros itens de <c>catalog.snapshot</c> na ordem enviada pelo servidor
    /// (que já entrega os populares ordenados). Nunca reordena.
    /// </summary>
    public static IReadOnlyList<EngineCatalogGame> PickPopularGames(IReadOnlyList<EngineCatalogGame>? snapshotGames, int max = MaxPopularCount)
    {
        if (snapshotGames is null || snapshotGames.Count == 0 || max <= 0)
        {
            return Array.Empty<EngineCatalogGame>();
        }

        var count = Math.Min(max, snapshotGames.Count);
        var result = new List<EngineCatalogGame>(count);
        for (var i = 0; i < count; i++)
        {
            result.Add(snapshotGames[i]);
        }
        return result;
    }

    public static bool MatchesPlatform(EngineCatalogGame game, CatalogPlatformFilter filter, IReadOnlySet<string>? installedCatalogIds = null)
    {
        var keys = game.PlatformKeys ?? Array.Empty<string>();
        return filter switch
        {
            CatalogPlatformFilter.All => true,
            CatalogPlatformFilter.InstalledPc => installedCatalogIds is not null && installedCatalogIds.Contains(game.Id),
            CatalogPlatformFilter.Mobile => keys.Any(k =>
                string.Equals(k, "iphone", StringComparison.OrdinalIgnoreCase)
                || string.Equals(k, "android", StringComparison.OrdinalIgnoreCase)),
            CatalogPlatformFilter.PcAndConsole => keys.Any(k =>
                string.Equals(k, "pc", StringComparison.OrdinalIgnoreCase)
                || string.Equals(k, "playstation", StringComparison.OrdinalIgnoreCase)
                || string.Equals(k, "xbox", StringComparison.OrdinalIgnoreCase)
                || string.Equals(k, "nintendo", StringComparison.OrdinalIgnoreCase)),
            _ => true,
        };
    }

    public static IReadOnlyList<EngineCatalogGame> FilterAndSortLocal(
        IReadOnlyList<EngineCatalogGame> games,
        string? query,
        CatalogPlatformFilter filter,
        CatalogSortOrder sort,
        IReadOnlySet<string>? installedCatalogIds = null,
        IReadOnlyDictionary<string, long>? lastTestedEpochMsByGameId = null)
    {
        var trimmed = (query ?? string.Empty).Trim();
        var normalizedQuery = NormalizeSearchKey(trimmed);

        var filtered = games.Where(game =>
        {
            if (!MatchesPlatform(game, filter, installedCatalogIds))
            {
                return false;
            }

            if (trimmed.Length == 0)
            {
                return true;
            }

            if (game.Name.Contains(trimmed, StringComparison.OrdinalIgnoreCase)
                || game.Id.Contains(trimmed, StringComparison.OrdinalIgnoreCase))
            {
                return true;
            }

            return normalizedQuery.Length > 0 && NormalizeSearchKey(game.Name).Contains(normalizedQuery, StringComparison.Ordinal);
        });

        return sort switch
        {
            CatalogSortOrder.NameDesc => filtered
                .OrderByDescending(g => g.Name, StringComparer.OrdinalIgnoreCase)
                .ThenBy(g => g.Id, StringComparer.Ordinal)
                .ToArray(),
            CatalogSortOrder.LastTested => filtered
                .OrderByDescending(g => lastTestedEpochMsByGameId is not null && lastTestedEpochMsByGameId.TryGetValue(g.Id, out var ts) ? ts : long.MinValue)
                .ThenBy(g => g.Name, StringComparer.OrdinalIgnoreCase)
                .ThenBy(g => g.Id, StringComparer.Ordinal)
                .ToArray(),
            _ => filtered
                .OrderBy(g => g.Name, StringComparer.OrdinalIgnoreCase)
                .ThenBy(g => g.Id, StringComparer.Ordinal)
                .ToArray(),
        };
    }

    /// <summary>
    /// Seleciona até 12 IDs visíveis sem capa local ainda e que não foram pedidos nesta sessão.
    /// </summary>
    public static IReadOnlyList<string> TakeArtworkBatch(
        IEnumerable<string> visibleGameIds,
        Func<string, bool> hasLocalArtwork,
        ISet<string> alreadyRequestedIds,
        int maxBatchSize = MaxArtworkBatchSize)
    {
        if (maxBatchSize <= 0)
        {
            return Array.Empty<string>();
        }

        var capped = Math.Min(maxBatchSize, MaxArtworkBatchSize);
        var batch = new List<string>(capped);
        foreach (var rawId in visibleGameIds)
        {
            if (batch.Count >= capped)
            {
                break;
            }

            if (string.IsNullOrWhiteSpace(rawId))
            {
                continue;
            }

            var id = rawId.Trim();
            if (hasLocalArtwork(id) || !alreadyRequestedIds.Add(id))
            {
                continue;
            }

            batch.Add(id);
        }

        return batch;
    }

    internal static string NormalizeSearchKey(string input)
    {
        if (string.IsNullOrWhiteSpace(input))
        {
            return string.Empty;
        }

        var decomposed = input.Normalize(NormalizationForm.FormD);
        var sb = new StringBuilder(decomposed.Length);
        foreach (var ch in decomposed)
        {
            var category = CharUnicodeInfo.GetUnicodeCategory(ch);
            if (category == UnicodeCategory.NonSpacingMark)
            {
                continue;
            }

            if (char.IsLetterOrDigit(ch))
            {
                sb.Append(char.ToLowerInvariant(ch));
            }
        }
        return sb.ToString();
    }
}
