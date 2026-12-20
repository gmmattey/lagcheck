using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Library;

public sealed record InstalledPcGroups(
    IReadOnlyList<LibraryGame> Catalog,
    IReadOnlyList<LibraryGame> General,
    IReadOnlyList<LibraryGame> Solo)
{
    public int TotalCount => Catalog.Count + General.Count + Solo.Count;
    public bool IsEmpty => TotalCount == 0;
}

public sealed record RecentCatalogGame(
    string GameId,
    string Name,
    string? CoverPath,
    bool IsInstalled,
    long LastTestedEpochMs,
    string? LastVerdict,
    double? LastPingMs);

/// <summary>
/// Agrupamento puro dos jogos instalados no PC nos 3 casos de <c>supportCase</c>
/// (<c>catalog</c>, <c>general</c>, <c>solo</c>) e extração de recentes do histórico.
/// </summary>
public static class InstalledPcGrouper
{
    public static string ResolveSupportCase(LibraryGame game)
    {
        var raw = game.SupportCase?.Trim().ToLowerInvariant();
        if (raw is "catalog" or "general" or "solo")
        {
            return raw;
        }

        return game.NetworkKind switch
        {
            GameNetworkKind.Supported when !string.IsNullOrWhiteSpace(game.DiagnosticGameId) => "catalog",
            GameNetworkKind.Offline => "solo",
            _ => "general",
        };
    }

    public static InstalledPcGroups Group(IEnumerable<LibraryGame>? games, string? searchQuery = null)
    {
        if (games is null)
        {
            return new InstalledPcGroups(Array.Empty<LibraryGame>(), Array.Empty<LibraryGame>(), Array.Empty<LibraryGame>());
        }

        var trimmed = (searchQuery ?? string.Empty).Trim();
        var catalog = new List<LibraryGame>();
        var general = new List<LibraryGame>();
        var solo = new List<LibraryGame>();

        foreach (var game in games)
        {
            if (!game.IsInstalled)
            {
                continue;
            }

            if (trimmed.Length > 0 && !MatchesQuery(game, trimmed))
            {
                continue;
            }

            switch (ResolveSupportCase(game))
            {
                case "catalog":
                    catalog.Add(game);
                    break;
                case "solo":
                    solo.Add(game);
                    break;
                default:
                    general.Add(game);
                    break;
            }
        }

        catalog.Sort(CompareByTitle);
        general.Sort(CompareByTitle);
        solo.Sort(CompareByTitle);

        return new InstalledPcGroups(catalog, general, solo);
    }

    public static IReadOnlyList<RecentCatalogGame> ExtractRecentGames(
        IReadOnlyList<EngineHistoryEntry>? history,
        IReadOnlyList<EngineCatalogGame>? catalogGames,
        IReadOnlyList<LibraryGame>? libraryGames,
        int maxCount = 6)
    {
        if (history is null || history.Count == 0 || maxCount <= 0)
        {
            return Array.Empty<RecentCatalogGame>();
        }

        var catalogById = (catalogGames ?? Array.Empty<EngineCatalogGame>())
            .ToDictionary(g => g.Id, StringComparer.OrdinalIgnoreCase);

        var installedByCatalogId = new Dictionary<string, LibraryGame>(StringComparer.OrdinalIgnoreCase);
        if (libraryGames is not null)
        {
            foreach (var g in libraryGames)
            {
                if (g.IsInstalled && !string.IsNullOrWhiteSpace(g.DiagnosticGameId) && !installedByCatalogId.ContainsKey(g.DiagnosticGameId))
                {
                    installedByCatalogId[g.DiagnosticGameId] = g;
                }
            }
        }

        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var recents = new List<RecentCatalogGame>(maxCount);

        foreach (var entry in history.OrderByDescending(e => e.CapturedAtEpochMs ?? long.MinValue))
        {
            if (SessionHistoryStore.IsGeneralId(entry.GameId))
            {
                continue;
            }

            var gameId = entry.GameId?.Trim();
            if (string.IsNullOrEmpty(gameId) || !seen.Add(gameId))
            {
                continue;
            }

            catalogById.TryGetValue(gameId, out var catGame);
            installedByCatalogId.TryGetValue(gameId, out var libGame);

            var name = !string.IsNullOrWhiteSpace(catGame?.Name)
                ? catGame!.Name
                : (!string.IsNullOrWhiteSpace(entry.GameTitle) ? entry.GameTitle! : gameId);

            var coverPath = !string.IsNullOrWhiteSpace(catGame?.CoverPath)
                ? catGame!.CoverPath
                : libGame?.CoverArtworkPath;

            recents.Add(new RecentCatalogGame(
                GameId: catGame?.Id ?? gameId,
                Name: name,
                CoverPath: coverPath,
                IsInstalled: libGame is not null,
                LastTestedEpochMs: entry.CapturedAtEpochMs ?? 0L,
                LastVerdict: entry.Verdict,
                LastPingMs: entry.PingMs));

            if (recents.Count >= maxCount)
            {
                break;
            }
        }

        return recents;
    }

    private static bool MatchesQuery(LibraryGame game, string query) =>
        game.Title.Contains(query, StringComparison.OrdinalIgnoreCase)
        || game.Tags.Any(tag => tag.Contains(query, StringComparison.OrdinalIgnoreCase));

    private static int CompareByTitle(LibraryGame a, LibraryGame b) =>
        string.Compare(a.Title, b.Title, StringComparison.CurrentCultureIgnoreCase);
}

/// <summary>Aplica eventos <c>library.artwork</c> do motor mantendo imutabilidade dos itens da biblioteca.</summary>
public static class LibraryArtworkMerger
{
    public const int MaxArtworkBatchSize = 8;

    /// <summary>
    /// Seleciona até 8 IDs da biblioteca ainda não pedidos nesta sessão para <c>library.artwork.resolve</c>.
    /// </summary>
    public static IReadOnlyList<string> TakeArtworkBatch(
        IEnumerable<string> pendingIds,
        ISet<string> alreadyRequestedIds,
        int maxBatchSize = MaxArtworkBatchSize)
    {
        if (maxBatchSize <= 0)
        {
            return Array.Empty<string>();
        }

        var capped = Math.Min(maxBatchSize, MaxArtworkBatchSize);
        var batch = new List<string>(capped);
        foreach (var rawId in pendingIds)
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
            if (!alreadyRequestedIds.Add(id))
            {
                continue;
            }

            batch.Add(id);
        }

        return batch;
    }

    public static bool Matches(LibraryGame game, string? artworkId)
    {
        if (string.IsNullOrWhiteSpace(artworkId)) return false;
        if (string.Equals(game.Id, artworkId, StringComparison.OrdinalIgnoreCase)) return true;
        return game.AlsoIds.Any(id => string.Equals(id, artworkId, StringComparison.OrdinalIgnoreCase));
    }

    public static LibraryGame Apply(LibraryGame game, EngineLibraryArtworkItem item) =>
        game with
        {
            CoverArtworkPath = item.CoverArtworkPath ?? game.CoverArtworkPath,
            HeroArtworkPath = item.HeroArtworkPath ?? game.HeroArtworkPath,
            LogoArtworkPath = item.LogoArtworkPath ?? game.LogoArtworkPath,
        };

    public static (IReadOnlyList<LibraryGame> Games, bool Changed) Apply(
        IReadOnlyList<LibraryGame> games,
        EngineLibraryArtworkItem item)
    {
        if (games.Count == 0 || string.IsNullOrWhiteSpace(item.Id))
        {
            return (games, false);
        }

        List<LibraryGame>? copy = null;
        for (var i = 0; i < games.Count; i++)
        {
            var current = games[i];
            if (!Matches(current, item.Id)) continue;

            var next = Apply(current, item);
            if (next != current)
            {
                copy ??= new List<LibraryGame>(games);
                copy[i] = next;
            }
        }

        return copy is not null ? (copy, true) : (games, false);
    }
}

public interface IQuickAccessGateway
{
    Task<QuickAccessList> GetAsync(CancellationToken cancellationToken = default);
    Task<QuickAccessList> AddAsync(string gameId, CancellationToken cancellationToken = default);
    Task<QuickAccessList> RemoveAsync(string gameId, CancellationToken cancellationToken = default);
    Task<QuickAccessList> ReplaceAsync(string removeGameId, string addGameId, CancellationToken cancellationToken = default);
}

public sealed class EngineQuickAccessGateway(DiagnosticEngineClient client) : IQuickAccessGateway
{
    private readonly DiagnosticEngineClient _client = client ?? throw new ArgumentNullException(nameof(client));

    public Task<QuickAccessList> GetAsync(CancellationToken cancellationToken = default) =>
        _client.GetQuickAccessAsync(cancellationToken);

    public Task<QuickAccessList> AddAsync(string gameId, CancellationToken cancellationToken = default) =>
        _client.AddQuickAccessAsync(gameId, cancellationToken);

    public Task<QuickAccessList> RemoveAsync(string gameId, CancellationToken cancellationToken = default) =>
        _client.RemoveQuickAccessAsync(gameId, cancellationToken);

    public Task<QuickAccessList> ReplaceAsync(string removeGameId, string addGameId, CancellationToken cancellationToken = default) =>
        _client.ReplaceQuickAccessAsync(removeGameId, addGameId, cancellationToken);
}

public enum QuickAccessOutcomeKind
{
    Updated,
    Full,
    Failed,
}

public sealed record QuickAccessToggleOutcome(
    QuickAccessOutcomeKind Kind,
    QuickAccessList? List,
    IReadOnlyList<QuickAccessItem> CurrentItems,
    string? AddGameId,
    string? AddGameName,
    string? ErrorMessage)
{
    public static QuickAccessToggleOutcome Updated(QuickAccessList list) =>
        new(QuickAccessOutcomeKind.Updated, list, list.Items, null, null, null);

    public static QuickAccessToggleOutcome Full(IReadOnlyList<QuickAccessItem> currentItems, string addGameId, string addGameName) =>
        new(QuickAccessOutcomeKind.Full, null, currentItems, addGameId, addGameName, null);

    public static QuickAccessToggleOutcome Failed(string message) =>
        new(QuickAccessOutcomeKind.Failed, null, Array.Empty<QuickAccessItem>(), null, null, message);
}

/// <summary>
/// Orquestra inclusão, remoção e substituição no Acesso Rápido (3 vagas),
/// expondo <c>QUICK_ACCESS_FULL</c> com a lista atual para o diálogo de escolha.
/// </summary>
public static class QuickAccessCoordinator
{
    public static async Task<QuickAccessToggleOutcome> ToggleAsync(
        IQuickAccessGateway gateway,
        string gameId,
        string gameName,
        IReadOnlyList<QuickAccessItem> currentItems,
        CancellationToken cancellationToken = default)
    {
        if (string.IsNullOrWhiteSpace(gameId))
        {
            return QuickAccessToggleOutcome.Failed(Strings.Tr("Jogo inválido."));
        }

        var exists = currentItems.Any(item => string.Equals(item.GameId, gameId, StringComparison.OrdinalIgnoreCase));
        try
        {
            var list = exists
                ? await gateway.RemoveAsync(gameId, cancellationToken).ConfigureAwait(false)
                : await gateway.AddAsync(gameId, cancellationToken).ConfigureAwait(false);
            return QuickAccessToggleOutcome.Updated(list);
        }
        catch (DiagnosticEngineException ex) when (string.Equals(ex.Code, "QUICK_ACCESS_FULL", StringComparison.Ordinal))
        {
            var items = ex.QuickAccessItems is { Count: > 0 } ? ex.QuickAccessItems : currentItems;
            return QuickAccessToggleOutcome.Full(items, gameId, gameName);
        }
        catch (DiagnosticEngineException ex)
        {
            return QuickAccessToggleOutcome.Failed(ex.Message);
        }
    }

    public static async Task<QuickAccessToggleOutcome> ReplaceAsync(
        IQuickAccessGateway gateway,
        string removeGameId,
        string addGameId,
        CancellationToken cancellationToken = default)
    {
        try
        {
            var list = await gateway.ReplaceAsync(removeGameId, addGameId, cancellationToken).ConfigureAwait(false);
            return QuickAccessToggleOutcome.Updated(list);
        }
        catch (DiagnosticEngineException ex)
        {
            return QuickAccessToggleOutcome.Failed(ex.Message);
        }
    }
}
