using System;
using Microsoft.UI.Dispatching;
using Microsoft.UI.Xaml;
using Microsoft.Windows.AppNotifications;
using LagCheck.WinUI.Diagnostic;

namespace LagCheck.WinUI.Notifications;

/// <summary>
/// Gerencia notificações locais do Windows App SDK para o lembrete pré-partida (desligado por padrão).
/// Nunca inicia medição automática, não mede em segundo plano e não interage com processos de jogo.
/// </summary>
public sealed class WindowsReminderService : IDisposable
{
    private readonly DispatcherTimer _timer;
    private readonly Func<string?, string?> _resolveGameTitle;
    private bool _registered;
    private bool _disposed;
    private bool _enabled;
    private int _hour = 20;
    private int _minute;
    private string? _gameId;
    private DateOnly? _lastFiredLocalDate;

    public event Action<string?>? ReminderActivated;

    public WindowsReminderService(DispatcherQueue dispatcherQueue, Func<string?, string?> resolveGameTitle)
    {
        _resolveGameTitle = resolveGameTitle ?? (_ => null);
        _timer = new DispatcherTimer
        {
            Interval = TimeSpan.FromSeconds(30),
        };
        _timer.Tick += (_, _) => EvaluateSchedule();
    }

    public void InitializeNotifications()
    {
        if (_disposed || _registered) return;
        try
        {
            AppNotificationManager.Default.NotificationInvoked += OnNotificationInvoked;
            AppNotificationManager.Default.Register();
            _registered = true;
        }
        catch (Exception error)
        {
            // Ambiente sem serviço de notificação do Windows: segue sem falhar, mas deixa rastro.
            App.LogCrash("Lembrete: registro", error);
        }
    }

    public void ApplySettings(EngineSettings settings)
    {
        if (_disposed || settings is null) return;
        _enabled = settings.ReminderEnabled;
        _hour = settings.ReminderHour;
        _minute = settings.ReminderMinute;
        _gameId = settings.ReminderGameId;

        if (_enabled)
        {
            InitializeNotifications();
            if (!_timer.IsEnabled) _timer.Start();
            EvaluateSchedule();
        }
        else
        {
            _timer.Stop();
        }
    }

    private void EvaluateSchedule()
    {
        if (_disposed || !_enabled) return;
        var now = DateTimeOffset.Now;
        if (!PreMatchReminderLogic.ShouldFireNow(now, _enabled, _hour, _minute, _lastFiredLocalDate))
        {
            return;
        }

        _lastFiredLocalDate = DateOnly.FromDateTime(now.DateTime);
        ShowReminderNotification();
    }

    private void ShowReminderNotification()
    {
        if (!_registered) InitializeNotifications();
        if (!_registered) return;

        try
        {
            var gameTitle = _resolveGameTitle(_gameId);
            var payload = PreMatchReminderLogic.BuildPayload(_gameId, gameTitle, _hour, _minute);
            var xml = PreMatchReminderLogic.BuildToastXml(payload);
            AppNotificationManager.Default.Show(new AppNotification(xml));
        }
        catch (Exception error)
        {
            // Falha ao exibir notificação nunca derruba o app nem inicia medição.
            App.LogCrash("Lembrete: envio", error);
        }
    }

    private void OnNotificationInvoked(AppNotificationManager sender, AppNotificationActivatedEventArgs args)
    {
        if (_disposed) return;
        if (PreMatchReminderLogic.TryParseLaunchArgument(args.Argument, out var gameId))
        {
            ReminderActivated?.Invoke(gameId);
        }
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        _timer.Stop();
        if (_registered)
        {
            try
            {
                AppNotificationManager.Default.NotificationInvoked -= OnNotificationInvoked;
            }
            catch
            {
                // Ignora erro ao desinscrever durante encerramento.
            }
        }
    }
}
