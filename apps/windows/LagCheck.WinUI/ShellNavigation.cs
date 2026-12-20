using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Duel;
using LagCheck.WinUI.GameDetails;
using LagCheck.WinUI.Library;

namespace LagCheck.WinUI;

public sealed record HistoryNavigationFilter(string? GameId, string? GameTitle);

/// <summary>Pages request navigation; the shell owns the actual Frame and diagnostic context.</summary>
public static class ShellNavigation
{
    private static Action<string?, string?>? _openDiagnostic;
    private static Action<string?, string?>? _confirmDiagnostic;
    private static Action<NavigationRoute>? _navigate;
    private static Action<LibraryGame, NavigationRoute>? _openGame;
    private static Action<GameDetailsTarget, NavigationRoute>? _openCatalogGame;
    private static Action<string?, string?>? _openHistory;
    private static Action<DuelNavigationArgs>? _openDuel;
    private static Action<string, string?, string?, string?>? _startDuelMeasurement;

    public static void Configure(
        Action<string?, string?> openDiagnostic,
        Action<NavigationRoute>? navigate = null,
        Action<LibraryGame, NavigationRoute>? openGame = null,
        Action<string?, string?>? openHistory = null,
        Action<string?, string?>? confirmDiagnostic = null,
        Action<GameDetailsTarget, NavigationRoute>? openCatalogGame = null,
        Action<DuelNavigationArgs>? openDuel = null,
        Action<string, string?, string?, string?>? startDuelMeasurement = null)
    {
        _openDiagnostic = openDiagnostic ?? throw new ArgumentNullException(nameof(openDiagnostic));
        _navigate = navigate;
        _openGame = openGame;
        _openHistory = openHistory;
        _confirmDiagnostic = confirmDiagnostic;
        _openCatalogGame = openCatalogGame;
        _openDuel = openDuel;
        _startDuelMeasurement = startDuelMeasurement;
    }

    public static bool OpenDuel(string? initialUri = null, DiagnosticResult? completedOpponentResult = null)
    {
        if (_openDuel is not null)
        {
            _openDuel(new DuelNavigationArgs(initialUri, completedOpponentResult));
            return true;
        }
        return Navigate(NavigationRoute.Duel);
    }

    public static bool StartDuelMeasurement(
        string challengerUri,
        string? gameId,
        string? gameTitle,
        string? regionChoice = null)
    {
        if (_startDuelMeasurement is not null)
        {
            _startDuelMeasurement(challengerUri, gameId, gameTitle, regionChoice);
            return true;
        }
        return NavigateToDiagnostic(gameId, gameTitle);
    }

    public static bool OpenDiagnostic(string? gameId, string? gameTitle) => NavigateToDiagnostic(gameId, gameTitle);

    public static bool ConfirmDiagnostic(string? gameId, string? gameTitle)
    {
        if (_confirmDiagnostic is not null)
        {
            _confirmDiagnostic(gameId, gameTitle);
            return true;
        }
        return NavigateToDiagnostic(gameId, gameTitle);
    }

    public static bool NavigateToDiagnostic(string? gameId, string? gameTitle)
    {
        if (_openDiagnostic is null) return false;
        _openDiagnostic(gameId, gameTitle);
        return true;
    }

    public static bool Navigate(NavigationRoute route)
    {
        if (_navigate is null) return false;
        _navigate(route);
        return true;
    }

    /// <summary>Abre o Histórico geral (null) ou já filtrado para um jogo específico.</summary>
    public static bool OpenHistory(string? gameId = null, string? gameTitle = null)
    {
        if (_openHistory is not null)
        {
            _openHistory(gameId, gameTitle);
            return true;
        }
        return Navigate(NavigationRoute.History);
    }

    /// <summary>Abre a tela de Detalhes; <paramref name="backRoute"/> define o destino do botão Voltar.</summary>
    public static bool OpenGameDetails(LibraryGame game, NavigationRoute backRoute)
    {
        if (_openGame is null) return false;
        _openGame(game, backRoute);
        return true;
    }

    public static bool OpenGameDetails(GameDetailsTarget target, NavigationRoute backRoute)
    {
        if (_openCatalogGame is not null)
        {
            _openCatalogGame(target, backRoute);
            return true;
        }
        if (target.LibraryGame is not null)
        {
            return OpenGameDetails(target.LibraryGame, backRoute);
        }
        return false;
    }
}
