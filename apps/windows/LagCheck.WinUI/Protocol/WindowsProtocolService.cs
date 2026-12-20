using System;
using System.IO;
using System.IO.Pipes;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Microsoft.Win32;
using Microsoft.Windows.AppLifecycle;
using Microsoft.Windows.AppNotifications;
using Windows.ApplicationModel.Activation;
using LagCheck.WinUI.Notifications;

namespace LagCheck.WinUI.Protocol;

public static class ProtocolRegistrar
{
    public static void EnsurePerUserRegistered()
    {
        try
        {
            var exePath = Environment.ProcessPath;
            if (string.IsNullOrWhiteSpace(exePath)
                || !exePath.EndsWith("LagCheck.WinUI.exe", StringComparison.OrdinalIgnoreCase))
            {
                return;
            }

            var entries = ProtocolRegistrationBuilder.BuildPerUserEntries(exePath);
            if (entries is null) return;

            foreach (var entry in entries)
            {
                using var key = Registry.CurrentUser.CreateSubKey(entry.SubKey, writable: true);
                key?.SetValue(entry.ValueName, entry.ValueData, RegistryValueKind.String);
            }
        }
        catch
        {
            // Registro por usuário é melhor esforço; nunca impede o app de abrir.
        }
    }
}

public sealed class SingleInstanceActivationRelay : IDisposable
{
    private const int MaxPayloadBytes = 4096;
    private static readonly TimeSpan ClientReadTimeout = TimeSpan.FromSeconds(2);
    private readonly CancellationTokenSource _cts = new();
    private Task? _listenTask;
    private bool _disposed;

    public event Action<ActivationIntent>? IntentReceived;

    public static string BuildPipeName()
    {
        var user = Environment.UserName ?? "default";
        var sb = new StringBuilder("LagCheck.WinUI.Activation.");
        foreach (var ch in user)
        {
            sb.Append(char.IsLetterOrDigit(ch) ? ch : '_');
        }
        return sb.ToString();
    }

    public static bool TryForwardArgsToRunningInstance(string[] args)
    {
        var intent = ProtocolActivationParser.ParseCommandLineArgs(args);
        if (intent.Kind == ActivationIntentKind.None)
        {
            return false;
        }

        var line = intent.Kind switch
        {
            ActivationIntentKind.DuelUri when !string.IsNullOrWhiteSpace(intent.DuelUri) => intent.DuelUri,
            ActivationIntentKind.OpenReminder => string.IsNullOrWhiteSpace(intent.GameId)
                ? "action=open_reminder"
                : $"action=open_reminder&gameId={Uri.EscapeDataString(intent.GameId)}",
            _ => null,
        };
        if (string.IsNullOrWhiteSpace(line)) return false;

        try
        {
            using var client = new NamedPipeClientStream(".", BuildPipeName(), PipeDirection.Out, PipeOptions.CurrentUserOnly);
            client.Connect(500);
            var bytes = Encoding.UTF8.GetBytes(line + "\n");
            if (bytes.Length > MaxPayloadBytes) return false;
            client.Write(bytes, 0, bytes.Length);
            client.Flush();
            return true;
        }
        catch
        {
            return false;
        }
    }

    public void StartListening()
    {
        if (_disposed || _listenTask is not null) return;
        _listenTask = Task.Run(() => ListenLoopAsync(_cts.Token));
    }

    public static ActivationIntent ExtractIntent(AppActivationArguments? activatedArgs, string[]? fallbackCommandLineArgs = null)
    {
        if (activatedArgs is not null)
        {
            switch (activatedArgs.Kind)
            {
                case ExtendedActivationKind.Protocol when activatedArgs.Data is IProtocolActivatedEventArgs proto:
                {
                    var intent = ProtocolActivationParser.ParseRawArguments(proto.Uri?.AbsoluteUri);
                    if (intent.Kind != ActivationIntentKind.None) return intent;
                    break;
                }
                case ExtendedActivationKind.Launch when activatedArgs.Data is ILaunchActivatedEventArgs launch:
                {
                    var intent = ProtocolActivationParser.ParseRawArguments(launch.Arguments);
                    if (intent.Kind != ActivationIntentKind.None) return intent;
                    break;
                }
                case ExtendedActivationKind.AppNotification when activatedArgs.Data is AppNotificationActivatedEventArgs notif:
                {
                    if (PreMatchReminderLogic.TryParseLaunchArgument(notif.Argument, out var gameId))
                    {
                        return new ActivationIntent(ActivationIntentKind.OpenReminder, GameId: gameId);
                    }
                    break;
                }
            }
        }

        if (fallbackCommandLineArgs is { Length: > 0 })
        {
            return ProtocolActivationParser.ParseCommandLineArgs(fallbackCommandLineArgs);
        }

        return new ActivationIntent(ActivationIntentKind.None);
    }

    private async Task ListenLoopAsync(CancellationToken ct)
    {
        var pipeName = BuildPipeName();
        while (!ct.IsCancellationRequested)
        {
            try
            {
                using var server = new NamedPipeServerStream(
                    pipeName,
                    PipeDirection.In,
                    1,
                    PipeTransmissionMode.Byte,
                    PipeOptions.Asynchronous | PipeOptions.CurrentUserOnly);

                await server.WaitForConnectionAsync(ct).ConfigureAwait(false);

                var line = await PipeActivationReader.ReadLineWithTimeoutAsync(server, ClientReadTimeout, ct).ConfigureAwait(false);
                if (!string.IsNullOrWhiteSpace(line) && line.Length <= 2048)
                {
                    var intent = ProtocolActivationParser.ParseRawArguments(line);
                    if (intent.Kind != ActivationIntentKind.None)
                    {
                        IntentReceived?.Invoke(intent);
                    }
                }
            }
            catch (OperationCanceledException) when (!ct.IsCancellationRequested)
            {
                // Conexão presa foi descartada no timeout; continua ouvindo novas ativações.
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch
            {
                try { await Task.Delay(250, ct).ConfigureAwait(false); }
                catch (OperationCanceledException) { break; }
            }
        }
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        _cts.Cancel();
        _cts.Dispose();
    }
}
