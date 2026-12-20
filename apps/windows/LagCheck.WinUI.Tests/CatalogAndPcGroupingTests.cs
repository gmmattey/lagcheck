using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Library;
using Xunit;

namespace LagCheck.WinUI.Tests;

public sealed class CatalogAndPcGroupingTests
{
    [Fact]
    public void InstalledPcGrouper_separates_catalog_general_and_solo_cases()
    {
        var games = new[]
        {
            MakeLibraryGame("steam_1", "Cities: Skylines", GameNetworkKind.Offline, null, supportCase: "solo", isInstalled: true, isLaunchable: true),
            MakeLibraryGame("epic_1", "Fortnite", GameNetworkKind.Supported, "fortnite", supportCase: "catalog", isInstalled: true, isLaunchable: true),
            MakeLibraryGame("steam_2", "Arena Costeira", GameNetworkKind.General, null, supportCase: "general", isInstalled: true, isLaunchable: false),
            MakeLibraryGame("steam_3", "Mobile Hit", GameNetworkKind.Supported, "mobile-hit", supportCase: "catalog", isInstalled: true, isLaunchable: true, isEstimate: true),
            MakeLibraryGame("steam_4", "Not Installed", GameNetworkKind.Supported, "other", supportCase: "catalog", isInstalled: false, isLaunchable: false),
        };

        var groups = InstalledPcGrouper.Group(games);

        Assert.Equal(new[] { "Fortnite", "Mobile Hit" }, groups.Catalog.Select(g => g.Title).ToArray());
        Assert.True(groups.Catalog[1].IsEstimate);
        Assert.False(groups.Catalog[0].IsEstimate);

        var generalGame = Assert.Single(groups.General);
        Assert.Equal("Arena Costeira", generalGame.Title);
        Assert.False(generalGame.IsLaunchable);

        var soloGame = Assert.Single(groups.Solo);
        Assert.Equal("Cities: Skylines", soloGame.Title);
        Assert.False(soloGame.CanTestConnection);
    }

    [Fact]
    public void InstalledPcGrouper_falls_back_to_network_kind_and_filters_by_search()
    {
        var games = new[]
        {
            MakeLibraryGame("steam_10", "Counter-Strike 2", GameNetworkKind.Supported, "cs2", supportCase: null, isInstalled: true, isLaunchable: true),
            MakeLibraryGame("steam_11", "Counter Force", GameNetworkKind.General, null, supportCase: null, isInstalled: true, isLaunchable: true),
            MakeLibraryGame("steam_12", "Hollow Knight", GameNetworkKind.Offline, null, supportCase: null, isInstalled: true, isLaunchable: true),
        };

        var filtered = InstalledPcGrouper.Group(games, "counter");

        Assert.Single(filtered.Catalog);
        Assert.Equal("cs2", filtered.Catalog[0].DiagnosticGameId);
        Assert.Single(filtered.General);
        Assert.Empty(filtered.Solo);
    }

    [Fact]
    public void PickPopularGames_preserves_exact_server_order_up_to_six()
    {
        var serverOrder = new[]
        {
            MakeCatalogGame("z-game", "Zelda Online", ["pc"]),
            MakeCatalogGame("a-game", "Apex Legends", ["pc"]),
            MakeCatalogGame("m-game", "Minecraft", ["pc", "xbox"]),
            MakeCatalogGame("f-game", "Fortnite", ["pc"]),
            MakeCatalogGame("r-game", "Rocket League", ["pc"]),
            MakeCatalogGame("d-game", "Dota 2", ["pc"]),
            MakeCatalogGame("c-game", "Counter-Strike 2", ["pc"]),
        };

        var popular = CatalogLogic.PickPopularGames(serverOrder);

        Assert.Equal(6, popular.Count);
        Assert.Equal(
            new[] { "z-game", "a-game", "m-game", "f-game", "r-game", "d-game" },
            popular.Select(g => g.Id).ToArray());
    }

    [Fact]
    public void CatalogLogic_filters_platforms_and_sorts_accurately()
    {
        var games = new[]
        {
            MakeCatalogGame("brawl", "Brawl Stars", ["iphone", "android"]),
            MakeCatalogGame("apex", "Apex Legends", ["pc", "playstation"]),
            MakeCatalogGame("valorant", "Valorant", ["pc"]),
        };
        var installed = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { "valorant" };
        var lastTested = new Dictionary<string, long>(StringComparer.OrdinalIgnoreCase)
        {
            ["brawl"] = 1_000,
            ["valorant"] = 5_000,
        };

        var mobile = CatalogLogic.FilterAndSortLocal(games, "", CatalogPlatformFilter.Mobile, CatalogSortOrder.NameAsc);
        Assert.Equal(["brawl"], mobile.Select(g => g.Id).ToArray());

        var pcConsoles = CatalogLogic.FilterAndSortLocal(games, "", CatalogPlatformFilter.PcAndConsole, CatalogSortOrder.NameDesc);
        Assert.Equal(["valorant", "apex"], pcConsoles.Select(g => g.Id).ToArray());

        var byLastTested = CatalogLogic.FilterAndSortLocal(games, "", CatalogPlatformFilter.All, CatalogSortOrder.LastTested, installed, lastTested);
        Assert.Equal(["valorant", "brawl", "apex"], byLastTested.Select(g => g.Id).ToArray());

        var (platKey, onlyInst) = CatalogLogic.MapFilterToEngineArgs(CatalogPlatformFilter.PcAndConsole);
        Assert.Equal("pc_consoles", platKey);
        Assert.False(onlyInst);
        Assert.Equal("last_tested", CatalogLogic.MapSortToEngineArg(CatalogSortOrder.LastTested));
    }

    [Fact]
    public void TakeArtworkBatch_limits_to_twelve_and_skips_cached_or_requested()
    {
        var visible = Enumerable.Range(1, 20).Select(i => $"game-{i}").ToArray();
        var requested = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { "game-2" };

        var batch1 = CatalogLogic.TakeArtworkBatch(
            visible,
            id => id == "game-1" || id == "game-4",
            requested);

        Assert.Equal(12, batch1.Count);
        Assert.DoesNotContain("game-1", batch1);
        Assert.DoesNotContain("game-2", batch1);
        Assert.DoesNotContain("game-4", batch1);
        Assert.Equal("game-3", batch1[0]);

        var batch2 = CatalogLogic.TakeArtworkBatch(visible, _ => false, requested);
        // game-1 e game-4 tinham capa no primeiro lote e nunca foram pedidos; entram agora, sem repetir os demais.
        Assert.Equal(["game-1", "game-4", "game-16", "game-17", "game-18", "game-19", "game-20"], batch2);
    }

    [Fact]
    public void LibraryArtworkMerger_TakeArtworkBatch_limits_library_batches_to_eight_while_catalog_remains_twelve()
    {
        Assert.Equal(8, LibraryArtworkMerger.MaxArtworkBatchSize);
        Assert.Equal(12, CatalogLogic.MaxArtworkBatchSize);

        var pending = Enumerable.Range(1, 17).Select(i => $"steam_{i}").Concat([" ", "steam_1"]).ToArray();
        var requested = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        var batch1 = LibraryArtworkMerger.TakeArtworkBatch(pending, requested);
        var batch2 = LibraryArtworkMerger.TakeArtworkBatch(pending, requested);
        var batch3 = LibraryArtworkMerger.TakeArtworkBatch(pending, requested);
        var batch4 = LibraryArtworkMerger.TakeArtworkBatch(pending, requested);

        Assert.Equal(8, batch1.Count);
        Assert.Equal(8, batch2.Count);
        Assert.Single(batch3);
        Assert.Empty(batch4);
        Assert.Equal("steam_1", batch1[0]);
        Assert.Equal("steam_9", batch2[0]);
        Assert.Equal("steam_17", batch3[0]);
    }

    [Fact]
    public void ResolveLoadState_distinguishes_loading_stale_ready_and_unavailable()
    {
        Assert.Equal(CatalogLoadState.Loading, CatalogLogic.ResolveLoadState(null, isLoading: true, loadFailed: false));
        Assert.Equal(CatalogLoadState.Unavailable, CatalogLogic.ResolveLoadState(null, isLoading: false, loadFailed: true));

        var missing = new EngineCatalogSnapshot("missing", null, null, null, 0, 0, Array.Empty<EngineCatalogGame>(), Array.Empty<EngineCatalogRegion>(), "Offline");
        Assert.Equal(CatalogLoadState.Unavailable, CatalogLogic.ResolveLoadState(missing, isLoading: false, loadFailed: false));

        var stale = new EngineCatalogSnapshot("stale", 1, 100, 90000, 1, 0, [MakeCatalogGame("cs2", "CS2", ["pc"])], Array.Empty<EngineCatalogRegion>());
        Assert.Equal(CatalogLoadState.Stale, CatalogLogic.ResolveLoadState(stale, isLoading: false, loadFailed: false));

        var ready = stale with { Status = "ready" };
        Assert.Equal(CatalogLoadState.Ready, CatalogLogic.ResolveLoadState(ready, isLoading: false, loadFailed: false));
    }

    [Fact]
    public void ExtractRecentGames_ignores_general_tests_and_deduplicates()
    {
        var history = new[]
        {
            MakeHistory("s1", "generic-gaming", "Conexão Geral", "ready", 18, 5000),
            MakeHistory("s2", "valorant", "Valorant", "caution", 31, 4000),
            MakeHistory("s3", "fortnite", "Fortnite", "ready", 17, 3000),
            MakeHistory("s4", "valorant", "Valorant", "ready", 19, 2000),
        };
        var catalog = new[] { MakeCatalogGame("fortnite", "Fortnite", ["pc"]), MakeCatalogGame("valorant", "Valorant", ["pc"]) };
        var library = new[] { MakeLibraryGame("epic_fn", "Fortnite", GameNetworkKind.Supported, "fortnite", "catalog", true, true) };

        var recents = InstalledPcGrouper.ExtractRecentGames(history, catalog, library);

        Assert.Equal(["valorant", "fortnite"], recents.Select(r => r.GameId).ToArray());
        Assert.False(recents[0].IsInstalled);
        Assert.True(recents[1].IsInstalled);
        Assert.Equal(4000, recents[0].LastTestedEpochMs);
    }

    [Fact]
    public async Task CatalogPaginationExtensions_loads_all_pages_when_catalog_exceeds_600_games()
    {
        var games = Enumerable.Range(1, 1350)
            .Select(i => MakeCatalogGame($"game-{i}", $"Game {i:D4}", ["pc"]))
            .ToArray();
        var bridge = new PagedFakeCatalogBridge(games);

        var snapshot = await bridge.LoadAllSnapshotV2Async();
        Assert.Equal(1350, snapshot.TotalGames);
        Assert.Equal(1350, snapshot.Games.Count);
        Assert.Equal("game-1", snapshot.Games[0].Id);
        Assert.Equal("game-1350", snapshot.Games[^1].Id);

        var refreshed = await bridge.RefreshAllV2Async(force: true);
        Assert.Equal(1350, refreshed.Games.Count);

        var search = await bridge.SearchAllAsync("Game");
        Assert.Equal(1350, search.Total);
        Assert.Equal(1350, search.Games.Count);
    }

    [Fact]
    public void LibraryArtworkMerger_updates_matching_library_game_by_id_or_alsoId_and_preserves_others()
    {
        var cs2 = MakeLibraryGame("steam_730", "Counter-Strike 2", GameNetworkKind.Supported, "cs2", "catalog", true, true)
            with { AlsoIds = ["epic_cs2"], CoverArtworkPath = @"C:\old\cover.jpg" };
        var val = MakeLibraryGame("riot_val", "VALORANT", GameNetworkKind.Supported, "valorant", "catalog", true, true);
        var list = new[] { cs2, val };

        var (updated, changed) = LibraryArtworkMerger.Apply(
            list,
            new EngineLibraryArtworkItem("epic_cs2", @"C:\new\cover.jpg", @"C:\new\hero.jpg", null));

        Assert.True(changed);
        Assert.Equal(@"C:\new\cover.jpg", updated[0].CoverArtworkPath);
        Assert.Equal(@"C:\new\hero.jpg", updated[0].HeroArtworkPath);
        Assert.Same(val, updated[1]);

        var (unchangedList, changedMissing) = LibraryArtworkMerger.Apply(
            updated,
            new EngineLibraryArtworkItem("steam_999", @"C:\other\cover.jpg", null, null));

        Assert.False(changedMissing);
        Assert.Same(updated, unchangedList);
    }

    private sealed class PagedFakeCatalogBridge(IReadOnlyList<EngineCatalogGame> allGames) : ICatalogBridge
    {
        public Task<IReadOnlyList<CatalogGame>> GetSnapshotAsync(CancellationToken cancellationToken = default) =>
            Task.FromResult<IReadOnlyList<CatalogGame>>(Array.Empty<CatalogGame>());

        public Task<EngineCatalogSnapshot> GetSnapshotV2Async(int offset = 0, int limit = 600, CancellationToken cancellationToken = default)
        {
            var page = allGames.Skip(offset).Take(limit).ToArray();
            return Task.FromResult(new EngineCatalogSnapshot(
                "ready",
                Revision: 1,
                FetchedAtEpochMs: 1700000000000,
                AgeSeconds: 10,
                TotalGames: allGames.Count,
                Offset: offset,
                Games: page,
                Regions: Array.Empty<EngineCatalogRegion>()));
        }

        public Task<EngineCatalogSnapshot> RefreshAsync(bool force = false, CancellationToken cancellationToken = default) =>
            GetSnapshotV2Async(0, 100, cancellationToken);

        public Task<EngineCatalogSearchResult> SearchAsync(
            string query,
            string? platformKey = null,
            bool onlyInstalled = false,
            string sort = "az",
            int offset = 0,
            int limit = 600,
            CancellationToken cancellationToken = default)
        {
            var matched = allGames.Where(g => g.Name.Contains(query, StringComparison.OrdinalIgnoreCase)).ToArray();
            var page = matched.Skip(offset).Take(limit).ToArray();
            return Task.FromResult(new EngineCatalogSearchResult(matched.Length, FromServer: false, Games: page));
        }

        public Task<EngineArtworkResolutionResult> ResolveArtworkAsync(IReadOnlyList<string> gameIds, CancellationToken cancellationToken = default) =>
            Task.FromResult(new EngineArtworkResolutionResult(0, 0));
    }

    private static EngineCatalogGame MakeCatalogGame(string id, string name, string[] platforms) =>
        new(id, name, null, "sa-east-1", "São Paulo", PlatformKeys: platforms, IsPcNative: platforms.Contains("pc", StringComparer.OrdinalIgnoreCase));

    private static LibraryGame MakeLibraryGame(
        string id,
        string title,
        GameNetworkKind kind,
        string? diagnosticId,
        string? supportCase,
        bool isInstalled,
        bool isLaunchable,
        bool isEstimate = false) =>
        new(
            Id: id,
            Title: title,
            Platform: GamePlatform.Steam,
            IsInstalled: isInstalled,
            IsFavorite: false,
            IsLaunchable: isLaunchable,
            LastPlayedEpochMs: null,
            LastLaunchedEpochMs: null,
            InstalledAtEpochMs: null,
            CoverArtworkPath: null,
            HeroArtworkPath: null,
            NetworkKind: kind,
            DiagnosticGameId: diagnosticId,
            NetworkLabel: "Test",
            Tags: Array.Empty<string>(),
            Description: null,
            AlsoIds: Array.Empty<string>(),
            SupportCase: supportCase,
            IsEstimate: isEstimate);

    private static EngineHistoryEntry MakeHistory(string sid, string? gameId, string? title, string verdict, double? ping, long epochMs) =>
        new(sid, verdict, ping, 2.0, 0.0, "sa-east-1", "Competitive", gameId, epochMs, title, RegionLabel: "São Paulo");
}
