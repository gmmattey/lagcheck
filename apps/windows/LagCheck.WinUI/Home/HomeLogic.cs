using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.PlatformStatus;

namespace LagCheck.WinUI.Home;

public enum HomeHeroKind
{
    Empty,
    Game,
    General,
}

public sealed record HomeHeroModel(
    HomeHeroKind Kind,
    string? GameId,
    string Title,
    string ContextLine,
    string? Verdict,
    double? PingMs,
    long? CapturedAtEpochMs,
    string? WideArtworkPath,
    string? CoverArtworkPath,
    bool CanLaunch,
    string? InstalledLibraryGameId,
    bool IsEstimate,
    string? Headline = null);

public sealed record HomeLatestTestModel(
    bool HasEntry,
    string? GameId,
    string Title,
    string Verdict,
    double? PingMs,
    long? CapturedAtEpochMs,
    string? CoverArtworkPath,
    string? Headline = null);

public sealed record HomeQuickAccessSlot(
    string GameId,
    string Name,
    string? CoverPath,
    bool IsInstalled,
    string? LastVerdict,
    double? LastPingMs,
    long? LastTestedEpochMs);

public sealed record HomePlatformItem(
    string Id,
    string DisplayName,
    PlatformServiceState State,
    string StatusText,
    string AccessibleLabel);

/// <summary>
/// Regras puras da tela Início: escolha do herói (último jogo testado ou estado vazio honesto),
/// Acesso Rápido (até 3 vagas), cartão do último teste e formatação de tempo relativo.
/// </summary>
public static class HomeStateResolver
{
    public static HomeHeroModel ResolveHero(
        IReadOnlyList<EngineHistoryEntry>? history,
        IReadOnlyList<EngineCatalogGame>? catalogGames,
        IReadOnlyList<LibraryGame>? libraryGames)
    {
        var ordered = (history ?? Array.Empty<EngineHistoryEntry>())
            .OrderByDescending(e => e.CapturedAtEpochMs ?? long.MinValue)
            .ToArray();

        if (ordered.Length == 0)
        {
            return new HomeHeroModel(
                Kind: HomeHeroKind.Empty,
                GameId: null,
                Title: Strings.Tr("DÁ PRA JOGAR AGORA?"),
                ContextLine: Strings.Tr("PRIMEIRO TESTE"),
                Verdict: null,
                PingMs: null,
                CapturedAtEpochMs: null,
                WideArtworkPath: null,
                CoverArtworkPath: null,
                CanLaunch: false,
                InstalledLibraryGameId: null,
                IsEstimate: false);
        }

        var latestGameEntry = ordered.FirstOrDefault(e => !SessionHistoryStore.IsGeneralId(e.GameId));
        if (latestGameEntry is null)
        {
            var latestGeneral = ordered[0];
            var generalVerdict = latestGeneral.Verdict ?? "inconclusive";
            var generalTone = Verdicts.ToneOf(generalVerdict);
            var generalRegion = NonEmpty(latestGeneral.RegionLabel) ?? NonEmpty(latestGeneral.RegionId);
            var generalContext = generalRegion is not null
                ? Strings.Format("Último teste · {0}", generalRegion)
                : Strings.Tr("Último teste · PC");
            return new HomeHeroModel(
                Kind: HomeHeroKind.General,
                GameId: null,
                Title: Strings.Tr("Conexão geral"),
                ContextLine: generalContext,
                Verdict: generalVerdict,
                PingMs: generalTone == VerdictTone.Unknown ? null : latestGeneral.PingMs,
                CapturedAtEpochMs: latestGeneral.CapturedAtEpochMs,
                WideArtworkPath: null,
                CoverArtworkPath: null,
                CanLaunch: false,
                InstalledLibraryGameId: null,
                IsEstimate: false,
                Headline: latestGeneral.Headline);
        }

        var catalog = catalogGames ?? Array.Empty<EngineCatalogGame>();
        var library = libraryGames ?? Array.Empty<LibraryGame>();
        var catalogMatch = catalog.FirstOrDefault(g =>
            string.Equals(g.Id, latestGameEntry.GameId, StringComparison.OrdinalIgnoreCase));

        var title = NonEmpty(catalogMatch?.Name)
            ?? NonEmpty(latestGameEntry.GameTitle)
            ?? latestGameEntry.GameId!;

        var installedMatch = library.FirstOrDefault(g =>
            g.IsInstalled && (
                (!string.IsNullOrWhiteSpace(g.DiagnosticGameId)
                    && string.Equals(g.DiagnosticGameId, latestGameEntry.GameId, StringComparison.OrdinalIgnoreCase))
                || string.Equals(g.Title, title, StringComparison.OrdinalIgnoreCase)));

        var isEstimate = latestGameEntry.IsEstimate || (catalogMatch is not null && !catalogMatch.IsPcNative);
        var platformTag = isEstimate ? Strings.Tr("Estimativa") : "PC";
        var regionLabel = NonEmpty(latestGameEntry.RegionLabel)
            ?? NonEmpty(latestGameEntry.RegionId)
            ?? NonEmpty(catalogMatch?.RegionLabel);

        var contextLine = regionLabel is not null
            ? Strings.Format("Último jogo · {0} · {1}", platformTag, regionLabel)
            : Strings.Format("Último jogo · {0}", platformTag);

        var verdict = latestGameEntry.Verdict ?? "inconclusive";
        var tone = Verdicts.ToneOf(verdict);

        return new HomeHeroModel(
            Kind: HomeHeroKind.Game,
            GameId: catalogMatch?.Id ?? latestGameEntry.GameId,
            Title: title,
            ContextLine: contextLine,
            Verdict: verdict,
            PingMs: tone == VerdictTone.Unknown ? null : latestGameEntry.PingMs,
            CapturedAtEpochMs: latestGameEntry.CapturedAtEpochMs,
            WideArtworkPath: NonEmpty(catalogMatch?.WidePath) ?? NonEmpty(installedMatch?.HeroArtworkPath),
            CoverArtworkPath: NonEmpty(catalogMatch?.CoverPath) ?? NonEmpty(installedMatch?.CoverArtworkPath),
            CanLaunch: installedMatch is not null && installedMatch.IsLaunchable,
            InstalledLibraryGameId: installedMatch?.Id,
            IsEstimate: isEstimate,
            Headline: latestGameEntry.Headline);
    }

    public static HomeLatestTestModel ResolveLatestTest(
        IReadOnlyList<EngineHistoryEntry>? history,
        IReadOnlyList<EngineCatalogGame>? catalogGames,
        IReadOnlyList<LibraryGame>? libraryGames = null)
    {
        var latest = (history ?? Array.Empty<EngineHistoryEntry>())
            .OrderByDescending(e => e.CapturedAtEpochMs ?? long.MinValue)
            .FirstOrDefault();

        if (latest is null)
        {
            return new HomeLatestTestModel(
                HasEntry: false,
                GameId: null,
                Title: Strings.Tr("Nenhum teste ainda"),
                Verdict: "inconclusive",
                PingMs: null,
                CapturedAtEpochMs: null,
                CoverArtworkPath: null);
        }

        var isGeneral = SessionHistoryStore.IsGeneralId(latest.GameId);
        var catalogMatch = isGeneral
            ? null
            : (catalogGames ?? Array.Empty<EngineCatalogGame>()).FirstOrDefault(g =>
                string.Equals(g.Id, latest.GameId, StringComparison.OrdinalIgnoreCase));
        var installedMatch = isGeneral
            ? null
            : (libraryGames ?? Array.Empty<LibraryGame>()).FirstOrDefault(g =>
                g.IsInstalled && !string.IsNullOrWhiteSpace(g.DiagnosticGameId)
                && string.Equals(g.DiagnosticGameId, latest.GameId, StringComparison.OrdinalIgnoreCase));

        var title = isGeneral
            ? Strings.Tr("Conexão geral")
            : NonEmpty(catalogMatch?.Name) ?? NonEmpty(latest.GameTitle) ?? latest.GameId!;

        var verdict = latest.Verdict ?? "inconclusive";
        var tone = Verdicts.ToneOf(verdict);

        return new HomeLatestTestModel(
            HasEntry: true,
            GameId: isGeneral ? null : (catalogMatch?.Id ?? latest.GameId),
            Title: title,
            Verdict: verdict,
            PingMs: tone == VerdictTone.Unknown ? null : latest.PingMs,
            CapturedAtEpochMs: latest.CapturedAtEpochMs,
            CoverArtworkPath: NonEmpty(catalogMatch?.CoverPath) ?? NonEmpty(installedMatch?.CoverArtworkPath),
            Headline: latest.Headline);
    }

    public static IReadOnlyList<HomeQuickAccessSlot> BuildQuickAccessSlots(
        QuickAccessList? quickAccess,
        IReadOnlyList<LibraryGame>? libraryGames,
        IReadOnlyList<EngineCatalogGame>? catalogGames = null)
    {
        if (quickAccess is null || quickAccess.Items.Count == 0)
        {
            return Array.Empty<HomeQuickAccessSlot>();
        }

        var installedCatalogIds = BuildInstalledCatalogIds(libraryGames);
        var catalogById = (catalogGames ?? Array.Empty<EngineCatalogGame>())
            .ToDictionary(g => g.Id, StringComparer.OrdinalIgnoreCase);

        var max = Math.Max(0, quickAccess.MaxSlots);
        var slots = new List<HomeQuickAccessSlot>(Math.Min(max, quickAccess.Items.Count));
        foreach (var item in quickAccess.Items.Take(max))
        {
            catalogById.TryGetValue(item.GameId, out var catGame);
            slots.Add(new HomeQuickAccessSlot(
                GameId: item.GameId,
                Name: NonEmpty(catGame?.Name) ?? item.Name,
                CoverPath: NonEmpty(item.CoverPath) ?? NonEmpty(catGame?.CoverPath),
                IsInstalled: installedCatalogIds.Contains(item.GameId),
                LastVerdict: item.LastVerdict,
                LastPingMs: item.LastPingMs,
                LastTestedEpochMs: item.LastTestedEpochMs));
        }
        return slots;
    }

    public static IReadOnlySet<string> BuildInstalledCatalogIds(IReadOnlyList<LibraryGame>? libraryGames)
    {
        var ids = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        if (libraryGames is null)
        {
            return ids;
        }

        foreach (var game in libraryGames)
        {
            if (game.IsInstalled && !string.IsNullOrWhiteSpace(game.DiagnosticGameId))
            {
                ids.Add(game.DiagnosticGameId);
            }
        }
        return ids;
    }

    private static readonly string[] PlatformOrder = ["steam", "epicgames", "xbox", "playstation", "nintendo"];

    public static IReadOnlyList<HomePlatformItem> BuildPlatformItems(PlatformStatusSnapshot? snapshot)
    {
        if (snapshot is null || snapshot.Platforms.Count == 0)
        {
            return Array.Empty<HomePlatformItem>();
        }

        var items = new List<HomePlatformItem>(snapshot.Platforms.Count);
        foreach (var platform in snapshot.Platforms)
        {
            var shortName = platform.Id switch
            {
                "playstation" => "PSN",
                "epicgames" => "Epic",
                "xbox" => "Xbox",
                "steam" => "Steam",
                "nintendo" => "Nintendo",
                _ => platform.Name,
            };

            var (suffix, stateWord) = platform.State switch
            {
                PlatformServiceState.Operational => (string.Empty, Strings.Tr("Operacional")),
                PlatformServiceState.Degraded => (Strings.Tr("instável"), Strings.Tr("Instável")),
                PlatformServiceState.Outage => (Strings.Tr("fora do ar"), Strings.Tr("Fora do ar")),
                _ => (Strings.Tr("sem dados"), Strings.Tr("Sem dados")),
            };

            var statusText = string.IsNullOrEmpty(suffix) ? shortName : $"{shortName} · {suffix}";
            var accessible = $"{platform.Name}: {stateWord}. {Strings.Tr("Consulta do site; não cobre todos os serviços da plataforma.")}";
            items.Add(new HomePlatformItem(platform.Id, shortName, platform.State, statusText, accessible));
        }
        // Ordem do desenho aprovado; o que não estiver na lista fica no fim, na ordem do site.
        return items
            .OrderBy(item => Array.IndexOf(PlatformOrder, item.Id) is var index && index >= 0 ? index : PlatformOrder.Length)
            .ToList();
    }

    public static string FormatHeroStatusLine(HomeHeroModel hero, long nowEpochMs)
    {
        var tone = Verdicts.ToneOf(hero.Verdict);
        var headline = Verdicts.Headline(hero.Verdict, hero.Headline);
        var parts = new List<string>(3) { headline };

        if (hero.CapturedAtEpochMs is { } capturedMs && capturedMs > 0)
        {
            parts.Add(FormatRelativeAge(capturedMs, nowEpochMs));
        }

        if (hero.PingMs is { } ping && tone != VerdictTone.Unknown)
        {
            parts.Add(string.Format(LocalizationService.Instance.EffectiveCulture, "{0:0} ms", ping));
        }

        return string.Join(" · ", parts);
    }

    public static string FormatRelativeAge(long capturedAtEpochMs, long nowEpochMs)
    {
        var diffMs = Math.Max(0L, nowEpochMs - capturedAtEpochMs);
        var minutes = (int)(diffMs / 60_000L);
        if (minutes < 1) return Strings.Tr("agora");
        if (minutes < 60) return Strings.Format("há {0} min", minutes);

        var hours = minutes / 60;
        if (hours < 24) return Strings.Format("há {0} h", hours);

        var days = hours / 24;
        if (days == 1) return Strings.Tr("ontem");
        return Strings.Format("há {0} dias", days);
    }

    public static string FormatTimestampLabel(long capturedAtEpochMs, long nowEpochMs)
    {
        var capturedLocal = DateTimeOffset.FromUnixTimeMilliseconds(capturedAtEpochMs).ToLocalTime();
        var nowLocal = DateTimeOffset.FromUnixTimeMilliseconds(nowEpochMs).ToLocalTime();
        var time = capturedLocal.ToString("HH:mm", CultureInfo.InvariantCulture);

        if (capturedLocal.Date == nowLocal.Date)
        {
            return Strings.Format("hoje, {0}", time);
        }

        if (capturedLocal.Date == nowLocal.Date.AddDays(-1))
        {
            return Strings.Format("ontem, {0}", time);
        }

        return capturedLocal.ToString("dd/MM, HH:mm", CultureInfo.InvariantCulture);
    }

    private static string? NonEmpty(string? value) =>
        string.IsNullOrWhiteSpace(value) ? null : value.Trim();
}
