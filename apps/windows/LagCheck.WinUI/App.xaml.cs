using System;
using System.Collections.Generic;
using System.Collections.Specialized;
using System.Linq;
using System.Threading.Tasks;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Windowing;
using Microsoft.UI.Xaml;
using Microsoft.Windows.AppLifecycle;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Library;
using LagCheck.WinUI.Localization;
using LagCheck.WinUI.Notifications;
using LagCheck.WinUI.Protocol;
using LagCheck.WinUI.Tray;
using LagCheck.WinUI.Windowing;

namespace LagCheck.WinUI;

public partial class App : Application
{
    private readonly Dictionary<string, string> _catalogNames = new(StringComparer.OrdinalIgnoreCase);
    private Window? _window;
    private WindowsTrayIconService? _trayIcon;
    private WindowsReminderService? _reminderService;
    private SingleInstanceActivationRelay? _activationRelay;
    private DispatcherTimer? _trayExpiryTimer;
    private bool _shuttingDown;
    private bool _allowExit;
    private string? _lastIntentKey;
    private long _lastIntentTickMs;

    public App()
    {
        InitializeComponent();
        // Registro de falhas: se o app fechar sozinho, o motivo fica em %LOCALAPPDATA%\LagCheck\crash.log
        UnhandledException += (_, e) => LogCrash("XAML", e.Exception);
        AppDomain.CurrentDomain.UnhandledException += (_, e) => LogCrash("AppDomain", e.ExceptionObject as Exception);
        TaskScheduler.UnobservedTaskException += (_, e) => LogCrash("Task", e.Exception);
#if DEBUG
        // Diagnóstico de fechamento súbito: toda exceção lançada (mesmo as tratadas) vai para firstchance.log.
        AppDomain.CurrentDomain.FirstChanceException += (_, e) => LogFirstChance(e.Exception);
#endif
    }

    private static void LogFirstChance(Exception error)
    {
        try
        {
            var dir = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "LagCheck");
            System.IO.Directory.CreateDirectory(dir);
            var file = System.IO.Path.Combine(dir, "firstchance.log");
            if (System.IO.File.Exists(file) && new System.IO.FileInfo(file).Length > 400_000) System.IO.File.Delete(file);
            var text = error.ToString();
            if (text.Length > 1500) text = text[..1500];
            System.IO.File.AppendAllText(file, $"[{DateTime.Now:HH:mm:ss.fff}] {text}\n--\n");
        }
        catch { }
    }

    internal static void LogCrash(string source, Exception? error)
    {
        try
        {
            var dir = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "LagCheck");
            System.IO.Directory.CreateDirectory(dir);
            System.IO.File.AppendAllText(System.IO.Path.Combine(dir, "crash.log"), $"[{DateTime.Now:yyyy-MM-dd HH:mm:ss}] {source}: {error}\n\n");
        }
        catch { /* o log nunca pode causar outra falha */ }
    }

    protected override void OnLaunched(LaunchActivatedEventArgs args)
    {
        ProtocolRegistrar.EnsurePerUserRegistered();

        WinUiEngineComposition.ConfigurePageServices();
        LibraryPageServices.ConfigureDiagnosticNavigator(new ShellLibraryDiagnosticNavigator());
        CatalogPageServices.Configure(new LocalEngineCatalogBridge(WinUiEngineComposition.Client));
        SessionHistoryServices.Store.Initialize(WinUiEngineComposition.Client);

        _window = new MainWindow();
        _window.AppWindow.Closing += OnMainWindowClosing;
        _window.Closed += (_, _) =>
        {
            DisposeStage7Services();
            _ = ShutdownEngineAsync();
        };
        _window.Activate();

        InitializeStage7Services();

        _ = RefreshInitialStateAsync();
    }

    private void InitializeStage7Services()
    {
        if (_window is null) return;
        var dispatcher = _window.DispatcherQueue;

        _trayIcon = new WindowsTrayIconService();
        _trayIcon.OpenRequested += () => dispatcher.TryEnqueue(RestoreMainWindow);
        _trayIcon.QuickTestRequested += (gameId, gameTitle) => dispatcher.TryEnqueue(() =>
        {
            RestoreMainWindow();
            ShellChrome.Shell?.QuickTestFromTray(gameId, gameTitle);
        });
        _trayIcon.ExitRequested += () => dispatcher.TryEnqueue(ExitApplication);
        _trayIcon.Initialize();

        _trayExpiryTimer = new DispatcherTimer { Interval = TimeSpan.FromMinutes(5) };
        _trayExpiryTimer.Tick += (_, _) => _ = RefreshTrayStateAsync();
        _trayExpiryTimer.Start();

        SessionHistoryServices.Store.Entries.CollectionChanged += OnHistoryCollectionChanged;
        WinUiEngineComposition.Client.ResultReceived += OnEngineResultReceived;
        WinUiEngineComposition.Client.SettingsUpdated += OnEngineSettingsUpdated;
        LocalizationService.Instance.LanguageChanged += OnLanguageChanged;

        _reminderService = new WindowsReminderService(dispatcher, ResolveGameTitle);
        _reminderService.InitializeNotifications();
        _reminderService.ReminderActivated += gameId => dispatcher.TryEnqueue(() =>
        {
            RestoreMainWindow();
            DispatchIntent(new ActivationIntent(ActivationIntentKind.OpenReminder, GameId: gameId));
        });

        try
        {
            AppInstance.GetCurrent().Activated += (_, activationArgs) =>
            {
                var intent = SingleInstanceActivationRelay.ExtractIntent(activationArgs);
                dispatcher.TryEnqueue(() =>
                {
                    RestoreMainWindow();
                    DispatchIntent(intent);
                });
            };
        }
        catch
        {
            // AppLifecycle indisponível neste contexto.
        }

        _activationRelay = new SingleInstanceActivationRelay();
        _activationRelay.IntentReceived += intent => dispatcher.TryEnqueue(() =>
        {
            RestoreMainWindow();
            DispatchIntent(intent);
        });
        _activationRelay.StartListening();

        var initialIntent = SingleInstanceActivationRelay.ExtractIntent(
            TryGetActivatedArgs(),
            Environment.GetCommandLineArgs());
        if (initialIntent.Kind != ActivationIntentKind.None)
        {
            dispatcher.TryEnqueue(DispatcherQueuePriority.Low, () => DispatchIntent(initialIntent));
        }
    }

    private async Task RefreshInitialStateAsync()
    {
        await SessionHistoryServices.Store.TryRefreshAsync(WinUiEngineComposition.Client);
        await RefreshCatalogNamesAsync();
        await RefreshReminderSettingsAsync();
        await RefreshTrayStateAsync();
    }

    private async Task RefreshCatalogNamesAsync()
    {
        try
        {
            var cat = await CatalogPageServices.Bridge.LoadAllSnapshotV2Async();
            foreach (var game in cat.Games)
            {
                if (!string.IsNullOrWhiteSpace(game.Id) && !string.IsNullOrWhiteSpace(game.Name))
                {
                    _catalogNames[game.Id] = game.Name;
                }
            }
        }
        catch
        {
            // Melhor esforço para exibir nome do jogo no lembrete.
        }
    }

    private async Task RefreshReminderSettingsAsync()
    {
        if (_reminderService is null) return;
        try
        {
            var settings = await WinUiEngineComposition.Client.GetSettingsAsync();
            _window?.DispatcherQueue.TryEnqueue(() => _reminderService?.ApplySettings(settings));
        }
        catch
        {
            // Lembrete permanece desligado por padrão até o host responder.
        }
    }

    private async Task RefreshTrayStateAsync()
    {
        if (_trayIcon is null || _shuttingDown) return;

        QuickAccessList? quickAccess = null;
        try
        {
            quickAccess = await WinUiEngineComposition.Client.GetQuickAccessAsync();
        }
        catch
        {
            // Usa fallback sem itens de Acesso Rápido.
        }

        var latest = SessionHistoryServices.Store.Entries.FirstOrDefault();
        var latestEngineEntry = latest is null
            ? null
            : new EngineHistoryEntry(
                SessionId: latest.SessionId,
                Verdict: latest.Verdict,
                PingMs: latest.PingMs,
                JitterMs: latest.JitterMs,
                PacketLossPercentage: latest.PacketLossPercentage,
                RegionId: latest.RegionId,
                ProfileId: null,
                GameId: latest.GameId,
                CapturedAtEpochMs: latest.HasCapturedAt ? latest.CapturedAt.ToUnixTimeMilliseconds() : null,
                GameTitle: latest.GameTitle,
                ObservedTransport: latest.NetworkType);

        var status = TrayStatusBuilder.BuildStatus(latestEngineEntry, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
        _trayIcon.UpdateState(status, quickAccess);
    }

    private string? ResolveGameTitle(string? gameId)
    {
        if (string.IsNullOrWhiteSpace(gameId)) return null;
        return _catalogNames.TryGetValue(gameId.Trim(), out var name) ? name : gameId.Trim();
    }

    private void OnHistoryCollectionChanged(object? sender, NotifyCollectionChangedEventArgs e) =>
        _window?.DispatcherQueue.TryEnqueue(() => _ = RefreshTrayStateAsync());

    private void OnEngineResultReceived(object? sender, DiagnosticResult result) =>
        _window?.DispatcherQueue.TryEnqueue(() => _ = RefreshTrayStateAsync());

    private void OnEngineSettingsUpdated(object? sender, EngineSettings settings) =>
        _window?.DispatcherQueue.TryEnqueue(() => _reminderService?.ApplySettings(settings));

    private void OnLanguageChanged() =>
        _window?.DispatcherQueue.TryEnqueue(() => _ = RefreshTrayStateAsync());

    private void OnMainWindowClosing(AppWindow sender, AppWindowClosingEventArgs args)
    {
        if (TrayClosePolicy.ShouldHideToTray(_allowExit, WindowMode.MinimizeToTrayOnClose, _trayIcon?.IsAvailable ?? false))
        {
            args.Cancel = true;
            WindowMode.HideToTray();
        }
    }

    private void RestoreMainWindow()
    {
        WindowMode.RestoreFromTray();
    }

    private void ExitApplication()
    {
        _allowExit = true;
        DisposeStage7Services();
        _window?.Close();
    }

    private void DispatchIntent(ActivationIntent intent)
    {
        if (intent.Kind == ActivationIntentKind.None) return;

        var key = $"{intent.Kind}:{intent.DuelUri}:{intent.GameId}";
        var nowTick = Environment.TickCount64;
        if (string.Equals(_lastIntentKey, key, StringComparison.Ordinal) && (nowTick - _lastIntentTickMs) < 1500)
        {
            return;
        }
        _lastIntentKey = key;
        _lastIntentTickMs = nowTick;

        ShellChrome.Shell?.HandleActivationIntent(intent);
    }

    private static AppActivationArguments? TryGetActivatedArgs()
    {
        try
        {
            return AppInstance.GetCurrent().GetActivatedEventArgs();
        }
        catch
        {
            return null;
        }
    }

    private void DisposeStage7Services()
    {
        if (_trayExpiryTimer is not null)
        {
            _trayExpiryTimer.Stop();
            _trayExpiryTimer = null;
        }

        SessionHistoryServices.Store.Entries.CollectionChanged -= OnHistoryCollectionChanged;
        WinUiEngineComposition.Client.ResultReceived -= OnEngineResultReceived;
        WinUiEngineComposition.Client.SettingsUpdated -= OnEngineSettingsUpdated;
        LocalizationService.Instance.LanguageChanged -= OnLanguageChanged;

        _trayIcon?.Dispose();
        _trayIcon = null;

        _reminderService?.Dispose();
        _reminderService = null;

        _activationRelay?.Dispose();
        _activationRelay = null;
    }

    private async Task ShutdownEngineAsync()
    {
        if (_shuttingDown) return;
        _shuttingDown = true;
        try { await WinUiEngineComposition.ShutdownAsync(); }
        catch { /* Window shutdown must never be held by a host cleanup failure. */ }
    }
}
