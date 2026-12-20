using System;
using System.Collections.Generic;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.GameDetails;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.Settings;
using Xunit;

namespace LagCheck.WinUI.Tests;

[Collection("Idioma")]
public sealed class GameDetailsAndSettingsTests : IDisposable
{
    private readonly AppLanguage _prevLang = LocalizationService.Instance.SelectedLanguage;

    public GameDetailsAndSettingsTests()
    {
        LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;
    }

    public void Dispose()
    {
        LocalizationService.Instance.SelectedLanguage = _prevLang;
    }

    [Fact]
    public void GameDetailsLogic_prefers_existing_IGDB_art_and_filters_game_tests()
    {
        var target = new GameDetailsTarget("fortnite", "epic_fn", "Fortnite");
        var catalogGame = new EngineCatalogGame(
            "fortnite",
            "Fortnite",
            @"C:\cache\fn_cover.jpg",
            "sa-east-1",
            "São Paulo",
            WidePath: @"C:\cache\fn_wide.jpg",
            IsPcNative: true);
        var installed = new LibraryGame(
            "epic_fn",
            "Fortnite",
            GamePlatform.EpicGames,
            IsInstalled: true,
            IsFavorite: false,
            IsLaunchable: true,
            LastPlayedEpochMs: null,
            LastLaunchedEpochMs: null,
            InstalledAtEpochMs: null,
            CoverArtworkPath: null,
            HeroArtworkPath: null,
            NetworkKind: GameNetworkKind.Supported,
            DiagnosticGameId: "fortnite",
            NetworkLabel: "São Paulo",
            Tags: Array.Empty<string>(),
            Description: null,
            AlsoIds: Array.Empty<string>(),
            SupportCase: "catalog",
            CoverCredit: "IGDB");
        var quickAccess = new QuickAccessList(3, new[]
        {
            new QuickAccessItem("fortnite", "Fortnite", null, "ready", 18.0, 2000),
        });
        var history = new[]
        {
            new EngineHistoryEntry("s1", "ready", 18.0, 2.0, 0.0, "sa-east-1", null, "fortnite", 2000, "Fortnite"),
            new EngineHistoryEntry("s2", "caution", 35.0, 6.0, 0.0, "sa-east-1", null, "valorant", 3000, "Valorant"),
        };

        var state = GameDetailsLogic.BuildState(
            target,
            catalogGame,
            installed,
            quickAccess,
            history,
            EngineStabilitySummary.Empty,
            fileExists: p => !string.IsNullOrWhiteSpace(p));

        Assert.True(state.IsInstalled);
        Assert.True(state.IsLaunchable);
        Assert.True(state.CanTest);
        Assert.True(state.IsInQuickAccess);
        Assert.True(state.HasIgdbCredit);
        Assert.Equal(@"C:\cache\fn_wide.jpg", state.WidePath);
        Assert.Single(state.GameTests);
        Assert.Equal("s1", state.GameTests[0].SessionId);
    }

    [Fact]
    public void GameDetailsLogic_disables_test_and_quick_access_for_solo_games()
    {
        var solo = new LibraryGame(
            "steam_solo",
            "Cities: Skylines",
            GamePlatform.Steam,
            IsInstalled: true,
            IsFavorite: false,
            IsLaunchable: true,
            LastPlayedEpochMs: null,
            LastLaunchedEpochMs: null,
            InstalledAtEpochMs: null,
            CoverArtworkPath: null,
            HeroArtworkPath: null,
            NetworkKind: GameNetworkKind.Offline,
            DiagnosticGameId: null,
            NetworkLabel: string.Empty,
            Tags: Array.Empty<string>(),
            Description: null,
            AlsoIds: Array.Empty<string>(),
            SupportCase: "solo");

        var state = GameDetailsLogic.BuildState(
            GameDetailsTarget.FromLibraryGame(solo),
            catalogGame: null,
            installedGame: solo,
            quickAccess: null,
            history: Array.Empty<EngineHistoryEntry>(),
            stability: null,
            fileExists: _ => false);

        Assert.True(state.IsSolo);
        Assert.False(state.CanTest);
        Assert.False(state.CanAddToQuickAccess);
        Assert.False(state.HasIgdbCredit);
        Assert.True(state.IsLaunchable);
    }

    [Fact]
    public void SettingsLogic_keeps_telemetry_enabled_by_default_and_maps_region_and_language_cleanly()
    {
        Assert.True(SettingsLogic.DefaultPreferences.AnalyticsEnabled);
        Assert.False(SettingsLogic.DefaultPreferences.OnboardingCompleted);
        Assert.Equal("complete", SettingsLogic.NormalizeCheckMode(null));
        Assert.Equal("quick", SettingsLogic.NormalizeCheckMode("QUICK"));
        Assert.Null(SettingsLogic.NormalizeManualRegionId("automatic"));
        Assert.Equal("sa-east-1", SettingsLogic.NormalizeManualRegionId(" sa-east-1 "));

        Assert.Equal("en", SettingsLogic.EffectiveLanguageToWire(AppLanguage.En));
        Assert.Equal("es", SettingsLogic.EffectiveLanguageToWire(AppLanguage.Es));
        Assert.Equal("pt-BR", SettingsLogic.EffectiveLanguageToWire(AppLanguage.PtBr));

        var regions = SettingsLogic.BuildRegionOptions(new[]
        {
            new EngineCatalogRegion("us-east-1", "NA", "N. Virginia", null, null),
            new EngineCatalogRegion("sa-east-1", "SA", "São Paulo", null, null),
        });

        Assert.Null(regions[0].Id);
        Assert.Equal("Automático", regions[0].Label);
        Assert.Equal(3, regions.Count);

        var unconfigured = SettingsLogic.FormatUpdateStatusDescription(new EngineUpdateStatus(false, null, "none", null));
        Assert.Contains("atualização", unconfigured, StringComparison.OrdinalIgnoreCase);

        var available = SettingsLogic.FormatUpdateStatusDescription(new EngineUpdateStatus(true, 1765000000000, "available", "0.4.0"));
        Assert.Contains("0.4.0", available);
    }
}
