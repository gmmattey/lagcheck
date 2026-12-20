using System.Collections.Concurrent;
using System.Diagnostics;
using System.Text;
using System.Text.Json;
using LagCheck.WinUI.Catalog;
using LagCheck.WinUI.Library;

namespace LagCheck.WinUI.Diagnostic;

internal interface IEngineProcessTransport : IAsyncDisposable
{
    event EventHandler? Exited;
    Task<bool> IsRunningAsync();
    Task StartAsync();
    Task WriteLineAsync(string line, CancellationToken cancellationToken);
    Task<string?> ReadLineAsync(CancellationToken cancellationToken);
    Task DrainErrorAsync();
}

internal sealed class ProcessEngineTransport : IEngineProcessTransport
{
    private static readonly UTF8Encoding Utf8NoBom = new(encoderShouldEmitUTF8Identifier: false);
    private readonly string _hostPath;
    private Process? _process;

    public ProcessEngineTransport(string hostPath)
    {
        _hostPath = hostPath;
    }

    public event EventHandler? Exited;

    public async Task<bool> IsRunningAsync()
    {
        var current = _process;
        if (current is null) return false;
        // Process.HasExited espera num handle; na thread de UI (STA) essa espera bombeia mensagens e
        // reentra no XAML no meio de um Loaded (E_UNEXPECTED / 0xc000027b). Checa fora da thread de UI.
        return await Task.Run(() => !current.HasExited).ConfigureAwait(false);
    }

    public Task StartAsync()
    {
        if (!File.Exists(_hostPath))
        {
            throw new DiagnosticEngineException("HOST_NOT_FOUND", "O motor de diagnóstico local não foi encontrado.");
        }

        var process = new Process
        {
            StartInfo = CreateProcessStartInfo(_hostPath),
            EnableRaisingEvents = true,
        };
        process.Exited += (_, _) => Exited?.Invoke(this, EventArgs.Empty);
        if (!process.Start())
        {
            process.Dispose();
            throw new DiagnosticEngineException("HOST_START_FAILED", "Não foi possível iniciar o motor de diagnóstico local.");
        }
        _process = process;
        return Task.CompletedTask;
    }

    public async Task WriteLineAsync(string line, CancellationToken cancellationToken)
    {
        var process = _process ?? throw new DiagnosticEngineException("HOST_OFFLINE", "O motor de diagnóstico não está disponível.");
        await process.StandardInput.WriteLineAsync(line.AsMemory(), cancellationToken).ConfigureAwait(false);
        await process.StandardInput.FlushAsync(cancellationToken).ConfigureAwait(false);
    }

    public Task<string?> ReadLineAsync(CancellationToken cancellationToken)
    {
        var process = _process ?? throw new DiagnosticEngineException("HOST_OFFLINE", "O motor de diagnóstico não está disponível.");
        return process.StandardOutput.ReadLineAsync(cancellationToken).AsTask();
    }

    // stderr is intentionally drained and not surfaced verbatim: host output can contain local paths.
    public async Task DrainErrorAsync()
    {
        var process = _process;
        if (process is null) return;
        try { await process.StandardError.ReadToEndAsync().ConfigureAwait(false); }
        catch (ObjectDisposedException) { }
    }

    private static ProcessStartInfo CreateProcessStartInfo(string hostPath)
    {
        var start = new ProcessStartInfo
        {
            UseShellExecute = false,
            RedirectStandardInput = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            StandardInputEncoding = Utf8NoBom,
            StandardOutputEncoding = Utf8NoBom,
            StandardErrorEncoding = Utf8NoBom,
            CreateNoWindow = true,
        };
        if (hostPath.EndsWith(".bat", StringComparison.OrdinalIgnoreCase))
        {
            var bin = Path.GetDirectoryName(hostPath) ?? throw new DiagnosticEngineException("HOST_LAYOUT_INVALID", "A instalação do motor local está incompleta.");
            var installRoot = Directory.GetParent(bin)?.FullName ?? throw new DiagnosticEngineException("HOST_LAYOUT_INVALID", "A instalação do motor local está incompleta.");
            var bundledJava = Path.Combine(installRoot, "runtime", "bin", "java.exe");
            start.FileName = Environment.GetEnvironmentVariable("LAGCHECK_ENGINE_JAVA")
                ?? (File.Exists(bundledJava) ? bundledJava : "java.exe");
            start.ArgumentList.Add("-cp");
            start.ArgumentList.Add(Path.Combine(installRoot, "lib", "*"));
            start.ArgumentList.Add("com.lagcheck.enginehost.MainKt");
        }
        else
        {
            start.FileName = hostPath;
        }
        return start;
    }

    public ValueTask DisposeAsync()
    {
        var process = _process;
        _process = null;
        if (process is not null)
        {
            try { if (!process.HasExited) process.Kill(entireProcessTree: true); }
            catch (InvalidOperationException) { }
            process.Dispose();
        }
        return ValueTask.CompletedTask;
    }
}

/// <summary>
/// Ponte NDJSON local com o motor Kotlin/JVM (`lagcheck-engine-v2`).
/// Não calcula score, veredito nem limiares de rede.
/// </summary>
public sealed class DiagnosticEngineClient : IAsyncDisposable
{
    private enum ActiveSessionKind
    {
        None,
        CheckComplete,
        CheckQuick,
        Diagnostics,
    }

    private readonly IEngineProcessTransport _transport;
    private readonly ISystemEnvironmentMonitor _environmentMonitor;
    private readonly bool _ownsEnvironmentMonitor;
    private readonly SemaphoreSlim _writeLock = new(1, 1);
    private readonly SemaphoreSlim _connectLock = new(1, 1);
    private readonly SemaphoreSlim _libraryScanLock = new(1, 1);
    private readonly object _gate = new();
    private readonly ConcurrentDictionary<string, PendingRequest> _requests = new();
    private readonly ConcurrentDictionary<string, string> _cancelReasons = new();
    private Task? _reader;
    private Task? _stderr;
    private TaskCompletionSource<EngineHello>? _hello;
    private ActiveSessionKind _activeKind;
    private TaskCompletionSource<DiagnosticResult>? _activeResult;
    private TaskCompletionSource<QuickCheckResult>? _activeQuickResult;
    private TaskCompletionSource<DiagnosticsResult>? _activeDiagnosticsResult;
    private string? _activeSessionId;
    private string? _activeGameId;
    private string? _activeGameTitle;
    private bool _cancelDispatched;
    private bool _connected;
    private bool _disposed;

    public DiagnosticEngineClient(string? hostPath = null)
        : this(new ProcessEngineTransport(hostPath ?? ResolveHostPath()), new WindowsSystemEnvironmentMonitor(), ownsEnvironmentMonitor: true)
    {
    }

    public DiagnosticEngineClient(string? hostPath, ISystemEnvironmentMonitor environmentMonitor)
        : this(new ProcessEngineTransport(hostPath ?? ResolveHostPath()), environmentMonitor ?? throw new ArgumentNullException(nameof(environmentMonitor)), ownsEnvironmentMonitor: false)
    {
    }

    internal DiagnosticEngineClient(IEngineProcessTransport transport, ISystemEnvironmentMonitor? environmentMonitor = null)
        : this(transport, environmentMonitor ?? new WindowsSystemEnvironmentMonitor(), ownsEnvironmentMonitor: environmentMonitor is null)
    {
    }

    private DiagnosticEngineClient(
        IEngineProcessTransport transport,
        ISystemEnvironmentMonitor environmentMonitor,
        bool ownsEnvironmentMonitor)
    {
        _transport = transport ?? throw new ArgumentNullException(nameof(transport));
        _environmentMonitor = environmentMonitor ?? throw new ArgumentNullException(nameof(environmentMonitor));
        _ownsEnvironmentMonitor = ownsEnvironmentMonitor;
        _transport.Exited += (_, _) => CompleteForExit();
        _environmentMonitor.NetworkChanged += OnEnvironmentNetworkChanged;
        _environmentMonitor.PowerSuspended += OnEnvironmentPowerSuspended;
    }

    public ISystemEnvironmentMonitor EnvironmentMonitor => _environmentMonitor;

    public event EventHandler<DiagnosticProgress>? ProgressChanged;
    public event EventHandler<DiagnosticEngineException>? EngineFaulted;
    /// <summary>Emite apenas resultados terminais do Teste Completo (incluindo inconclusivo); Teste Rápido nunca entra aqui.</summary>
    public event EventHandler<DiagnosticResult>? ResultReceived;
    public event EventHandler<QuickCheckResult>? QuickResultReceived;
    public event EventHandler<DiagnosticsProgress>? DiagnosticsProgressChanged;
    public event EventHandler<DiagnosticsResult>? DiagnosticsResultReceived;
    public event EventHandler<LibrarySnapshot>? LibrarySnapshotUpdated;
    public event EventHandler<EngineCatalogArtworkItem>? CatalogArtworkReceived;
    public event EventHandler<EngineLibraryArtworkItem>? LibraryArtworkReceived;
    public event EventHandler<EngineSettings>? SettingsUpdated;
    /// <summary>Verdadeiro somente enquanto o motor possui a sessão ativa (Check ou Raio-X).</summary>
    public event EventHandler<bool>? SessionActivityChanged;

    public bool IsSessionActive
    {
        get { lock (_gate) return _activeSessionId is not null; }
    }

    public async Task<EngineHello> ConnectAsync(CancellationToken cancellationToken = default)
    {
        ThrowIfDisposed();
        _environmentMonitor.Start();
        await _connectLock.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            if (_connected && await _transport.IsRunningAsync().ConfigureAwait(false))
            {
                return await (_hello?.Task ?? Task.FromResult(new EngineHello(EngineProtocol.Version, "connected")))
                    .WaitAsync(cancellationToken).ConfigureAwait(false);
            }

            _hello = new(TaskCreationOptions.RunContinuationsAsynchronously);
            await _transport.StartAsync().ConfigureAwait(false);
            _connected = true;

            _reader = ReadOutputAsync();
            _stderr = _transport.DrainErrorAsync();
            await SendAsync(new { type = "hello", requestId = NewId(), clientVersion = EngineProtocol.ClientVersion }, cancellationToken)
                .ConfigureAwait(false);
            var hello = await _hello.Task.WaitAsync(cancellationToken).ConfigureAwait(false);
            if (!string.Equals(hello.Protocol, EngineProtocol.Version, StringComparison.Ordinal))
            {
                await DisposeAsync().ConfigureAwait(false);
                throw new DiagnosticEngineException("PROTOCOL_MISMATCH", "A interface e o motor de diagnóstico não são compatíveis.");
            }
            return hello;
        }
        finally { _connectLock.Release(); }
    }

    public Task<DiagnosticResult> StartAsync(string? gameId, CancellationToken cancellationToken = default, string? gameTitle = null) =>
        StartCompleteAsync(gameId, gameTitle, regionChoice: null, rememberChoice: false, consentGiven: false, environmentOverride: null, cancellationToken);

    public async Task<DiagnosticResult> StartCompleteAsync(
        string? gameId,
        string? gameTitle = null,
        string? regionChoice = null,
        bool rememberChoice = false,
        bool consentGiven = false,
        NetworkEnvironmentSnapshot? environmentOverride = null,
        CancellationToken cancellationToken = default)
    {
        await ConnectAsync(cancellationToken).ConfigureAwait(false);
        var sessionId = NewId();
        var env = environmentOverride ?? _environmentMonitor.Current;
        TaskCompletionSource<DiagnosticResult> completion;
        lock (_gate)
        {
            if (_activeSessionId is not null)
            {
                throw new DiagnosticEngineException("SESSION_ACTIVE", "Já existe uma medição em andamento.");
            }
            _activeSessionId = sessionId;
            _activeKind = ActiveSessionKind.CheckComplete;
            _activeGameId = gameId;
            _activeGameTitle = string.IsNullOrWhiteSpace(gameTitle) ? null : gameTitle;
            _cancelDispatched = false;
            _activeResult = completion = new(TaskCreationOptions.RunContinuationsAsynchronously);
        }
        SessionActivityChanged?.Invoke(this, true);

        var commandSent = false;
        try
        {
            var payload = BuildStartCommand(sessionId, gameId, "complete", regionChoice, rememberChoice, env, consentGiven);
            await SendAsync(payload, cancellationToken).ConfigureAwait(false);
            commandSent = true;
            if (!cancellationToken.CanBeCanceled) return await completion.Task.ConfigureAwait(false);

            var cancelled = Task.Delay(Timeout.InfiniteTimeSpan, cancellationToken);
            if (await Task.WhenAny(completion.Task, cancelled).ConfigureAwait(false) == completion.Task)
                return await completion.Task.ConfigureAwait(false);

            await CancelAsync("user_cancelled", CancellationToken.None).ConfigureAwait(false);
            if (completion.Task.IsCompleted) return await completion.Task.ConfigureAwait(false);
            cancellationToken.ThrowIfCancellationRequested();
            return await completion.Task.ConfigureAwait(false);
        }
        catch
        {
            if (!commandSent) ClearActive(sessionId);
            throw;
        }
    }

    public async Task<QuickCheckResult> StartQuickAsync(
        string? gameId,
        string? gameTitle = null,
        string? regionChoice = null,
        bool rememberChoice = false,
        NetworkEnvironmentSnapshot? environmentOverride = null,
        CancellationToken cancellationToken = default)
    {
        await ConnectAsync(cancellationToken).ConfigureAwait(false);
        var sessionId = NewId();
        var env = environmentOverride ?? _environmentMonitor.Current;
        TaskCompletionSource<QuickCheckResult> completion;
        lock (_gate)
        {
            if (_activeSessionId is not null)
            {
                throw new DiagnosticEngineException("SESSION_ACTIVE", "Já existe uma medição em andamento.");
            }
            _activeSessionId = sessionId;
            _activeKind = ActiveSessionKind.CheckQuick;
            _activeGameId = gameId;
            _activeGameTitle = string.IsNullOrWhiteSpace(gameTitle) ? null : gameTitle;
            _cancelDispatched = false;
            _activeQuickResult = completion = new(TaskCreationOptions.RunContinuationsAsynchronously);
        }
        SessionActivityChanged?.Invoke(this, true);

        var commandSent = false;
        try
        {
            var payload = BuildStartCommand(sessionId, gameId, "quick", regionChoice, rememberChoice, env, consentGiven: false);
            await SendAsync(payload, cancellationToken).ConfigureAwait(false);
            commandSent = true;
            if (!cancellationToken.CanBeCanceled) return await completion.Task.ConfigureAwait(false);

            var cancelled = Task.Delay(Timeout.InfiniteTimeSpan, cancellationToken);
            if (await Task.WhenAny(completion.Task, cancelled).ConfigureAwait(false) == completion.Task)
                return await completion.Task.ConfigureAwait(false);

            await CancelAsync("user_cancelled", CancellationToken.None).ConfigureAwait(false);
            if (completion.Task.IsCompleted) return await completion.Task.ConfigureAwait(false);
            cancellationToken.ThrowIfCancellationRequested();
            return await completion.Task.ConfigureAwait(false);
        }
        catch
        {
            if (!commandSent) ClearActive(sessionId);
            throw;
        }
    }

    public Task CancelAsync(CancellationToken cancellationToken = default) =>
        CancelAsync("user_cancelled", cancellationToken);

    public async Task CancelAsync(string reason, CancellationToken cancellationToken = default)
    {
        string? sessionId;
        ActiveSessionKind kind;
        Task? completionTask;
        bool shouldSend;
        lock (_gate)
        {
            sessionId = _activeSessionId;
            kind = _activeKind;
            completionTask = kind switch
            {
                ActiveSessionKind.CheckComplete => _activeResult?.Task,
                ActiveSessionKind.CheckQuick => _activeQuickResult?.Task,
                ActiveSessionKind.Diagnostics => _activeDiagnosticsResult?.Task,
                _ => null,
            };
            if (sessionId is null || completionTask is null) return;
            shouldSend = !_cancelDispatched;
            if (shouldSend)
            {
                _cancelDispatched = true;
            }
        }

        if (shouldSend)
        {
            _cancelReasons.TryAdd(sessionId, reason);
            var commandType = kind == ActiveSessionKind.Diagnostics ? "diagnostics.cancel" : "cancel";
            await SendAsync(new { type = commandType, requestId = NewId(), sessionId, reason }, cancellationToken).ConfigureAwait(false);
        }
        try
        {
            await completionTask.ConfigureAwait(false);
        }
        catch (DiagnosticEngineException error) when (error.Code == "CANCELLED")
        {
            // O host confirmou o cancelamento terminal e descartou amostras parciais.
        }
    }

    private void OnEnvironmentNetworkChanged(object? sender, NetworkEnvironmentSnapshot snapshot) =>
        _ = CancelActiveSessionFromSensorAsync("network_changed");

    private void OnEnvironmentPowerSuspended(object? sender, EventArgs e) =>
        _ = CancelActiveSessionFromSensorAsync("power_suspended");

    private async Task CancelActiveSessionFromSensorAsync(string reason)
    {
        string? sessionId;
        ActiveSessionKind kind;
        lock (_gate)
        {
            if (_activeSessionId is null || _cancelDispatched || _disposed) return;
            _cancelDispatched = true;
            sessionId = _activeSessionId;
            kind = _activeKind;
        }

        _cancelReasons[sessionId] = reason;
        var commandType = kind == ActiveSessionKind.Diagnostics ? "diagnostics.cancel" : "cancel";
        try
        {
            await SendAsync(new { type = commandType, requestId = NewId(), sessionId, reason }, CancellationToken.None)
                .ConfigureAwait(false);
        }
        catch
        {
            FaultSession(sessionId, new DiagnosticEngineException("CANCELLED", "Medição cancelada.", reason));
        }
    }

    private static Dictionary<string, object?> BuildStartCommand(
        string sessionId,
        string? gameId,
        string mode,
        string? regionChoice,
        bool rememberChoice,
        NetworkEnvironmentSnapshot env,
        bool consentGiven)
    {
        var envObj = new Dictionary<string, object?>
        {
            ["transportType"] = env.TransportType,
            ["isMetered"] = env.IsMetered,
            ["consentGiven"] = consentGiven,
        };
        if (!string.IsNullOrWhiteSpace(env.GatewayAddress) && env.TransportType != "unknown")
            envObj["gatewayAddress"] = env.GatewayAddress;
        if (!string.IsNullOrWhiteSpace(env.LocalIp))
            envObj["localIp"] = env.LocalIp;

        var payload = new Dictionary<string, object?>
        {
            ["type"] = "start",
            ["requestId"] = NewId(),
            ["sessionId"] = sessionId,
            ["mode"] = mode,
            ["environment"] = envObj,
        };
        if (!string.IsNullOrWhiteSpace(gameId)) payload["gameId"] = gameId;
        if (!string.IsNullOrWhiteSpace(regionChoice)) payload["regionChoice"] = regionChoice;
        if (rememberChoice) payload["rememberChoice"] = true;
        return payload;
    }

    // ------------------------------------------------------------------ Raio-X (diagnostics.*)

    public Task<DiagnosticsResult> StartServerDiagnosticsAsync(
        string host,
        int? port = null,
        NetworkEnvironmentSnapshot? environmentOverride = null,
        CancellationToken cancellationToken = default)
    {
        var env = environmentOverride ?? _environmentMonitor.Current;
        var fields = new Dictionary<string, object?>
        {
            ["host"] = host,
            ["environment"] = new Dictionary<string, object?> { ["transportType"] = env.TransportType },
        };
        if (port is { } p) fields["port"] = p;
        return RunDiagnosticsSessionAsync("diagnostics.server.start", fields, cancellationToken);
    }

    public Task<DiagnosticsResult> StartLocalDiagnosticsAsync(
        NetworkEnvironmentSnapshot? environmentOverride = null,
        CancellationToken cancellationToken = default)
    {
        var env = environmentOverride ?? _environmentMonitor.Current;
        var envObj = new Dictionary<string, object?>
        {
            ["transportType"] = env.TransportType,
        };
        if (!string.IsNullOrWhiteSpace(env.GatewayAddress) && env.TransportType != "unknown")
            envObj["gatewayAddress"] = env.GatewayAddress;
        if (!string.IsNullOrWhiteSpace(env.LocalIp))
            envObj["localIp"] = env.LocalIp;

        return RunDiagnosticsSessionAsync("diagnostics.local.start", new Dictionary<string, object?> { ["environment"] = envObj }, cancellationToken);
    }

    public Task<DiagnosticsResult> StartInternetDiagnosticsAsync(
        string regionId = "closest",
        NetworkEnvironmentSnapshot? environmentOverride = null,
        CancellationToken cancellationToken = default)
    {
        var env = environmentOverride ?? _environmentMonitor.Current;
        return RunDiagnosticsSessionAsync("diagnostics.internet.start", new Dictionary<string, object?>
        {
            ["regionId"] = regionId,
            ["environment"] = new Dictionary<string, object?> { ["transportType"] = env.TransportType },
        }, cancellationToken);
    }

    private async Task<DiagnosticsResult> RunDiagnosticsSessionAsync(
        string commandType,
        Dictionary<string, object?> fields,
        CancellationToken cancellationToken)
    {
        await ConnectAsync(cancellationToken).ConfigureAwait(false);
        var sessionId = NewId();
        TaskCompletionSource<DiagnosticsResult> completion;
        lock (_gate)
        {
            if (_activeSessionId is not null)
            {
                throw new DiagnosticEngineException("SESSION_ACTIVE", "Já existe uma medição em andamento.");
            }
            _activeSessionId = sessionId;
            _activeKind = ActiveSessionKind.Diagnostics;
            _activeGameId = null;
            _activeGameTitle = null;
            _cancelDispatched = false;
            _activeDiagnosticsResult = completion = new(TaskCreationOptions.RunContinuationsAsynchronously);
        }
        SessionActivityChanged?.Invoke(this, true);

        var commandSent = false;
        try
        {
            fields["type"] = commandType;
            fields["requestId"] = NewId();
            fields["sessionId"] = sessionId;
            await SendAsync(fields, cancellationToken).ConfigureAwait(false);
            commandSent = true;
            if (!cancellationToken.CanBeCanceled) return await completion.Task.ConfigureAwait(false);

            var cancelled = Task.Delay(Timeout.InfiniteTimeSpan, cancellationToken);
            if (await Task.WhenAny(completion.Task, cancelled).ConfigureAwait(false) == completion.Task)
                return await completion.Task.ConfigureAwait(false);

            await CancelAsync("user_cancelled", CancellationToken.None).ConfigureAwait(false);
            if (completion.Task.IsCompleted) return await completion.Task.ConfigureAwait(false);
            cancellationToken.ThrowIfCancellationRequested();
            return await completion.Task.ConfigureAwait(false);
        }
        catch
        {
            if (!commandSent) ClearActive(sessionId);
            throw;
        }
    }

    public async Task<IReadOnlyList<SavedDiagnosticsTarget>> GetDiagnosticsTargetsAsync(CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("diagnostics.targets.list", null, cancellationToken).ConfigureAwait(false);
        return ReadSavedTargets(response.Targets);
    }

    public async Task<IReadOnlyList<SavedDiagnosticsTarget>> SaveDiagnosticsTargetAsync(string host, int? port = null, string? label = null, CancellationToken cancellationToken = default)
    {
        var fields = new Dictionary<string, object?> { ["host"] = host };
        if (port is { } p) fields["port"] = p;
        if (!string.IsNullOrWhiteSpace(label)) fields["label"] = label;
        var response = await RequestAsync("diagnostics.targets.save", fields, cancellationToken).ConfigureAwait(false);
        return ReadSavedTargets(response.Targets);
    }

    public async Task<IReadOnlyList<SavedDiagnosticsTarget>> RemoveDiagnosticsTargetAsync(string targetKey, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("diagnostics.targets.remove", new Dictionary<string, object?> { ["targetKey"] = targetKey }, cancellationToken).ConfigureAwait(false);
        return ReadSavedTargets(response.Targets);
    }

    public async Task<IReadOnlyList<DiagnosticsHistoryEntry>> GetDiagnosticsHistoryAsync(CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("diagnostics.history.list", null, cancellationToken).ConfigureAwait(false);
        return ReadDiagnosticsHistory(response.Entries);
    }

    public async Task<IReadOnlyList<DiagnosticsHistoryEntry>> ClearDiagnosticsHistoryAsync(CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("diagnostics.history.clear", null, cancellationToken).ConfigureAwait(false);
        return ReadDiagnosticsHistory(response.Entries);
    }

    // ------------------------------------------------------------------ Biblioteca e Acesso Rápido

    public async Task<LibrarySnapshot> GetLibrarySnapshotAsync(CancellationToken cancellationToken = default)
    {
        var snapshot = await GetLibrarySnapshotOnceAsync(cancellationToken).ConfigureAwait(false);
        if (snapshot.HasScanned && !snapshot.IsScanning) return snapshot;
        var rescan = await RescanLibraryAsync(cancellationToken).ConfigureAwait(false);
        return rescan.Snapshot ?? snapshot;
    }

    public async Task<LibraryOperationResult> RescanLibraryAsync(CancellationToken cancellationToken = default)
    {
        await _libraryScanLock.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            await RequestAsync("library.rescan", null, cancellationToken).ConfigureAwait(false);
            var snapshot = await WaitForCompletedLibraryScanAsync(cancellationToken).ConfigureAwait(false);
            return new LibraryOperationResult(true, null, snapshot);
        }
        finally { _libraryScanLock.Release(); }
    }

    private async Task<LibrarySnapshot> GetLibrarySnapshotOnceAsync(CancellationToken cancellationToken) =>
        LibraryWireParser.ParseSnapshot((await RequestAsync("library.snapshot", null, cancellationToken).ConfigureAwait(false)).Snapshot!.Value);

    private async Task<LibrarySnapshot> WaitForCompletedLibraryScanAsync(CancellationToken cancellationToken)
    {
        var until = DateTimeOffset.UtcNow.AddSeconds(30);
        LibrarySnapshot? latest;
        do
        {
            latest = await GetLibrarySnapshotOnceAsync(cancellationToken).ConfigureAwait(false);
            if (latest.HasScanned && !latest.IsScanning) return latest;
            await Task.Delay(TimeSpan.FromMilliseconds(200), cancellationToken).ConfigureAwait(false);
        }
        while (DateTimeOffset.UtcNow < until);
        throw new DiagnosticEngineException("LIBRARY_SCAN_TIMEOUT", "A procura pelos jogos demorou mais que o esperado.");
    }

    public async Task<LibraryOperationResult> SetLibraryFavoriteAsync(string gameId, bool favorite, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("library.favorite", new Dictionary<string, object?> { ["id"] = gameId, ["favorite"] = favorite }, cancellationToken).ConfigureAwait(false);
        return new LibraryOperationResult(true, null, LibraryWireParser.ParseSnapshot(response.Snapshot!.Value));
    }

    public async Task<LibraryOperationResult> SelectLibraryGameAsync(string gameId, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("library.select", new Dictionary<string, object?> { ["id"] = gameId }, cancellationToken).ConfigureAwait(false);
        return new LibraryOperationResult(true, null, LibraryWireParser.ParseSnapshot(response.Snapshot!.Value));
    }

    public async Task<LibraryOperationResult> LaunchLibraryGameAsync(string gameId, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("library.launch", new Dictionary<string, object?> { ["id"] = gameId }, cancellationToken).ConfigureAwait(false);
        return new LibraryOperationResult(response.Started == true, response.Message, LibraryWireParser.ParseSnapshot(response.Snapshot!.Value));
    }

    public async Task<LibraryOperationResult> RefreshLibraryArtworkAsync(string gameId, CancellationToken cancellationToken = default)
    {
        await RequestAsync("library.artwork.refresh", new Dictionary<string, object?> { ["id"] = gameId }, cancellationToken, "library.artwork").ConfigureAwait(false);
        return new LibraryOperationResult(true, "Imagem atualizada neste PC.", await GetLibrarySnapshotAsync(cancellationToken).ConfigureAwait(false));
    }

    /// <summary>Resolve apenas capas visíveis: o motor rejeita lotes fora de 1–8 IDs.</summary>
    public async Task<LibraryOperationResult> ResolveLibraryArtworkAsync(IReadOnlyList<string> gameIds, CancellationToken cancellationToken = default)
    {
        var ids = gameIds.Where(id => !string.IsNullOrWhiteSpace(id)).Distinct(StringComparer.Ordinal).ToArray();
        if (ids.Length is < 1 or > LibraryArtworkMerger.MaxArtworkBatchSize)
            throw new DiagnosticEngineException("INVALID_ARTWORK_REQUEST", "Selecione entre 1 e 8 jogos visíveis para atualizar as imagens.");

        await RequestAsync("library.artwork.resolve", new Dictionary<string, object?> { ["ids"] = ids }, cancellationToken, "library.artwork.resolved").ConfigureAwait(false);
        return new LibraryOperationResult(true, null, await GetLibrarySnapshotOnceAsync(cancellationToken).ConfigureAwait(false));
    }

    public async Task<QuickAccessList> GetQuickAccessAsync(CancellationToken cancellationToken = default) =>
        ReadQuickAccess(await RequestAsync("quick_access.list", null, cancellationToken).ConfigureAwait(false));

    public async Task<QuickAccessList> AddQuickAccessAsync(string gameId, CancellationToken cancellationToken = default) =>
        ReadQuickAccess(await RequestAsync("quick_access.add", new Dictionary<string, object?> { ["gameId"] = gameId }, cancellationToken).ConfigureAwait(false));

    public async Task<QuickAccessList> RemoveQuickAccessAsync(string gameId, CancellationToken cancellationToken = default) =>
        ReadQuickAccess(await RequestAsync("quick_access.remove", new Dictionary<string, object?> { ["gameId"] = gameId }, cancellationToken).ConfigureAwait(false));

    public async Task<QuickAccessList> ReplaceQuickAccessAsync(string removeGameId, string addGameId, CancellationToken cancellationToken = default) =>
        ReadQuickAccess(await RequestAsync("quick_access.replace", new Dictionary<string, object?> { ["removeGameId"] = removeGameId, ["addGameId"] = addGameId }, cancellationToken).ConfigureAwait(false));

    // ------------------------------------------------------------------ Catálogo e Região

    public async Task<EngineCatalogSnapshot> GetCatalogSnapshotV2Async(int offset = 0, int limit = 600, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("catalog.snapshot", new Dictionary<string, object?> { ["offset"] = offset, ["limit"] = limit }, cancellationToken).ConfigureAwait(false);
        return ReadCatalogSnapshot(response);
    }

    public async Task<IReadOnlyList<EngineCatalogGame>> GetCatalogSnapshotAsync(CancellationToken cancellationToken = default)
    {
        var first = await GetCatalogSnapshotV2Async(0, 600, cancellationToken).ConfigureAwait(false);
        if (first.Games.Count >= first.TotalGames || first.Games.Count == 0) return first.Games;

        var all = new List<EngineCatalogGame>(first.TotalGames);
        all.AddRange(first.Games);
        while (all.Count < first.TotalGames)
        {
            var page = await GetCatalogSnapshotV2Async(all.Count, 600, cancellationToken).ConfigureAwait(false);
            if (page.Games.Count == 0) break;
            all.AddRange(page.Games);
        }
        return all;
    }

    public Task<IReadOnlyList<EngineCatalogGame>> GetCatalogAsync(CancellationToken cancellationToken = default) => GetCatalogSnapshotAsync(cancellationToken);

    public async Task<EngineCatalogSnapshot> RefreshCatalogAsync(bool force = false, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("catalog.refresh", new Dictionary<string, object?> { ["force"] = force }, cancellationToken).ConfigureAwait(false);
        return ReadCatalogSnapshot(response);
    }

    public async Task<EngineCatalogSearchResult> SearchCatalogAsync(
        string query,
        string? platformKey = null,
        bool onlyInstalled = false,
        string sort = "az",
        int offset = 0,
        int limit = 100,
        CancellationToken cancellationToken = default)
    {
        var fields = new Dictionary<string, object?>
        {
            ["query"] = query,
            ["onlyInstalled"] = onlyInstalled,
            ["sort"] = sort,
            ["offset"] = offset,
            ["limit"] = limit,
        };
        if (!string.IsNullOrWhiteSpace(platformKey)) fields["platformKey"] = platformKey;
        var response = await RequestAsync("catalog.search", fields, cancellationToken).ConfigureAwait(false);
        var games = Array(response.Games).Select(g => ReadCatalogGame(g, regionLabelsById: null)).ToArray();
        return new EngineCatalogSearchResult(response.Total ?? games.Length, response.FromServer ?? false, games);
    }

    public async Task<EngineArtworkResolutionResult> ResolveCatalogArtworkAsync(IReadOnlyList<string> gameIds, CancellationToken cancellationToken = default)
    {
        var ids = gameIds.Where(id => !string.IsNullOrWhiteSpace(id)).Distinct(StringComparer.Ordinal).ToArray();
        if (ids.Length is < 1 or > CatalogLogic.MaxArtworkBatchSize)
            throw new DiagnosticEngineException("INVALID_ARTWORK_REQUEST", "Selecione entre 1 e 12 jogos do catálogo para atualizar as capas.");

        var response = await RequestAsync("catalog.artwork.resolve", new Dictionary<string, object?> { ["ids"] = ids }, cancellationToken, "catalog.artwork.resolved").ConfigureAwait(false);
        return new EngineArtworkResolutionResult(response.Count ?? 0, response.Available ?? 0);
    }

    public async Task<RegionDecision> DecideRegionAsync(string? gameId = null, CancellationToken cancellationToken = default)
    {
        var fields = new Dictionary<string, object?>();
        if (!string.IsNullOrWhiteSpace(gameId)) fields["gameId"] = gameId;
        var response = await RequestAsync("region.decide", fields, cancellationToken).ConfigureAwait(false);
        var groups = Array(response.Groups).Select(group => new RegionGroup(
            Required(group, "area"),
            Required(group, "name"),
            Array(GetProp(group, "regions")).Select(region => new RegionOption(
                Required(region, "id"),
                Required(region, "label"),
                Number(region, "lat"),
                Number(region, "lon"))).ToArray())).ToArray();

        return new RegionDecision(
            response.GameId ?? "generic-gaming",
            response.Ask ?? false,
            response.Source ?? "ask",
            response.RegionIds ?? System.Array.Empty<string>(),
            response.ManualRegion ?? false,
            response.SuggestedOption ?? false,
            groups);
    }

    public async Task<RegionRememberResult> RememberRegionAsync(string gameId, string choiceId, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("region.remember", new Dictionary<string, object?>
        {
            ["gameId"] = gameId,
            ["choiceId"] = choiceId,
        }, cancellationToken).ConfigureAwait(false);
        return new RegionRememberResult(response.GameId ?? gameId, response.ChoiceId ?? choiceId);
    }

    // ------------------------------------------------------------------ Histórico e Duelo

    public async Task<IReadOnlyList<EngineHistoryEntry>> GetHistorySnapshotAsync(CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("history.snapshot", null, cancellationToken).ConfigureAwait(false);
        return Array(response.Entries).Select(ReadHistoryEntry).ToArray();
    }

    public Task<IReadOnlyList<EngineHistoryEntry>> GetSessionHistoryAsync(CancellationToken cancellationToken = default) => GetHistorySnapshotAsync(cancellationToken);

    public async Task<IReadOnlyList<EngineHistoryEntry>> ClearHistoryAsync(CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("history.clear", null, cancellationToken).ConfigureAwait(false);
        return Array(response.Entries).Select(ReadHistoryEntry).ToArray();
    }

    public async Task<JsonElement?> GetStabilitySummaryAsync(object requestPayload, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("history.stability", new Dictionary<string, object?> { ["request"] = requestPayload }, cancellationToken).ConfigureAwait(false);
        return response.Summary;
    }

    public async Task<JsonElement?> GetStabilitySummaryAsync(
        int windowDays = 14,
        string? gameIdFilter = null,
        string? networkFilter = null,
        int maxPoints = 30,
        CancellationToken cancellationToken = default)
    {
        var fields = new Dictionary<string, object?>
        {
            ["windowDays"] = windowDays,
            ["maxPoints"] = maxPoints,
        };
        if (!string.IsNullOrWhiteSpace(gameIdFilter)) fields["gameIdFilter"] = gameIdFilter;
        if (!string.IsNullOrWhiteSpace(networkFilter)) fields["networkFilter"] = networkFilter;
        var response = await RequestAsync("history.stability", fields, cancellationToken).ConfigureAwait(false);
        return response.Summary;
    }

    public async Task<HistoryComparisonResult> CompareHistoryAsync(string sessionIdA, string sessionIdB, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("history.compare", new Dictionary<string, object?>
        {
            ["sessionIdA"] = sessionIdA,
            ["sessionIdB"] = sessionIdB,
        }, cancellationToken).ConfigureAwait(false);
        var deltas = response.Deltas is { ValueKind: JsonValueKind.Object } d
            ? new HistoryComparisonDeltas(Number(d, "pingMs"), Number(d, "jitterMs"), Number(d, "packetLossPercentage"), Number(d, "loadDeltaMs"))
            : new HistoryComparisonDeltas(null, null, null, null);
        return new HistoryComparisonResult(
            response.Comparable ?? false,
            response.IncompatibilityReason,
            ReadHistoryEntry(response.EntryA!.Value),
            ReadHistoryEntry(response.EntryB!.Value),
            deltas,
            response.SummaryText ?? string.Empty);
    }

    public async Task<DuelCreateResult> CreateDuelAsync(string sessionId, string? challengerNick = null, CancellationToken cancellationToken = default)
    {
        var fields = new Dictionary<string, object?> { ["sessionId"] = sessionId };
        if (challengerNick is not null) fields["challengerNick"] = challengerNick;
        var response = await RequestAsync("duel.create", fields, cancellationToken).ConfigureAwait(false);
        return new DuelCreateResult(
            response.WebUrl ?? string.Empty,
            response.CustomSchemeUrl ?? string.Empty,
            response.DiscordText ?? string.Empty,
            response.ExpiresAtEpochMs ?? 0,
            ReadQrMatrix(response.Qr));
    }

    public async Task<QrEncodeResult> EncodeQrAsync(string content, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("qr.encode", new Dictionary<string, object?> { ["content"] = content }, cancellationToken).ConfigureAwait(false);
        var qr = ReadQrMatrix(response.Qr)
            ?? throw new DiagnosticEngineException("INVALID_HOST_RESPONSE", "O motor local não devolveu uma matriz de QR válida.");
        return new QrEncodeResult(response.Content ?? content, qr);
    }

    public async Task<DuelParseResult> ParseDuelAsync(string uri, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("duel.parse", new Dictionary<string, object?> { ["uri"] = uri }, cancellationToken).ConfigureAwait(false);
        return new DuelParseResult(
            ReadDuelParticipant(response.Challenger!.Value),
            response.Expired ?? false,
            response.RemainingSeconds ?? 0);
    }

    public async Task<DuelResolveResult> ResolveDuelAsync(string challengerUri, string opponentSessionId, CancellationToken cancellationToken = default)
    {
        var response = await RequestAsync("duel.resolve", new Dictionary<string, object?>
        {
            ["challengerUri"] = challengerUri,
            ["opponentSessionId"] = opponentSessionId,
        }, cancellationToken).ConfigureAwait(false);
        return new DuelResolveResult(
            response.Winner ?? "TIE",
            response.DeltaMs ?? 0,
            response.Headline ?? string.Empty,
            response.Subheadline ?? string.Empty,
            response.ChallengerLead ?? false,
            ReadDuelParticipant(response.Challenger!.Value),
            ReadDuelParticipant(response.Opponent!.Value));
    }

    // ------------------------------------------------------------------ Ajustes, Localização, Atualização e Telemetria

    public async Task<EngineSettings> GetSettingsAsync(CancellationToken cancellationToken = default) =>
        ReadSettings(await RequestAsync("settings.get", null, cancellationToken).ConfigureAwait(false));

    public async Task<EngineSettings> SetSettingsAsync(EngineSettings settings, CancellationToken cancellationToken = default)
    {
        var values = new Dictionary<string, object?>
        {
            ["reduceMotion"] = settings.ReduceMotion,
            ["artworkDownloadEnabled"] = settings.ArtworkDownloadEnabled,
            ["approximateLocationEnabled"] = settings.ApproximateLocationEnabled,
            ["analyticsEnabled"] = settings.AnalyticsEnabled,
            ["automaticUpdates"] = settings.AutomaticUpdates,
            ["language"] = settings.Language,
            ["defaultCheckMode"] = settings.DefaultCheckMode,
            ["manualRegionId"] = settings.ManualRegionId,
            ["onboardingCompleted"] = settings.OnboardingCompleted,
            ["gamerNick"] = settings.GamerNick,
            ["reminderEnabled"] = settings.ReminderEnabled,
            ["reminderHour"] = settings.ReminderHour,
            ["reminderMinute"] = settings.ReminderMinute,
            ["reminderGameId"] = settings.ReminderGameId,
        };
        var response = await RequestAsync("settings.set", new Dictionary<string, object?> { ["settings"] = values }, cancellationToken).ConfigureAwait(false);
        var updated = ReadSettings(response);
        SettingsUpdated?.Invoke(this, updated);
        return updated;
    }

    public async Task<EngineSettings> PatchSettingsAsync(EngineSettingsPatch patch, CancellationToken cancellationToken = default)
    {
        var values = new Dictionary<string, object?>();
        if (patch.ReduceMotion is { } rm) values["reduceMotion"] = rm;
        if (patch.ArtworkDownloadEnabled is { } ad) values["artworkDownloadEnabled"] = ad;
        if (patch.ApproximateLocationEnabled is { } al) values["approximateLocationEnabled"] = al;
        if (patch.AnalyticsEnabled is { } an) values["analyticsEnabled"] = an;
        if (patch.AutomaticUpdates is { } au) values["automaticUpdates"] = au;
        if (patch.Language is not null) values["language"] = patch.Language;
        if (patch.DefaultCheckMode is not null) values["defaultCheckMode"] = patch.DefaultCheckMode;
        if (patch.ClearManualRegionId) values["manualRegionId"] = null;
        else if (patch.ManualRegionId is not null) values["manualRegionId"] = patch.ManualRegionId;
        if (patch.OnboardingCompleted is { } oc) values["onboardingCompleted"] = oc;
        if (patch.GamerNick is not null) values["gamerNick"] = patch.GamerNick;
        if (patch.ReminderEnabled is { } re) values["reminderEnabled"] = re;
        if (patch.ReminderHour is { } rh) values["reminderHour"] = rh;
        if (patch.ReminderMinute is { } rmin) values["reminderMinute"] = rmin;
        if (patch.ClearReminderGameId) values["reminderGameId"] = null;
        else if (patch.ReminderGameId is not null) values["reminderGameId"] = patch.ReminderGameId;

        var response = await RequestAsync("settings.set", new Dictionary<string, object?> { ["settings"] = values }, cancellationToken).ConfigureAwait(false);
        var updated = ReadSettings(response);
        SettingsUpdated?.Invoke(this, updated);
        return updated;
    }

    public async Task<EngineUpdateStatus> GetUpdateStatusAsync(CancellationToken cancellationToken = default) =>
        ReadUpdate(await RequestAsync("update.status", null, cancellationToken).ConfigureAwait(false));

    /// <summary>Consulta apenas a fonte configurada. Nunca baixa nem instala sozinho.</summary>
    public async Task<EngineUpdateStatus> CheckForUpdatesAsync(CancellationToken cancellationToken = default) =>
        ReadUpdate(await RequestAsync("update.check", null, cancellationToken, "update.status").ConfigureAwait(false));

    public async Task<ApproximateLocation> GetApproximateLocationAsync(CancellationToken cancellationToken = default) =>
        ReadLocation(await RequestAsync("location.get", null, cancellationToken, "location").ConfigureAwait(false));

    public async Task<ApproximateLocation> RefreshApproximateLocationAsync(CancellationToken cancellationToken = default) =>
        ReadLocation(await RequestAsync("location.refresh", null, cancellationToken, "location").ConfigureAwait(false));

    public async Task RenewAnalyticsIdAsync(CancellationToken cancellationToken = default)
    {
        await RequestAsync("analytics.renew_id", null, cancellationToken, "analytics.id_renewed").ConfigureAwait(false);
    }

    public async Task TrackAnalyticsAsync(
        string eventName,
        string? gameId = null,
        string? resultClass = null,
        string? channel = null,
        CancellationToken cancellationToken = default)
    {
        var fields = new Dictionary<string, object?> { ["event"] = eventName };
        if (!string.IsNullOrWhiteSpace(gameId)) fields["gameId"] = gameId;
        if (!string.IsNullOrWhiteSpace(resultClass)) fields["resultClass"] = resultClass;
        if (!string.IsNullOrWhiteSpace(channel)) fields["channel"] = channel;
        await RequestAsync("analytics.track", fields, cancellationToken, "analytics.tracked").ConfigureAwait(false);
    }

    // ------------------------------------------------------------------ Parsers de resposta

    private static EngineCatalogSnapshot ReadCatalogSnapshot(EngineWireMessage message)
    {
        var regions = Array(message.Regions).Select(r => new EngineCatalogRegion(
            Required(r, "id"),
            String(r, "area") ?? string.Empty,
            Required(r, "label"),
            Number(r, "lat"),
            Number(r, "lon"))).ToArray();
        var regionLabelsById = regions.ToDictionary(r => r.Id, r => r.Label, StringComparer.OrdinalIgnoreCase);
        var games = Array(message.Games).Select(g => ReadCatalogGame(g, regionLabelsById)).ToArray();

        return new EngineCatalogSnapshot(
            message.Status ?? "missing",
            message.Revision,
            message.FetchedAtEpochMs,
            message.AgeSeconds,
            message.TotalGames ?? games.Length,
            message.Offset ?? 0,
            games,
            regions,
            message.ErrorMessage);
    }

    private static EngineCatalogGame ReadCatalogGame(JsonElement game, IReadOnlyDictionary<string, string>? regionLabelsById)
    {
        var confirmed = StringArray(game, "confirmedRegions");
        var suggested = StringArray(game, "suggestedRegions");
        var primaryRegionId = confirmed.FirstOrDefault() ?? String(game, "regionId");
        string? primaryRegionLabel = null;
        if (primaryRegionId is not null && regionLabelsById is not null)
        {
            regionLabelsById.TryGetValue(primaryRegionId, out primaryRegionLabel);
        }
        primaryRegionLabel ??= String(game, "regionLabel");

        return new EngineCatalogGame(
            Id: Required(game, "id"),
            Name: Required(game, "name"),
            ArtworkResource: String(game, "coverPath") ?? String(game, "artworkResource"),
            RegionId: primaryRegionId,
            RegionLabel: primaryRegionLabel,
            IgdbId: Long(game, "igdbId") ?? 0,
            Category: String(game, "category") ?? string.Empty,
            PlatformKeys: StringArray(game, "platformKeys"),
            WidePath: String(game, "widePath"),
            CoverCredit: String(game, "coverCredit") ?? "IGDB",
            ConfirmedRegions: confirmed,
            SuggestedRegions: suggested,
            ManualRegion: Bool(game, "manualRegion"),
            IsPcNative: game.TryGetProperty("isPcNative", out var pcEl) && pcEl.ValueKind is JsonValueKind.True or JsonValueKind.False
                ? pcEl.GetBoolean()
                : true);
    }

    private static QuickAccessList ReadQuickAccess(EngineWireMessage message) => new(
        message.MaxSlots ?? 3,
        ReadQuickAccessItems(message.Items));

    private static IReadOnlyList<QuickAccessItem> ReadQuickAccessItems(JsonElement? items) =>
        Array(items).Select(item => new QuickAccessItem(
            Required(item, "gameId"),
            String(item, "name") ?? Required(item, "gameId"),
            String(item, "coverPath"),
            String(item, "lastVerdict"),
            Number(item, "lastPingMs"),
            Long(item, "lastTestedEpochMs"))).ToArray();

    private static EngineHistoryEntry ReadHistoryEntry(JsonElement entry) => new(
        SessionId: String(entry, "sessionId") ?? string.Empty,
        Verdict: String(entry, "verdict"),
        PingMs: Number(entry, "pingMs"),
        JitterMs: Number(entry, "jitterMs"),
        PacketLossPercentage: Number(entry, "packetLossPercentage"),
        RegionId: String(entry, "regionId"),
        ProfileId: String(entry, "profileId"),
        GameId: String(entry, "gameId"),
        CapturedAtEpochMs: Long(entry, "capturedAtEpochMs"),
        GameTitle: String(entry, "gameTitle"),
        EffectivePlatform: String(entry, "effectivePlatform"),
        IsEstimate: Bool(entry, "isEstimate"),
        ObservedTransport: String(entry, "observedTransport"),
        Headline: String(entry, "headline"),
        Subtitle: String(entry, "subtitle"),
        PrimaryWeight: String(entry, "primaryWeight"),
        Score: Int(entry, "score"),
        WorstSpikeMs: Number(entry, "worstSpikeMs"),
        P95Ms: Number(entry, "p95Ms"),
        P99Ms: Number(entry, "p99Ms"),
        ValidResponseCount: Int(entry, "validResponseCount"),
        PlannedCount: Int(entry, "plannedCount"),
        RegionLabel: String(entry, "regionLabel"),
        RegionSource: String(entry, "regionSource"),
        LoadMeasured: Bool(entry, "loadMeasured"),
        LoadTransfer: String(entry, "loadTransfer"),
        LoadDeltaMs: Number(entry, "loadDeltaMs"),
        BufferbloatGrade: String(entry, "bufferbloatGrade"),
        Findings: ReadFindings(GetProp(entry, "findings")),
        Recommendations: StringArray(entry, "recommendations"),
        RuleVersions: ReadStringDictionary(GetProp(entry, "ruleVersions")));

    private static DuelParticipant ReadDuelParticipant(JsonElement obj) => new(
        Required(obj, "gameId"),
        Required(obj, "gameName"),
        Required(obj, "regionId"),
        Required(obj, "regionLabel"),
        Number(obj, "p50Ms") ?? 0,
        Number(obj, "packetLossPercent") ?? 0,
        Number(obj, "jitterMs") ?? 0,
        String(obj, "verdict") ?? "inconclusive",
        Long(obj, "timestamp") ?? 0,
        String(obj, "challengerNick") ?? string.Empty);

    private static IReadOnlyList<SavedDiagnosticsTarget> ReadSavedTargets(JsonElement? element) =>
        Array(element).Select(t => new SavedDiagnosticsTarget(
            Required(t, "targetKey"),
            Required(t, "host"),
            Int(t, "port") ?? 0,
            String(t, "kind") ?? string.Empty,
            String(t, "label"),
            Long(t, "savedAtEpochMs") ?? 0)).ToArray();

    private static IReadOnlyList<DiagnosticsHistoryEntry> ReadDiagnosticsHistory(JsonElement? element) =>
        Array(element).Select(e => new DiagnosticsHistoryEntry(
            Required(e, "id"),
            Required(e, "targetKey"),
            Required(e, "host"),
            Int(e, "port") ?? 0,
            String(e, "kind") ?? string.Empty,
            Long(e, "capturedAtEpochMs") ?? 0,
            String(e, "protocol") ?? string.Empty,
            String(e, "status") ?? string.Empty,
            Int(e, "plannedCount") ?? 0,
            Int(e, "validCount") ?? 0,
            Int(e, "failureCount") ?? 0,
            Int(e, "timeoutCount") ?? 0,
            Int(e, "transportErrorCount") ?? 0,
            Int(e, "invalidResponseCount") ?? 0,
            Number(e, "p50Ms"),
            Number(e, "p95Ms"),
            Number(e, "minMs"),
            Number(e, "maxMs"),
            Number(e, "jitterMs"),
            Number(e, "packetLossPercentage"),
            String(e, "usedIp"),
            StringArray(e, "resolvedIps"),
            String(e, "observedTransport") ?? "unknown",
            Bool(e, "tcpAbortedAfter5Failures"))).ToArray();

    private static EngineSettings ReadSettings(EngineWireMessage message)
    {
        if (message.Settings is not { ValueKind: JsonValueKind.Object } settings)
            throw new DiagnosticEngineException("INVALID_SETTINGS_RESPONSE", "O motor local retornou ajustes inválidos.");
        return new EngineSettings(
            ReduceMotion: Bool(settings, "reduceMotion"),
            ArtworkDownloadEnabled: Bool(settings, "artworkDownloadEnabled"),
            ApproximateLocationEnabled: Bool(settings, "approximateLocationEnabled"),
            AnalyticsEnabled: Bool(settings, "analyticsEnabled"),
            AutomaticUpdates: Bool(settings, "automaticUpdates"),
            Language: String(settings, "language") ?? "pt-BR",
            DefaultCheckMode: String(settings, "defaultCheckMode") ?? "complete",
            ManualRegionId: String(settings, "manualRegionId"),
            OnboardingCompleted: Bool(settings, "onboardingCompleted"),
            GamerNick: String(settings, "gamerNick") ?? string.Empty,
            ReminderEnabled: Bool(settings, "reminderEnabled"),
            ReminderHour: Int(settings, "reminderHour") ?? 20,
            ReminderMinute: Int(settings, "reminderMinute") ?? 0,
            ReminderGameId: String(settings, "reminderGameId"));
    }

    private static EngineUpdateStatus ReadUpdate(EngineWireMessage message)
    {
        if (message.Update is not { ValueKind: JsonValueKind.Object } update)
            throw new DiagnosticEngineException("INVALID_UPDATE_RESPONSE", "O motor local retornou um status de atualização inválido.");
        return new EngineUpdateStatus(Bool(update, "configured"), Long(update, "lastCheckedEpochMs"), String(update, "state") ?? "none", String(update, "version"));
    }

    private static ApproximateLocation ReadLocation(EngineWireMessage message) => new(
        message.Enabled == true,
        NullIfWhiteSpace(message.City),
        NullIfWhiteSpace(message.Country),
        message.Latitude,
        message.Longitude);

    private static CheckReadingResult? ReadCheckReading(JsonElement? element) =>
        element is { ValueKind: JsonValueKind.Object } obj
            ? new CheckReadingResult(Number(obj, "typical") ?? 0, Number(obj, "minimum") ?? 0, Number(obj, "peak") ?? 0, Int(obj, "count") ?? 0)
            : null;

    private static RestBaselineSnapshot? ReadRestBaseline(JsonElement? element) =>
        element is { ValueKind: JsonValueKind.Object } obj
            ? new RestBaselineSnapshot(Number(obj, "p50Ms") ?? 0, Number(obj, "jitterMs") ?? 0)
            : null;

    private static QuickReadingSummary? ReadQuickReading(JsonElement? element) =>
        element is { ValueKind: JsonValueKind.Object } obj
            ? new QuickReadingSummary(Number(obj, "p50Ms"), Number(obj, "maxMs"), Number(obj, "jitterMs"), Int(obj, "validCount") ?? 0, Int(obj, "plannedCount") ?? 0, Bool(obj, "sufficient"))
            : null;

    private static IReadOnlyList<DiagnosticFinding> ReadFindings(JsonElement? element) =>
        Array(element).Select(f => new DiagnosticFinding(
            String(f, "kind") ?? string.Empty,
            String(f, "severity") ?? string.Empty,
            String(f, "label") ?? string.Empty,
            String(f, "detail"))).ToArray();

    private static IReadOnlyDictionary<string, string> ReadStringDictionary(JsonElement? element)
    {
        if (element is not { ValueKind: JsonValueKind.Object } obj) return new Dictionary<string, string>();
        var dict = new Dictionary<string, string>(StringComparer.Ordinal);
        foreach (var prop in obj.EnumerateObject())
        {
            if (prop.Value.ValueKind == JsonValueKind.String && prop.Value.GetString() is { } val)
                dict[prop.Name] = val;
        }
        return dict;
    }

    private static ResolvedIpAddress? ReadResolvedIp(JsonElement? element) =>
        element is { ValueKind: JsonValueKind.Object } obj && String(obj, "address") is { } addr
            ? new ResolvedIpAddress(addr, String(obj, "kind") ?? string.Empty)
            : null;

    internal static QrMatrix? ReadQrMatrix(JsonElement? element)
    {
        if (element is not { ValueKind: JsonValueKind.Object } obj) return null;
        var size = Int(obj, "size") ?? 0;
        var rows = StringArray(obj, "rows");
        var matrix = new QrMatrix(size, rows);
        return matrix.IsValid ? matrix : null;
    }

    private static IReadOnlyList<ResolvedIpAddress> ReadResolvedIps(JsonElement? element) =>
        Array(element).Select(ip => new ResolvedIpAddress(String(ip, "address") ?? string.Empty, String(ip, "kind") ?? string.Empty))
            .Where(ip => ip.Address.Length > 0)
            .ToArray();

    private static DiagnosticsReadingResult ReadDiagnosticsReading(JsonElement? element)
    {
        if (element is not { ValueKind: JsonValueKind.Object } obj)
            return new DiagnosticsReadingResult(string.Empty, string.Empty, "UNOBSERVABLE", 0, 0, 0, 0, 0, 0, null, null, null, null, null, null);
        return new DiagnosticsReadingResult(
            String(obj, "ruleVersion") ?? string.Empty,
            String(obj, "protocol") ?? string.Empty,
            String(obj, "status") ?? "UNOBSERVABLE",
            Int(obj, "plannedCount") ?? 0,
            Int(obj, "validCount") ?? 0,
            Int(obj, "failureCount") ?? 0,
            Int(obj, "timeoutCount") ?? 0,
            Int(obj, "transportErrorCount") ?? 0,
            Int(obj, "invalidResponseCount") ?? 0,
            Number(obj, "p50Ms"),
            Number(obj, "p95Ms"),
            Number(obj, "minMs"),
            Number(obj, "maxMs"),
            Number(obj, "jitterMs"),
            Number(obj, "packetLossPercentage"));
    }

    private static JsonElement? GetProp(JsonElement value, string name) =>
        value.TryGetProperty(name, out var prop) ? prop : null;

    private static IEnumerable<JsonElement> Array(JsonElement? value) =>
        value is { ValueKind: JsonValueKind.Array } array ? array.EnumerateArray() : System.Array.Empty<JsonElement>();

    private static string[] StringArray(JsonElement value, string name) =>
        value.TryGetProperty(name, out var arr) && arr.ValueKind == JsonValueKind.Array
            ? arr.EnumerateArray().Where(e => e.ValueKind == JsonValueKind.String).Select(e => e.GetString()!).ToArray()
            : System.Array.Empty<string>();

    private static string Required(JsonElement value, string name) =>
        String(value, name) ?? throw new DiagnosticEngineException("INVALID_HOST_RESPONSE", "O motor local retornou um item incompleto.");

    private static string? String(JsonElement value, string name) =>
        value.TryGetProperty(name, out var item) && item.ValueKind == JsonValueKind.String ? item.GetString() : null;

    private static string? NullIfWhiteSpace(string? value) => string.IsNullOrWhiteSpace(value) ? null : value;

    private static string? LocalArtworkPath(string? value)
    {
        if (string.IsNullOrWhiteSpace(value)) return null;
        return Uri.TryCreate(value, UriKind.Absolute, out var uri) && !uri.IsFile ? null : value;
    }

    private static double? Number(JsonElement value, string name) =>
        value.TryGetProperty(name, out var item) && item.TryGetDouble(out var number) ? number : null;

    private static int? Int(JsonElement value, string name) =>
        value.TryGetProperty(name, out var item) && item.TryGetInt32(out var number) ? number : null;

    private static long? Long(JsonElement value, string name) =>
        value.TryGetProperty(name, out var item) && item.TryGetInt64(out var number) ? number : null;

    private static bool Bool(JsonElement value, string name) =>
        value.TryGetProperty(name, out var item) && (item.ValueKind is JsonValueKind.True or JsonValueKind.False) && item.GetBoolean();

    // ------------------------------------------------------------------ Transporte NDJSON

    private async Task<EngineWireMessage> RequestAsync(string type, Dictionary<string, object?>? fields, CancellationToken cancellationToken, string? terminalType = null)
    {
        await ConnectAsync(cancellationToken).ConfigureAwait(false);
        var requestId = NewId();
        var request = new PendingRequest(terminalType);
        if (!_requests.TryAdd(requestId, request)) throw new InvalidOperationException("Não foi possível criar a requisição local.");
        var command = fields ?? new Dictionary<string, object?>();
        command["type"] = type;
        command["requestId"] = requestId;
        try
        {
            await SendAsync(command, cancellationToken).ConfigureAwait(false);
            return await request.Completion.Task.WaitAsync(cancellationToken).ConfigureAwait(false);
        }
        finally { _requests.TryRemove(requestId, out _); }
    }

    private async Task SendAsync(object command, CancellationToken cancellationToken)
    {
        await _writeLock.WaitAsync(cancellationToken).ConfigureAwait(false);
        try
        {
            var line = JsonSerializer.Serialize(command, EngineProtocol.Json);
            await _transport.WriteLineAsync(line, cancellationToken).ConfigureAwait(false);
        }
        finally { _writeLock.Release(); }
    }

    private async Task ReadOutputAsync()
    {
        try
        {
            while (await _transport.ReadLineAsync(CancellationToken.None).ConfigureAwait(false) is { } line)
            {
                if (string.IsNullOrWhiteSpace(line)) continue;
                var message = JsonSerializer.Deserialize<EngineWireMessage>(line, EngineProtocol.Json);
                if (message?.Type is not null) Handle(message);
            }
        }
        catch (Exception exception) when (exception is not ObjectDisposedException)
        {
            Fault(new DiagnosticEngineException("PROTOCOL_READ_FAILED", "A resposta do motor de diagnóstico não pôde ser lida."));
        }
    }

    private void Handle(EngineWireMessage message)
    {
        if (message.RequestId is { } requestId && _requests.TryGetValue(requestId, out var request))
        {
            if (message.Type == "error")
            {
                var items = string.Equals(message.Code, "QUICK_ACCESS_FULL", StringComparison.Ordinal)
                    ? ReadQuickAccessItems(message.Items)
                    : null;
                request.Completion.TrySetException(new DiagnosticEngineException(
                    message.Code ?? "ENGINE_ERROR",
                    message.Message ?? "O motor local recusou a ação.",
                    message.Reason,
                    items));
            }
            else if (request.TerminalType is null || string.Equals(request.TerminalType, message.Type, StringComparison.Ordinal))
            {
                NotifyLibraryArtworkIfPresent(message);
                request.Completion.TrySetResult(message);
            }
            else if (string.Equals(message.Type, "catalog.artwork", StringComparison.Ordinal) && !string.IsNullOrWhiteSpace(message.Id))
            {
                CatalogArtworkReceived?.Invoke(this, new EngineCatalogArtworkItem(message.Id, message.CoverPath, message.WidePath));
            }
            else
            {
                NotifyLibraryArtworkIfPresent(message);
            }
            return;
        }

        switch (message.Type)
        {
            case "hello":
                _hello?.TrySetResult(new EngineHello(
                    message.Protocol ?? string.Empty,
                    message.Engine ?? string.Empty,
                    message.Capabilities ?? System.Array.Empty<string>()));
                break;

            case "library.snapshot" when message.Snapshot is { ValueKind: JsonValueKind.Object } snap:
                try
                {
                    var parsedSnap = LibraryWireParser.ParseSnapshot(snap);
                    LibrarySnapshotUpdated?.Invoke(this, parsedSnap);
                }
                catch { }
                break;

            case "catalog.artwork" when !string.IsNullOrWhiteSpace(message.Id):
                CatalogArtworkReceived?.Invoke(this, new EngineCatalogArtworkItem(message.Id, message.CoverPath, message.WidePath));
                break;

            case "library.artwork" when !string.IsNullOrWhiteSpace(message.Id):
                NotifyLibraryArtworkIfPresent(message);
                break;

            case "cancelled" or "diagnostics.cancelled" when message.SessionId is not null && !string.IsNullOrWhiteSpace(message.Reason):
                _cancelReasons[message.SessionId] = message.Reason;
                break;

            case "progress" when message.SessionId is not null:
                var mode = message.Mode ?? "complete";
                var phase = mode == "quick" ? (message.Stage ?? "regional") : (message.Phase ?? "rest");
                ProgressChanged?.Invoke(this, new DiagnosticProgress(
                    SessionId: message.SessionId,
                    Phase: phase,
                    Ratio: message.Ratio ?? 0,
                    LatestPingMs: message.LatestPingMs,
                    LiveJitterMs: message.LiveJitterMs,
                    LiveLoadDeltaMs: message.LiveLoadDeltaMs,
                    RegionId: message.RegionId,
                    Mode: mode,
                    Stage: message.Stage,
                    RegionLabel: message.RegionLabel,
                    RestBaseline: ReadRestBaseline(message.RestBaseline),
                    LocalReading: ReadCheckReading(message.LocalReading),
                    WifiReading: ReadCheckReading(message.WifiReading)));
                break;

            case "result" when message.SessionId is not null:
                if (string.Equals(message.Mode, "quick", StringComparison.Ordinal))
                {
                    var quick = new QuickCheckResult(
                        SessionId: message.SessionId,
                        Status: message.Status ?? "insufficient_samples",
                        GameId: message.GameId ?? "generic-gaming",
                        GameTitle: message.GameTitle ?? string.Empty,
                        EffectivePlatform: message.EffectivePlatform ?? "pc",
                        IsEstimate: message.IsEstimate,
                        ObservedTransport: message.ObservedTransport ?? "unknown",
                        RegionId: message.RegionId,
                        RegionLabel: message.RegionLabel,
                        TimedOut: message.TimedOut,
                        ValidRouteResponseCount: message.ValidRouteResponseCount,
                        RouteReading: ReadQuickReading(message.RouteReading),
                        WifiReading: ReadQuickReading(message.WifiReading));
                    CompleteQuickSession(quick);
                }
                else
                {
                    var result = new DiagnosticResult(
                        SessionId: message.SessionId,
                        Status: message.Status ?? "completed",
                        Verdict: message.Verdict,
                        Score: message.Score,
                        PingMs: message.PingMs,
                        JitterMs: message.JitterMs,
                        PacketLossPercentage: message.PacketLossPercentage,
                        WorstSpikeMs: message.WorstSpikeMs,
                        LoadMeasured: message.LoadMeasured,
                        RegionId: message.RegionId,
                        ProfileId: message.ProfileId,
                        AbortReason: message.AbortReason ?? message.InconclusiveReason,
                        LatencySeries: message.LatencySeries ?? System.Array.Empty<double>(),
                        LoadDeltaMs: message.LoadDeltaMs,
                        LoadTier: message.LoadTier,
                        GameId: message.GameId,
                        GameTitle: message.GameTitle,
                        Mode: message.Mode ?? "complete",
                        Headline: message.Headline,
                        Subtitle: message.Subtitle,
                        PrimaryWeight: message.PrimaryWeight,
                        SuitableUses: message.SuitableUses ?? System.Array.Empty<string>(),
                        EffectivePlatform: message.EffectivePlatform,
                        IsEstimate: message.IsEstimate,
                        ObservedTransport: message.ObservedTransport,
                        RegionLabel: message.RegionLabel,
                        RegionSource: message.RegionSource,
                        RegionIsGameScope: message.RegionIsGameScope,
                        PlannedCount: message.PlannedCount,
                        ValidResponseCount: message.ValidResponseCount,
                        TimeoutCount: message.TimeoutCount,
                        InvalidResponseCount: message.InvalidResponseCount,
                        P95Ms: message.P95Ms,
                        P99Ms: message.P99Ms,
                        OutOfOrderCount: message.OutOfOrderCount,
                        OutOfOrderRatePercentage: message.OutOfOrderRatePercentage,
                        SpikePattern: message.SpikePattern,
                        LoadTransfer: message.LoadTransfer,
                        BufferbloatGrade: message.BufferbloatGrade,
                        LoadStartIndex: message.LoadStartIndex,
                        Findings: ReadFindings(message.Findings),
                        Recommendations: message.Recommendations ?? System.Array.Empty<string>(),
                        PrimaryCause: message.PrimaryCause,
                        InconclusiveReason: message.InconclusiveReason,
                        WhatItProves: message.WhatItProves ?? System.Array.Empty<string>(),
                        WhatItDoesNotProve: message.WhatItDoesNotProve ?? System.Array.Empty<string>(),
                        RuleVersions: ReadStringDictionary(message.RuleVersions),
                        CapturedAtEpochMs: message.CapturedAtEpochMs);
                    CompleteSession(result);
                }
                break;

            case "diagnostics.progress" when message.SessionId is not null:
                DiagnosticsProgressChanged?.Invoke(this, new DiagnosticsProgress(
                    SessionId: message.SessionId,
                    Tab: message.Tab ?? string.Empty,
                    Stage: message.Stage ?? string.Empty,
                    Completed: message.Completed ?? 0,
                    Planned: message.Planned ?? 0,
                    LatestPingMs: message.LatestPingMs,
                    ResolvedIps: ReadResolvedIps(message.ResolvedIps),
                    RegionId: message.RegionId,
                    RegionLabel: message.RegionLabel));
                break;

            case "diagnostics.result" when message.SessionId is not null:
                var diagResult = new DiagnosticsResult(
                    SessionId: message.SessionId,
                    Tab: message.Tab ?? string.Empty,
                    TargetKey: message.TargetKey,
                    Host: message.Host,
                    Port: message.Port,
                    UsedIp: ReadResolvedIp(message.UsedIp),
                    ResolvedIps: ReadResolvedIps(message.ResolvedIps),
                    RegionId: message.RegionId,
                    RegionLabel: message.RegionLabel,
                    ObservedTransport: message.ObservedTransport ?? "unknown",
                    TcpAbortedAfter5Failures: message.TcpAbortedAfter5Failures,
                    Reading: ReadDiagnosticsReading(message.Reading));
                CompleteDiagnosticsSession(diagResult);
                break;

            case "error":
                string? cancelReason = message.Reason;
                if (cancelReason is null && message.SessionId is not null)
                {
                    _cancelReasons.TryRemove(message.SessionId, out cancelReason);
                }
                var error = new DiagnosticEngineException(
                    message.Code ?? "ENGINE_ERROR",
                    message.Message ?? "O motor de diagnóstico encontrou um erro.",
                    cancelReason);
                if (message.SessionId is not null)
                {
                    FaultSession(message.SessionId, error);
                }
                else
                {
                    if (!IsIntentionalCancellation(error))
                    {
                        EngineFaulted?.Invoke(this, error);
                    }
                    _hello?.TrySetException(error);
                }
                break;
        }
    }

    private void NotifyLibraryArtworkIfPresent(EngineWireMessage message)
    {
        if (!string.Equals(message.Type, "library.artwork", StringComparison.Ordinal) || string.IsNullOrWhiteSpace(message.Id))
        {
            return;
        }

        LibraryArtworkReceived?.Invoke(this, new EngineLibraryArtworkItem(
            message.Id,
            LocalArtworkPath(message.CoverArtworkPath),
            LocalArtworkPath(message.HeroArtworkPath),
            LocalArtworkPath(message.LogoArtworkPath)));
    }

    private void CompleteSession(DiagnosticResult result)
    {
        TaskCompletionSource<DiagnosticResult>? completion;
        string? gameId;
        string? gameTitle;
        lock (_gate)
        {
            if (_activeSessionId != result.SessionId) return;
            completion = _activeResult;
            gameId = _activeGameId;
            gameTitle = _activeGameTitle;
            ResetActiveStateLocked();
        }
        _cancelReasons.TryRemove(result.SessionId, out _);
        var finalResult = result.GameId is null && gameId is not null ? result with { GameId = gameId } : result;
        if (string.IsNullOrWhiteSpace(finalResult.GameTitle) && gameTitle is not null)
            finalResult = finalResult with { GameTitle = gameTitle };
        completion?.TrySetResult(finalResult);
        SessionActivityChanged?.Invoke(this, false);
        ResultReceived?.Invoke(this, finalResult);
    }

    private void CompleteQuickSession(QuickCheckResult result)
    {
        TaskCompletionSource<QuickCheckResult>? completion;
        string? gameTitle;
        lock (_gate)
        {
            if (_activeSessionId != result.SessionId) return;
            completion = _activeQuickResult;
            gameTitle = _activeGameTitle;
            ResetActiveStateLocked();
        }
        _cancelReasons.TryRemove(result.SessionId, out _);
        var finalResult = string.IsNullOrWhiteSpace(result.GameTitle) && gameTitle is not null
            ? result with { GameTitle = gameTitle }
            : result;
        completion?.TrySetResult(finalResult);
        SessionActivityChanged?.Invoke(this, false);
        QuickResultReceived?.Invoke(this, finalResult);
    }

    private void CompleteDiagnosticsSession(DiagnosticsResult result)
    {
        TaskCompletionSource<DiagnosticsResult>? completion;
        lock (_gate)
        {
            if (_activeSessionId != result.SessionId) return;
            completion = _activeDiagnosticsResult;
            ResetActiveStateLocked();
        }
        _cancelReasons.TryRemove(result.SessionId, out _);
        completion?.TrySetResult(result);
        SessionActivityChanged?.Invoke(this, false);
        DiagnosticsResultReceived?.Invoke(this, result);
    }

    private void Fault(DiagnosticEngineException error)
    {
        _connected = false;
        EngineFaulted?.Invoke(this, error);
        _hello?.TrySetException(error);

        TaskCompletionSource<DiagnosticResult>? checkCompletion;
        TaskCompletionSource<QuickCheckResult>? quickCompletion;
        TaskCompletionSource<DiagnosticsResult>? diagCompletion;
        lock (_gate)
        {
            checkCompletion = _activeResult;
            quickCompletion = _activeQuickResult;
            diagCompletion = _activeDiagnosticsResult;
            ResetActiveStateLocked();
        }
        if (checkCompletion is not null || quickCompletion is not null || diagCompletion is not null)
        {
            checkCompletion?.TrySetException(error);
            quickCompletion?.TrySetException(error);
            diagCompletion?.TrySetException(error);
            SessionActivityChanged?.Invoke(this, false);
        }
        foreach (var pending in _requests.Values) pending.Completion.TrySetException(error);
    }

    private static bool IsIntentionalCancellation(DiagnosticEngineException error) =>
        string.Equals(error.Code, "CANCELLED", StringComparison.Ordinal)
        || string.Equals(error.Reason, "user_cancelled", StringComparison.Ordinal)
        || string.Equals(error.Reason, "region_changed", StringComparison.Ordinal);

    private void FaultSession(string sessionId, DiagnosticEngineException error)
    {
        TaskCompletionSource<DiagnosticResult>? checkCompletion;
        TaskCompletionSource<QuickCheckResult>? quickCompletion;
        TaskCompletionSource<DiagnosticsResult>? diagCompletion;
        lock (_gate)
        {
            if (_activeSessionId != sessionId) return;
            checkCompletion = _activeResult;
            quickCompletion = _activeQuickResult;
            diagCompletion = _activeDiagnosticsResult;
            ResetActiveStateLocked();
        }
        _cancelReasons.TryRemove(sessionId, out _);
        if (!IsIntentionalCancellation(error))
        {
            EngineFaulted?.Invoke(this, error);
        }
        checkCompletion?.TrySetException(error);
        quickCompletion?.TrySetException(error);
        diagCompletion?.TrySetException(error);
        SessionActivityChanged?.Invoke(this, false);
    }

    private void CompleteForExit() => Fault(new DiagnosticEngineException("HOST_EXITED", "O motor de diagnóstico foi encerrado."));

    private void ClearActive(string sessionId)
    {
        bool cleared;
        lock (_gate)
        {
            if (_activeSessionId != sessionId) return;
            ResetActiveStateLocked();
            cleared = true;
        }
        _cancelReasons.TryRemove(sessionId, out _);
        if (cleared) SessionActivityChanged?.Invoke(this, false);
    }

    private void ResetActiveStateLocked()
    {
        _activeSessionId = null;
        _activeKind = ActiveSessionKind.None;
        _activeResult = null;
        _activeQuickResult = null;
        _activeDiagnosticsResult = null;
        _activeGameId = null;
        _activeGameTitle = null;
        _cancelDispatched = false;
    }

    private static string ResolveHostPath()
    {
        var configured = Environment.GetEnvironmentVariable("LAGCHECK_ENGINE_HOST");
        if (!string.IsNullOrWhiteSpace(configured)) return configured;
        var bundledExe = Path.Combine(AppContext.BaseDirectory, "engine", "LagCheckEngineHost.exe");
        if (File.Exists(bundledExe)) return bundledExe;
        var bundledBat = Path.Combine(AppContext.BaseDirectory, "engine", "bin", "engine-host.bat");
        if (File.Exists(bundledBat)) return bundledBat;

        // Development fallback: find the Gradle installDist from any WinUI bin/obj folder.
        var directory = new DirectoryInfo(AppContext.BaseDirectory);
        while (directory is not null)
        {
            var candidate = Path.Combine(directory.FullName, "android", "engine-host", "build", "install", "engine-host", "bin", "engine-host.bat");
            if (File.Exists(candidate)) return candidate;
            directory = directory.Parent;
        }
        return bundledExe;
    }

    private static string NewId() => Guid.NewGuid().ToString("N");

    private sealed class PendingRequest
    {
        public PendingRequest(string? terminalType)
        {
            TerminalType = terminalType;
            Completion = new(TaskCreationOptions.RunContinuationsAsynchronously);
        }

        public string? TerminalType { get; }
        public TaskCompletionSource<EngineWireMessage> Completion { get; }
    }

    private void ThrowIfDisposed() => ObjectDisposedException.ThrowIf(_disposed, this);
    public ValueTask ShutdownAsync() => DisposeAsync();

    public async ValueTask DisposeAsync()
    {
        if (_disposed) return;
        _disposed = true;
        _environmentMonitor.NetworkChanged -= OnEnvironmentNetworkChanged;
        _environmentMonitor.PowerSuspended -= OnEnvironmentPowerSuspended;
        if (_ownsEnvironmentMonitor) _environmentMonitor.Dispose();
        await _transport.DisposeAsync().ConfigureAwait(false);
        if (_reader is not null) await _reader.ConfigureAwait(false);
        if (_stderr is not null) await _stderr.ConfigureAwait(false);
        _writeLock.Dispose();
        // _connectLock não é descartado: ConnectAsync encerra o cliente com ela em uso (protocolo incompatível)
        // e o Release seguinte esconderia o erro. SemaphoreSlim sem WaitHandle não segura recurso do sistema.
        _libraryScanLock.Dispose();
    }
}
