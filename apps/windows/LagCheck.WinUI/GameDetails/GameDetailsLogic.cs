using System;
using System.Collections.Generic;
using System.Linq;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.GameDetails;

public sealed record GameDetailsTarget(
    string? CatalogGameId,
    string? LibraryGameId,
    string Title,
    string? CoverPath = null,
    string? WidePath = null,
    string? CoverCredit = null,
    bool IsPcNative = true,
    LibraryGame? LibraryGame = null)
{
    public static GameDetailsTarget FromLibraryGame(LibraryGame game) => new(
        CatalogGameId: game.DiagnosticGameId,
        LibraryGameId: game.Id,
        Title: game.Title,
        CoverPath: game.CoverArtworkPath,
        WidePath: game.HeroArtworkPath,
        CoverCredit: game.CoverCredit,
        IsPcNative: !game.IsEstimate,
        LibraryGame: game);

    public static GameDetailsTarget FromCatalogGame(EngineCatalogGame game, LibraryGame? installed = null) => new(
        CatalogGameId: game.Id,
        LibraryGameId: installed?.Id,
        Title: game.Name,
        CoverPath: game.CoverPath ?? installed?.CoverArtworkPath,
        WidePath: game.WidePath ?? installed?.HeroArtworkPath,
        CoverCredit: game.CoverCredit,
        IsPcNative: game.IsPcNative,
        LibraryGame: installed);
}

public sealed record GameDetailsState(
    string Title,
    string? DiagnosticGameId,
    string? LibraryGameId,
    bool IsInstalled,
    bool IsLaunchable,
    bool CanTest,
    bool IsSolo,
    bool IsEstimate,
    bool CanAddToQuickAccess,
    bool IsInQuickAccess,
    string? CoverPath,
    string? WidePath,
    bool HasIgdbCredit,
    string ContextLabel,
    EngineHistoryEntry? LatestTest,
    IReadOnlyList<EngineHistoryEntry> GameTests,
    EngineStabilitySummary Stability);

/// <summary>
/// Regras puras da tela do jogo (`GameDetailsPage`): combina catálogo remoto, biblioteca instalada,
/// Acesso Rápido (3 vagas) e histórico/estabilidade vindos do motor.
/// </summary>
public static class GameDetailsLogic
{
    public static GameDetailsState BuildState(
        GameDetailsTarget target,
        EngineCatalogGame? catalogGame,
        LibraryGame? installedGame,
        QuickAccessList? quickAccess,
        IReadOnlyList<EngineHistoryEntry>? history,
        EngineStabilitySummary? stability,
        Func<string?, bool> fileExists)
    {
        var diagnosticId = !string.IsNullOrWhiteSpace(catalogGame?.Id)
            ? catalogGame!.Id
            : target.CatalogGameId;

        var title = !string.IsNullOrWhiteSpace(catalogGame?.Name)
            ? catalogGame!.Name
            : (!string.IsNullOrWhiteSpace(installedGame?.Title) ? installedGame!.Title : target.Title);

        var isInstalled = installedGame?.IsInstalled ?? false;
        var isLaunchable = isInstalled && (installedGame?.IsLaunchable ?? false);

        var supportCase = installedGame is not null
            ? InstalledPcGrouper.ResolveSupportCase(installedGame)
            : (string.IsNullOrWhiteSpace(diagnosticId) ? "general" : "catalog");

        var isSolo = string.Equals(supportCase, "solo", StringComparison.OrdinalIgnoreCase);
        var canTest = !isSolo && (catalogGame is not null || !string.IsNullOrWhiteSpace(diagnosticId) || isInstalled);
        var isEstimate = catalogGame is not null ? !catalogGame.IsPcNative : (installedGame?.IsEstimate ?? !target.IsPcNative);

        var igdbWide = FirstValid(fileExists, catalogGame?.WidePath, target.WidePath);
        var igdbCover = FirstValid(fileExists, catalogGame?.CoverPath, target.CoverPath);
        var libHero = FirstValid(fileExists, installedGame?.HeroArtworkPath);
        var libCover = FirstValid(fileExists, installedGame?.CoverArtworkPath);

        var widePath = igdbWide ?? libHero ?? igdbCover ?? libCover;
        var coverPath = igdbCover ?? libCover;
        var hasIgdbCredit = igdbWide is not null
            || igdbCover is not null
            || (string.Equals(installedGame?.CoverCredit, "IGDB", StringComparison.OrdinalIgnoreCase) && (libHero is not null || libCover is not null));

        var canQuickAccess = !string.IsNullOrWhiteSpace(diagnosticId) && !isSolo;
        var isInQuickAccess = canQuickAccess
            && quickAccess is not null
            && quickAccess.Items.Any(i => string.Equals(i.GameId, diagnosticId, StringComparison.OrdinalIgnoreCase));

        var contextParts = new List<string>();
        if (isEstimate)
        {
            contextParts.Add(Strings.Tr("ESTIMATIVA"));
        }
        contextParts.Add("PC");
        if (isInstalled)
        {
            contextParts.Add(Strings.Tr("NO PC"));
        }
        var contextLabel = string.Join(" · ", contextParts);

        var gameTests = FilterGameTests(history, diagnosticId, title);
        var latestTest = gameTests.FirstOrDefault();

        return new GameDetailsState(
            Title: title,
            DiagnosticGameId: diagnosticId,
            LibraryGameId: installedGame?.Id ?? target.LibraryGameId,
            IsInstalled: isInstalled,
            IsLaunchable: isLaunchable,
            CanTest: canTest,
            IsSolo: isSolo,
            IsEstimate: isEstimate,
            CanAddToQuickAccess: canQuickAccess,
            IsInQuickAccess: isInQuickAccess,
            CoverPath: coverPath,
            WidePath: widePath,
            HasIgdbCredit: hasIgdbCredit,
            ContextLabel: contextLabel,
            LatestTest: latestTest,
            GameTests: gameTests,
            Stability: stability ?? EngineStabilitySummary.Empty);
    }

    public static IReadOnlyList<EngineHistoryEntry> FilterGameTests(
        IReadOnlyList<EngineHistoryEntry>? history,
        string? diagnosticGameId,
        string? gameTitle)
    {
        if (history is null || history.Count == 0)
        {
            return Array.Empty<EngineHistoryEntry>();
        }

        return history
            .Where(entry => MatchesGame(entry, diagnosticGameId, gameTitle))
            .OrderByDescending(entry => entry.CapturedAtEpochMs ?? long.MinValue)
            .ToArray();
    }

    public static bool MatchesGame(EngineHistoryEntry entry, string? diagnosticGameId, string? gameTitle)
    {
        if (!string.IsNullOrWhiteSpace(diagnosticGameId)
            && !SessionHistoryStore.IsGeneralId(entry.GameId)
            && string.Equals(entry.GameId?.Trim(), diagnosticGameId.Trim(), StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }

        if (!string.IsNullOrWhiteSpace(gameTitle)
            && !string.IsNullOrWhiteSpace(entry.GameTitle)
            && string.Equals(entry.GameTitle.Trim(), gameTitle.Trim(), StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }

        return false;
    }

    private static string? FirstValid(Func<string?, bool> exists, params string?[] paths)
    {
        foreach (var path in paths)
        {
            if (!string.IsNullOrWhiteSpace(path) && exists(path))
            {
                return path;
            }
        }
        return null;
    }
}
