using System;
using System.Collections.Generic;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using Xunit;

namespace LagCheck.WinUI.Tests;

// O idioma é global: fixa PT-BR e não roda em paralelo com os testes que o trocam.
[Collection("Idioma")]
public sealed class GamePillsTests : IDisposable
{
    private readonly AppLanguage _previousLanguage = LocalizationService.Instance.SelectedLanguage;

    public GamePillsTests() => LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;

    public void Dispose() => LocalizationService.Instance.SelectedLanguage = _previousLanguage;

    private static LibraryGame MakeGame(
        GamePlatform platform = GamePlatform.Steam,
        IReadOnlyList<string>? tags = null)
    {
        return new LibraryGame(
            Id: "game_test_1",
            Title: "Super Game",
            Platform: platform,
            IsInstalled: true,
            IsFavorite: false,
            IsLaunchable: true,
            LastPlayedEpochMs: null,
            LastLaunchedEpochMs: null,
            InstalledAtEpochMs: null,
            CoverArtworkPath: null,
            HeroArtworkPath: null,
            NetworkKind: GameNetworkKind.Supported,
            DiagnosticGameId: "supergame",
            NetworkLabel: "Conexão suportada",
            Tags: tags ?? Array.Empty<string>(),
            Description: null,
            AlsoIds: Array.Empty<string>());
    }

    [Fact]
    public void Labels_PreservesOrder_FromTags()
    {
        var game = MakeGame(tags: new[] { "Tiro", "Estratégia", "Corrida", "Casual" });
        var labels = GamePills.Labels(game);

        Assert.Equal(4, labels.Count);
        Assert.Equal("Tiro", labels[0]);
        Assert.Equal("Estratégia", labels[1]);
        Assert.Equal("Corrida", labels[2]);
        Assert.Equal("Casual", labels[3]);
    }

    [Fact]
    public void Labels_RespectsMaxLimit_Default4AndCustom()
    {
        var game = MakeGame(tags: new[] { "Ação", "Aventura", "RPG", "Indie", "Casual" });

        var defaultLabels = GamePills.Labels(game);
        Assert.Equal(4, defaultLabels.Count);

        var customLabels = GamePills.Labels(game, max: 2);
        Assert.Equal(2, customLabels.Count);
        Assert.Equal("Ação", customLabels[0]);
        Assert.Equal("Aventura", customLabels[1]);
    }

    [Fact]
    public void Labels_Deduplicates_IgnoringCaseAndAccents()
    {
        var game = MakeGame(tags: new[] { "Ação", "acao", "AÇÃO", "Aventura", "Indie" });
        var labels = GamePills.Labels(game);

        Assert.Equal(3, labels.Count);
        Assert.Equal("Ação", labels[0]);
        Assert.Equal("Aventura", labels[1]);
        Assert.Equal("Indie", labels[2]);
    }

    [Fact]
    public void Labels_FiltersOut_PlatformNames()
    {
        var game = MakeGame(
            platform: GamePlatform.Steam,
            tags: new[] { "Steam", "PC", "Windows", "Epic Games", "Xbox", "Tático", "Simulação" });
        var labels = GamePills.Labels(game);

        Assert.Equal(2, labels.Count);
        Assert.Equal("Tático", labels[0]);
        Assert.Equal("Simulação", labels[1]);
    }

    [Fact]
    public void Labels_LimitsTagsToFour_ExcludingPlatformTags()
    {
        var game = MakeGame(
            platform: GamePlatform.EpicGames,
            tags: new[] { "PC", "Epic Games", "Sobrevivência", "Zumbis", "Terror", "Mundo Aberto", "Indie" });

        var labels = GamePills.Labels(game);

        // Deve filtrar "PC" e "Epic Games" e limitar a 4
        Assert.Equal(4, labels.Count);
        Assert.Equal("Sobrevivência", labels[0]);
        Assert.Equal("Zumbis", labels[1]);
        Assert.Equal("Terror", labels[2]);
        Assert.Equal("Mundo Aberto", labels[3]);
    }

    [Fact]
    public void Labels_ReturnsEmpty_WhenNoLabelsAvailable()
    {
        var game = MakeGame(
            tags: new[] { "PC", "Steam", "Windows" });

        var labels = GamePills.Labels(game);
        Assert.Empty(labels);
    }
}
