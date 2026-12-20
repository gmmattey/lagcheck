using System;
using System.Collections.Generic;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Home;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.PlatformStatus;
using Xunit;

namespace LagCheck.WinUI.Tests;

[Collection("Idioma")]
public sealed class HomeAndQuickAccessTests
{
    [Fact]
    public void ResolveHero_returns_empty_state_without_inventing_game_or_metrics_when_no_history()
    {
        var prev = LocalizationService.Instance.SelectedLanguage;
        LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;
        try
        {
            var catalog = new[]
            {
                new EngineCatalogGame("fortnite", "Fortnite", null, "sa-east-1", "São Paulo", WidePath: @"C:\cache\fn_wide.jpg"),
            };

            var hero = HomeStateResolver.ResolveHero(Array.Empty<EngineHistoryEntry>(), catalog, Array.Empty<LibraryGame>());
            var latest = HomeStateResolver.ResolveLatestTest(Array.Empty<EngineHistoryEntry>(), catalog);

            Assert.Equal(HomeHeroKind.Empty, hero.Kind);
            Assert.Null(hero.GameId);
            Assert.Null(hero.PingMs);
            Assert.Null(hero.Verdict);
            Assert.False(hero.CanLaunch);
            Assert.False(latest.HasEntry);
            Assert.Null(latest.PingMs);
        }
        finally
        {
            LocalizationService.Instance.SelectedLanguage = prev;
        }
    }

    [Fact]
    public void ResolveHero_picks_most_recent_tested_game_and_enables_launch_only_when_installed_and_launchable()
    {
        var history = new[]
        {
            new EngineHistoryEntry("s1", "caution", 38.0, 8.0, 0.0, "sa-east-1", "Competitive", "valorant", 1000, "Valorant", RegionLabel: "São Paulo"),
            new EngineHistoryEntry("s2", "ready", 17.0, 2.0, 0.0, "sa-east-1", "BattleRoyale", "fortnite", 2000, "Fortnite", RegionLabel: "São Paulo"),
            new EngineHistoryEntry("s3", "ready", 19.0, 1.0, 0.0, "generic-gaming", "Casual", "generic-gaming", 3000, "Conexão Geral", RegionLabel: "São Paulo"),
        };
        var catalog = new[]
        {
            new EngineCatalogGame("fortnite", "Fortnite", @"C:\cache\fn.jpg", "sa-east-1", "São Paulo", WidePath: @"C:\cache\fn_wide.jpg", IsPcNative: true),
        };
        var library = new[]
        {
            new LibraryGame("epic_fn", "Fortnite", GamePlatform.EpicGames, true, false, true, null, null, null, null, null,
                GameNetworkKind.Supported, "fortnite", "São Paulo", Array.Empty<string>(), null, Array.Empty<string>()),
        };

        var hero = HomeStateResolver.ResolveHero(history, catalog, library);
        var latest = HomeStateResolver.ResolveLatestTest(history, catalog, library);

        Assert.Equal(HomeHeroKind.Game, hero.Kind);
        Assert.Equal("fortnite", hero.GameId);
        Assert.Equal("Fortnite", hero.Title);
        Assert.Equal(17.0, hero.PingMs);
        Assert.True(hero.CanLaunch);
        Assert.Equal("epic_fn", hero.InstalledLibraryGameId);
        Assert.Equal(@"C:\cache\fn_wide.jpg", hero.WideArtworkPath);

        // Cartão do último teste reflete o teste geral mais recente (s3), sem esconder o dado real.
        Assert.True(latest.HasEntry);
        Assert.Null(latest.GameId);
        Assert.Equal(19.0, latest.PingMs);
    }

    [Fact]
    public void ResolveHero_omits_ping_for_inconclusive_entry_and_uses_general_when_only_general_exists()
    {
        var history = new[]
        {
            new EngineHistoryEntry("s1", "inconclusive", 25.0, null, null, "sa-east-1", null, "generic-gaming", 1000, "Conexão Geral", RegionLabel: "São Paulo"),
        };

        var hero = HomeStateResolver.ResolveHero(history, Array.Empty<EngineCatalogGame>(), Array.Empty<LibraryGame>());

        Assert.Equal(HomeHeroKind.General, hero.Kind);
        Assert.Null(hero.PingMs);
        Assert.False(hero.CanLaunch);
    }

    [Fact]
    public void BuildPlatformItems_includes_text_state_besides_color()
    {
        var prev = LocalizationService.Instance.SelectedLanguage;
        LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;
        try
        {
            var snapshot = new PlatformStatusSnapshot(
                [
                    new PlatformServiceStatus("steam", "Steam", PlatformServiceState.Operational, DateTimeOffset.UtcNow),
                    new PlatformServiceStatus("playstation", "PlayStation Network", PlatformServiceState.Degraded, DateTimeOffset.UtcNow),
                    new PlatformServiceStatus("xbox", "Xbox", PlatformServiceState.Outage, DateTimeOffset.UtcNow),
                ],
                PlatformStatusAvailability.Available,
                DateTimeOffset.UtcNow);

            var items = HomeStateResolver.BuildPlatformItems(snapshot);

            Assert.Equal("Steam", items[0].StatusText);
            Assert.Contains("Xbox", items[1].StatusText);
            Assert.Contains("PSN", items[2].StatusText);
            Assert.Contains("·", items[2].StatusText);
            Assert.Contains("não cobre todos os serviços", items[2].AccessibleLabel);
        }
        finally
        {
            LocalizationService.Instance.SelectedLanguage = prev;
        }
    }

    [Fact]
    public async Task QuickAccessCoordinator_handles_full_and_replaces_selected_game()
    {
        var initial = new[]
        {
            new QuickAccessItem("fortnite", "Fortnite", null, "ready", 17, 1000),
            new QuickAccessItem("valorant", "Valorant", null, "caution", 31, 900),
            new QuickAccessItem("cs2", "Counter-Strike 2", null, "ready", 22, 800),
        };
        var gateway = new FakeQuickAccessGateway(initial);

        var fullOutcome = await QuickAccessCoordinator.ToggleAsync(gateway, "apex", "Apex Legends", gateway.Current);
        Assert.Equal(QuickAccessOutcomeKind.Full, fullOutcome.Kind);
        Assert.Equal(3, fullOutcome.CurrentItems.Count);
        Assert.Equal("apex", fullOutcome.AddGameId);

        var replaced = await QuickAccessCoordinator.ReplaceAsync(gateway, "valorant", "apex");
        Assert.Equal(QuickAccessOutcomeKind.Updated, replaced.Kind);
        Assert.NotNull(replaced.List);
        Assert.Equal(3, replaced.List!.Items.Count);
        Assert.DoesNotContain(replaced.List.Items, i => i.GameId == "valorant");
        Assert.Contains(replaced.List.Items, i => i.GameId == "apex");

        var removed = await QuickAccessCoordinator.ToggleAsync(gateway, "apex", "Apex Legends", replaced.List.Items);
        Assert.Equal(QuickAccessOutcomeKind.Updated, removed.Kind);
        Assert.Equal(2, removed.List!.Items.Count);
    }

    private sealed class FakeQuickAccessGateway : IQuickAccessGateway
    {
        private readonly List<QuickAccessItem> _items;
        public FakeQuickAccessGateway(IEnumerable<QuickAccessItem> initial) => _items = new List<QuickAccessItem>(initial);
        public IReadOnlyList<QuickAccessItem> Current => _items;

        public Task<QuickAccessList> GetAsync(CancellationToken cancellationToken = default) =>
            Task.FromResult(new QuickAccessList(3, _items.ToArray()));

        public Task<QuickAccessList> AddAsync(string gameId, CancellationToken cancellationToken = default)
        {
            if (_items.Count >= 3)
            {
                throw new DiagnosticEngineException("QUICK_ACCESS_FULL", "Acesso Rápido cheio.", quickAccessItems: _items.ToArray());
            }
            _items.Add(new QuickAccessItem(gameId, gameId, null, null, null, null));
            return GetAsync(cancellationToken);
        }

        public Task<QuickAccessList> RemoveAsync(string gameId, CancellationToken cancellationToken = default)
        {
            _items.RemoveAll(i => string.Equals(i.GameId, gameId, StringComparison.OrdinalIgnoreCase));
            return GetAsync(cancellationToken);
        }

        public Task<QuickAccessList> ReplaceAsync(string removeGameId, string addGameId, CancellationToken cancellationToken = default)
        {
            var idx = _items.FindIndex(i => string.Equals(i.GameId, removeGameId, StringComparison.OrdinalIgnoreCase));
            if (idx < 0) throw new DiagnosticEngineException("GAME_NOT_FOUND", "Não encontrado.");
            _items[idx] = new QuickAccessItem(addGameId, addGameId, null, null, null, null);
            return GetAsync(cancellationToken);
        }
    }
}
