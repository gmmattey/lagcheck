using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Globalization;
using System.Text.Json;
using System.Threading;
using System.Threading.Channels;
using System.Threading.Tasks;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;
using Xunit;

namespace LagCheck.WinUI.Tests;

[Collection("Idioma")]
public sealed class XRayLogicTests : IDisposable
{
    private readonly AppLanguage _prevLang = LocalizationService.Instance.SelectedLanguage;

    public XRayLogicTests()
    {
        LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;
    }

    public void Dispose()
    {
        LocalizationService.Instance.SelectedLanguage = _prevLang;
    }

    [Theory]
    [InlineData("", "27015")]
    [InlineData("   ", "27015")]
    [InlineData("0.0.0.0", "27015")]
    [InlineData("::", "27015")]
    [InlineData("[::]", "27015")]
    [InlineData("play server.gg", "27015")]
    [InlineData("play.server.gg", "")]
    [InlineData("play.server.gg", "   ")]
    [InlineData("play.server.gg", "0")]
    [InlineData("play.server.gg", "65536")]
    [InlineData("play.server.gg", "abc")]
    [InlineData("play.server.gg", "-1")]
    public void ValidateServerInput_rejects_missing_port_invalid_port_or_invalid_host(string host, string port)
    {
        var result = XRayLogic.ValidateServerInput(host, port);
        Assert.False(result.IsValid);
        Assert.False(string.IsNullOrWhiteSpace(result.ErrorMessage));
    }

    [Theory]
    [InlineData("play.server.gg", "27015", "play.server.gg", 27015)]
    [InlineData(" 203.0.113.24 ", " 7777 ", "203.0.113.24", 7777)]
    [InlineData("[2001:db8::1]", "25565", "2001:db8::1", 25565)]
    public void ValidateServerInput_accepts_valid_host_and_mandatory_port(string rawHost, string rawPort, string expectedHost, int expectedPort)
    {
        var result = XRayLogic.ValidateServerInput(rawHost, rawPort);
        Assert.True(result.IsValid);
        Assert.Equal(expectedHost, result.Host);
        Assert.Equal(expectedPort, result.Port);
        Assert.Null(result.ErrorMessage);
    }

    [Fact]
    public void Cable_with_valid_ipv4_gateway_allows_dns_probe_and_never_invents_wifi_or_signal()
    {
        var cableWithGateway = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0");
        var display = XRayLogic.BuildLocalEnvironmentDisplay(cableWithGateway);

        Assert.True(XRayLogic.CanProbeGatewayDns(cableWithGateway));
        Assert.True(display.CanProbeGateway);
        Assert.Equal("Cabo", display.TransportLabel);
        Assert.Equal("192.168.0.23", display.LocalIpText);
        Assert.Equal("192.168.0.1", display.GatewayIpText);
        Assert.Null(display.PreCheckNotice);

        var diagResult = new DiagnosticsResult(
            SessionId: "loc-1",
            Tab: "local",
            TargetKey: null,
            Host: null,
            Port: null,
            UsedIp: null,
            ResolvedIps: Array.Empty<ResolvedIpAddress>(),
            RegionId: null,
            RegionLabel: null,
            ObservedTransport: "ethernet",
            TcpAbortedAfter5Failures: false,
            Reading: new DiagnosticsReadingResult(
                RuleVersion: "diagnostics-reading-v1",
                Protocol: "UDP_DNS_LOCAL",
                Status: "COMPLETED",
                PlannedCount: 5,
                ValidCount: 5,
                FailureCount: 0,
                TimeoutCount: 0,
                TransportErrorCount: 0,
                InvalidResponseCount: 0,
                P50Ms: 1.8,
                P95Ms: 2.9,
                MinMs: 1.1,
                MaxMs: 3.0,
                JitterMs: 0.4,
                PacketLossPercentage: 0.0));

        var presentation = XRayLogic.BuildLocalResult(diagResult, cableWithGateway);
        Assert.Equal(XRayOutcomeStatus.Completed, presentation.Status);
        Assert.Equal("UDP (DNS local · porta 53)", presentation.ProtocolLabel);
        Assert.Equal("Cabo", presentation.ObservedTransportLabel);
        Assert.DoesNotContain("Wi-Fi", presentation.CopyReportText, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("Wi-Fi", presentation.Subtitle, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("NAT", presentation.CopyReportText, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("sinal", presentation.CopyReportText, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("Mbps", presentation.CopyReportText, StringComparison.OrdinalIgnoreCase);
    }

    [Theory]
    [InlineData("ethernet", null)]
    [InlineData("ethernet", "fe80::1")]
    [InlineData("ethernet", "999.1.1.1")]
    [InlineData("wifi", "")]
    [InlineData("cellular", "10.0.0.1")]
    [InlineData("unknown", "192.168.0.1")]
    public void Local_probe_requires_wired_or_wifi_with_valid_ipv4_gateway(string transport, string? gateway)
    {
        var env = new NetworkEnvironmentSnapshot(transport, false, gateway, "10.0.0.5");
        Assert.False(XRayLogic.CanProbeGatewayDns(env));

        var display = XRayLogic.BuildLocalEnvironmentDisplay(env);
        Assert.False(display.CanProbeGateway);
        Assert.False(string.IsNullOrWhiteSpace(display.PreCheckNotice));
        Assert.Contains("roteador", display.PreCheckNotice, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("gateway", display.PreCheckNotice, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("IPv4", display.PreCheckNotice, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("sonda DNS", display.PreCheckNotice, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public void Local_result_uses_plain_router_language_without_blaming_router()
    {
        var env = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0");
        var noReply = new DiagnosticsResult(
            SessionId: "loc-none",
            Tab: "local",
            TargetKey: null,
            Host: null,
            Port: null,
            UsedIp: null,
            ResolvedIps: Array.Empty<ResolvedIpAddress>(),
            RegionId: null,
            RegionLabel: null,
            ObservedTransport: "ethernet",
            TcpAbortedAfter5Failures: false,
            Reading: new DiagnosticsReadingResult(
                RuleVersion: "diagnostics-reading-v1",
                Protocol: "UDP_DNS_LOCAL",
                Status: "NO_RESPONSE",
                PlannedCount: 5,
                ValidCount: 0,
                FailureCount: 5,
                TimeoutCount: 5,
                TransportErrorCount: 0,
                InvalidResponseCount: 0,
                P50Ms: null,
                P95Ms: null,
                MinMs: null,
                MaxMs: null,
                JitterMs: null,
                PacketLossPercentage: null));

        var vm = XRayLogic.BuildLocalResult(noReply, env);
        Assert.Contains("roteador", vm.Headline, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("gateway", vm.Headline, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("gateway", vm.Subtitle, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("gateway", vm.CopyReportText, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("gateway", vm.Disclaimer, StringComparison.OrdinalIgnoreCase);
        Assert.Contains("não quer dizer que ele esteja com defeito", vm.Subtitle, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public void Invalid_target_errors_follow_active_app_language()
    {
        var service = LocalizationService.Instance;
        var invalidPortEx = new DiagnosticEngineException("INVALID_TARGET", "Porta inválida (use 1 a 65535)");
        var emptyHostEx = new DiagnosticEngineException("INVALID_TARGET", "Informe o endereço do servidor");
        var unspecifiedEx = new DiagnosticEngineException("INVALID_TARGET", "Endereço não especificado não é permitido");
        var genericEx = new DiagnosticEngineException("INVALID_TARGET", "Destino inválido");

        service.SelectedLanguage = AppLanguage.PtBr;
        Assert.Equal("Porta inválida. Use um número entre 1 e 65535.", XRayLogic.FormatDiagnosticsError(invalidPortEx));
        Assert.Equal("Informe o endereço do servidor.", EngineErrorFormatter.Format(emptyHostEx, "Fallback"));
        Assert.Equal("Endereço não especificado não é permitido.", XRayLogic.FormatDiagnosticsError(unspecifiedEx));
        Assert.Equal("Endereço ou porta inválidos.", EngineErrorFormatter.Format(genericEx, "Fallback"));

        service.SelectedLanguage = AppLanguage.En;
        Assert.Equal("Invalid port. Use a number from 1 to 65535.", XRayLogic.FormatDiagnosticsError(invalidPortEx));
        Assert.Equal("Enter the server address.", EngineErrorFormatter.Format(emptyHostEx, "Fallback"));
        Assert.Equal("Unspecified address is not allowed.", XRayLogic.FormatDiagnosticsError(unspecifiedEx));
        Assert.Equal("Invalid server address or port.", EngineErrorFormatter.Format(genericEx, "Fallback"));

        service.SelectedLanguage = AppLanguage.Es;
        Assert.Equal("Puerto inválido. Usa un número entre 1 y 65535.", XRayLogic.FormatDiagnosticsError(invalidPortEx));
        Assert.Equal("Ingresa la dirección del servidor.", EngineErrorFormatter.Format(emptyHostEx, "Fallback"));
        Assert.Equal("No se permite una dirección no especificada.", XRayLogic.FormatDiagnosticsError(unspecifiedEx));
        Assert.Equal("Dirección o puerto no válidos.", EngineErrorFormatter.Format(genericEx, "Fallback"));
    }

    [Fact]
    public void Server_tcp_fallback_and_5_failure_cutoff_show_protocol_resolved_ips_and_no_blame()
    {
        var abortedResult = new DiagnosticsResult(
            SessionId: "srv-abort",
            Tab: "server",
            TargetKey: "play.example.gg:27015",
            Host: "play.example.gg",
            Port: 27015,
            UsedIp: null,
            ResolvedIps:
            [
                new ResolvedIpAddress("203.0.113.24", "IPV4"),
                new ResolvedIpAddress("2001:db8::24", "IPV6"),
            ],
            RegionId: null,
            RegionLabel: null,
            ObservedTransport: "ethernet",
            TcpAbortedAfter5Failures: true,
            Reading: new DiagnosticsReadingResult(
                RuleVersion: "diagnostics-reading-v1",
                Protocol: "TCP_CONNECT",
                Status: "NO_RESPONSE",
                PlannedCount: 20,
                ValidCount: 0,
                FailureCount: 5,
                TimeoutCount: 5,
                TransportErrorCount: 0,
                InvalidResponseCount: 0,
                P50Ms: null,
                P95Ms: null,
                MinMs: null,
                MaxMs: null,
                JitterMs: null,
                PacketLossPercentage: null));

        var abortedVm = XRayLogic.BuildServerResult(abortedResult);
        Assert.Equal(XRayOutcomeStatus.NoResponse, abortedVm.Status);
        Assert.Equal("SEM RESPOSTA", abortedVm.Headline);
        Assert.True(abortedVm.TcpAbortedAfter5Failures);
        Assert.False(string.IsNullOrWhiteSpace(abortedVm.TcpAbortedNotice));
        Assert.True(abortedVm.IsTcpFallback);
        Assert.False(string.IsNullOrWhiteSpace(abortedVm.TcpFallbackNotice));
        Assert.Equal("TCP Connect", abortedVm.ProtocolLabel);
        Assert.Equal(2, abortedVm.ResolvedIpLabels.Count);
        Assert.Contains("203.0.113.24 (IPv4)", abortedVm.ResolvedIpLabels);
        Assert.Contains("2001:db8::24 (IPv6)", abortedVm.ResolvedIpLabels);
        Assert.Empty(abortedVm.Metrics);

        var tcpCompleted = abortedResult with
        {
            TcpAbortedAfter5Failures = false,
            UsedIp = new ResolvedIpAddress("203.0.113.24", "IPV4"),
            Reading = new DiagnosticsReadingResult(
                RuleVersion: "diagnostics-reading-v1",
                Protocol: "TCP_CONNECT",
                Status: "COMPLETED",
                PlannedCount: 20,
                ValidCount: 20,
                FailureCount: 0,
                TimeoutCount: 0,
                TransportErrorCount: 0,
                InvalidResponseCount: 0,
                P50Ms: 28.0,
                P95Ms: 36.0,
                MinMs: 25.0,
                MaxMs: 39.0,
                JitterMs: 2.1,
                PacketLossPercentage: 0.0),
        };

        var tcpCompletedVm = XRayLogic.BuildServerResult(tcpCompleted);
        Assert.Equal(XRayOutcomeStatus.Completed, tcpCompletedVm.Status);
        Assert.True(tcpCompletedVm.IsTcpFallback);
        Assert.Equal("203.0.113.24 (IPv4)", tcpCompletedVm.UsedIpText);
        Assert.DoesNotContain(tcpCompletedVm.Metrics, m => m.Label == "Perda");
    }

    [Theory]
    [InlineData("UNOBSERVABLE", XRayOutcomeStatus.Unobservable)]
    [InlineData("NO_RESPONSE", XRayOutcomeStatus.NoResponse)]
    [InlineData("INSUFFICIENT_SAMPLES", XRayOutcomeStatus.Inconclusive)]
    public void Internet_and_local_unobservable_no_response_and_inconclusive_emit_no_metrics_or_score(
        string wireStatus,
        XRayOutcomeStatus expectedStatus)
    {
        var internetRaw = new DiagnosticsResult(
            SessionId: "inet-1",
            Tab: "internet",
            TargetKey: null,
            Host: null,
            Port: null,
            UsedIp: null,
            ResolvedIps: Array.Empty<ResolvedIpAddress>(),
            RegionId: "sa-east-1",
            RegionLabel: "São Paulo",
            ObservedTransport: "wifi",
            TcpAbortedAfter5Failures: false,
            Reading: new DiagnosticsReadingResult(
                RuleVersion: "diagnostics-reading-v1",
                Protocol: "UDP_GAMELIFT",
                Status: wireStatus,
                PlannedCount: 20,
                ValidCount: wireStatus == "INSUFFICIENT_SAMPLES" ? 3 : 0,
                FailureCount: 17,
                TimeoutCount: 17,
                TransportErrorCount: 0,
                InvalidResponseCount: 0,
                P50Ms: 999.0,
                P95Ms: 999.0,
                MinMs: 999.0,
                MaxMs: 999.0,
                JitterMs: 999.0,
                PacketLossPercentage: 85.0));

        var internetVm = XRayLogic.BuildInternetResult(internetRaw);
        Assert.Equal(expectedStatus, internetVm.Status);
        Assert.Empty(internetVm.Metrics);
        Assert.Null(internetVm.RoutePingMs);
        Assert.Empty(internetVm.LiveSeries);

        var localVm = XRayLogic.BuildLocalResult(
            internetRaw with { Tab = "local", Reading = internetRaw.Reading with { Protocol = "UDP_DNS_LOCAL" } },
            new NetworkEnvironmentSnapshot("ethernet", false, null, "192.168.0.10"));
        Assert.Equal(expectedStatus, localVm.Status);
        Assert.Empty(localVm.Metrics);
    }

    [Fact]
    public void Internet_comparison_bars_only_include_regions_actually_measured()
    {
        var results = new Dictionary<string, DiagnosticsResult>(StringComparer.OrdinalIgnoreCase)
        {
            ["us-east-1"] = MakeInternetCompleted("us-east-1", "Virgínia", 128.0),
            ["sa-east-1"] = MakeInternetCompleted("sa-east-1", "São Paulo", 16.0),
        };

        var bars = XRayLogic.BuildInternetComparisonBars(results, "sa-east-1");
        Assert.Equal(2, bars.Count);
        Assert.Equal("sa-east-1", bars[0].RegionId);
        Assert.True(bars[0].IsLatest);
        Assert.Equal("us-east-1", bars[1].RegionId);
        Assert.Equal(1.0, bars[1].FillRatio, precision: 3);
        Assert.False(bars[1].IsLatest);
    }

    [Fact]
    public async Task Controller_explains_SESSION_ACTIVE_and_manages_targets_and_history_over_wire()
    {
        var transport = new FakeEngineTransport();
        var env = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0");
        var monitor = new FakeEnvironmentMonitor(env);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        var targets = new List<SavedDiagnosticsTarget>
        {
            new("play.clan.gg:27015", "play.clan.gg", 27015, "HOSTNAME", "Clã", 1700000000000),
        };
        var history = new List<DiagnosticsHistoryEntry>();

        transport.OnCommand("hello", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"hello","requestId":"{{reqId}}","protocol":"lagcheck-engine-v2","engine":"kotlin-jvm","capabilities":["xray-cable"]}""");
        });
        transport.OnCommand("diagnostics.targets.list", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput(JsonSerializer.Serialize(new { type = "diagnostics.targets.list", requestId = reqId, targets }, EngineProtocol.Json));
        });
        transport.OnCommand("diagnostics.targets.save", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            var host = cmd.GetProperty("host").GetString()!;
            var port = cmd.GetProperty("port").GetInt32();
            var label = cmd.TryGetProperty("label", out var l) ? l.GetString() : null;
            targets.Insert(0, new SavedDiagnosticsTarget($"{host}:{port}", host, port, "HOSTNAME", label, 1700000001000));
            transport.EnqueueOutput(JsonSerializer.Serialize(new { type = "diagnostics.targets.list", requestId = reqId, targets }, EngineProtocol.Json));
        });
        transport.OnCommand("diagnostics.targets.remove", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            var key = cmd.GetProperty("targetKey").GetString()!;
            targets.RemoveAll(t => t.TargetKey == key);
            transport.EnqueueOutput(JsonSerializer.Serialize(new { type = "diagnostics.targets.list", requestId = reqId, targets }, EngineProtocol.Json));
        });
        transport.OnCommand("diagnostics.history.list", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput(JsonSerializer.Serialize(new { type = "diagnostics.history.list", requestId = reqId, entries = history }, EngineProtocol.Json));
        });
        transport.OnCommand("diagnostics.history.clear", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            history.Clear();
            transport.EnqueueOutput(JsonSerializer.Serialize(new { type = "diagnostics.history.list", requestId = reqId, entries = history }, EngineProtocol.Json));
        });
        transport.OnCommand("diagnostics.server.start", (cmd, _) =>
        {
            var sessionId = cmd.GetProperty("sessionId").GetString()!;
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"error","requestId":"{{reqId}}","sessionId":"{{sessionId}}","code":"SESSION_ACTIVE","message":"Já existe uma medição em andamento"}""");
        });

        var ctrl = new XRayController(new EngineClientXRayAdapter(client));
        await ctrl.LoadSavedDataAsync();

        Assert.Single(ctrl.SavedTargets);
        Assert.True(await ctrl.SaveTargetAsync("rust.weekly.gg", "28015", "Rust"));
        Assert.Equal(2, ctrl.SavedTargets.Count);

        Assert.True(await ctrl.RemoveTargetAsync("rust.weekly.gg:28015"));
        Assert.Single(ctrl.SavedTargets);

        var started = await ctrl.StartServerAsync("play.clan.gg", "27015");
        Assert.False(started);
        Assert.True(ctrl.LastErrorWasSessionActive);
        Assert.False(ctrl.IsRunning);
        Assert.Contains("andamento", ctrl.LastErrorMessage);

        Assert.True(await ctrl.ClearHistoryAsync());
        Assert.Empty(ctrl.History);
    }

    [Fact]
    public async Task Network_change_and_cancel_clear_running_state_without_partial_result()
    {
        var transport = new FakeEngineTransport();
        var env = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.23", "eth0");
        var monitor = new FakeEnvironmentMonitor(env);
        await using var client = new DiagnosticEngineClient(transport, monitor);

        var localStarted = new TaskCompletionSource();
        transport.OnCommand("hello", (cmd, _) =>
        {
            var reqId = cmd.GetProperty("requestId").GetString();
            transport.EnqueueOutput($$"""{"type":"hello","requestId":"{{reqId}}","protocol":"lagcheck-engine-v2","engine":"kotlin-jvm","capabilities":["xray-cable"]}""");
        });
        transport.OnCommand("diagnostics.local.start", (_, _) => localStarted.TrySetResult());
        transport.OnCommand("diagnostics.cancel", (cmd, _) =>
        {
            var sessionId = cmd.GetProperty("sessionId").GetString()!;
            var reqId = cmd.GetProperty("requestId").GetString();
            var reason = cmd.GetProperty("reason").GetString();
            transport.EnqueueOutput($$"""{"type":"diagnostics.cancelled","requestId":"{{reqId}}","sessionId":"{{sessionId}}","reason":"{{reason}}"}""");
            transport.EnqueueOutput($$"""{"type":"error","sessionId":"{{sessionId}}","code":"CANCELLED","message":"Medição cancelada"}""");
        });

        var ctrl = new XRayController(new EngineClientXRayAdapter(client));
        var runTask = ctrl.StartLocalAsync();
        await localStarted.Task;

        monitor.EmitNetworkChanged(new NetworkEnvironmentSnapshot("wifi", false, "10.0.0.1", "10.0.0.8", "wifi0"));
        var ok = await runTask;

        Assert.False(ok);
        Assert.False(ctrl.IsRunning);
        Assert.Null(ctrl.LastLocalResult);
        Assert.Equal("network_changed", ctrl.LastCancelReason);
        Assert.Contains("conexão mudou", ctrl.LastErrorMessage, StringComparison.OrdinalIgnoreCase);
    }

    [Fact]
    public void XRay_strings_are_translated_in_pt_en_and_es()
    {
        var service = LocalizationService.Instance;

        service.SelectedLanguage = AppLanguage.PtBr;
        Assert.Equal("RAIO-X DA CONEXÃO", Strings.Tr("RAIO-X DA CONEXÃO"));
        Assert.Equal("Minha rede", Strings.Tr("Minha rede"));
        Assert.Equal("SEM RESPOSTA", Strings.Tr("SEM RESPOSTA"));

        service.SelectedLanguage = AppLanguage.En;
        Assert.Equal("CONNECTION X-RAY", Strings.Tr("RAIO-X DA CONEXÃO"));
        Assert.Equal("My network", Strings.Tr("Minha rede"));
        Assert.Equal("NO RESPONSE", Strings.Tr("SEM RESPOSTA"));

        service.SelectedLanguage = AppLanguage.Es;
        Assert.Equal("RAYOS X DE LA CONEXIÓN", Strings.Tr("RAIO-X DA CONEXÃO"));
        Assert.Equal("Mi red", Strings.Tr("Minha rede"));
        Assert.Equal("SIN RESPUESTA", Strings.Tr("SEM RESPOSTA"));
    }

    private static DiagnosticsResult MakeInternetCompleted(string regionId, string regionLabel, double p50Ms) => new(
        SessionId: $"inet-{regionId}",
        Tab: "internet",
        TargetKey: null,
        Host: null,
        Port: null,
        UsedIp: null,
        ResolvedIps: Array.Empty<ResolvedIpAddress>(),
        RegionId: regionId,
        RegionLabel: regionLabel,
        ObservedTransport: "ethernet",
        TcpAbortedAfter5Failures: false,
        Reading: new DiagnosticsReadingResult(
            RuleVersion: "diagnostics-reading-v1",
            Protocol: "UDP_GAMELIFT",
            Status: "COMPLETED",
            PlannedCount: 20,
            ValidCount: 20,
            FailureCount: 0,
            TimeoutCount: 0,
            TransportErrorCount: 0,
            InvalidResponseCount: 0,
            P50Ms: p50Ms,
            P95Ms: p50Ms + 6,
            MinMs: p50Ms - 2,
            MaxMs: p50Ms + 8,
            JitterMs: 1.5,
            PacketLossPercentage: 0.0));

    private sealed class FakeEnvironmentMonitor : ISystemEnvironmentMonitor
    {
        public FakeEnvironmentMonitor(NetworkEnvironmentSnapshot initial) => Current = initial;
        public NetworkEnvironmentSnapshot Current { get; private set; }
        public event EventHandler<NetworkEnvironmentSnapshot>? NetworkChanged;
        public event EventHandler? PowerSuspended;
        public void Start() { }
        public void EmitNetworkChanged(NetworkEnvironmentSnapshot next)
        {
            Current = next;
            NetworkChanged?.Invoke(this, next);
        }
        public void EmitPowerSuspended() => PowerSuspended?.Invoke(this, EventArgs.Empty);
        public void Dispose() { }
    }

    private sealed class FakeEngineTransport : IEngineProcessTransport
    {
        private readonly Channel<string> _stdout = Channel.CreateUnbounded<string>();
        private readonly ConcurrentDictionary<string, Action<JsonElement, FakeEngineTransport>> _handlers = new(StringComparer.Ordinal);
        private bool _running;

        public event EventHandler? Exited;

        public void OnCommand(string type, Action<JsonElement, FakeEngineTransport> handler) => _handlers[type] = handler;
        public void EnqueueOutput(string line) => _stdout.Writer.TryWrite(line);
        public Task<bool> IsRunningAsync() => Task.FromResult(_running);
        public Task StartAsync()
        {
            _running = true;
            return Task.CompletedTask;
        }

        public Task WriteLineAsync(string line, CancellationToken cancellationToken)
        {
            using var doc = JsonDocument.Parse(line);
            var type = doc.RootElement.GetProperty("type").GetString()!;
            if (_handlers.TryGetValue(type, out var handler))
            {
                handler(doc.RootElement.Clone(), this);
            }
            return Task.CompletedTask;
        }

        public async Task<string?> ReadLineAsync(CancellationToken cancellationToken)
        {
            try { return await _stdout.Reader.ReadAsync(cancellationToken).ConfigureAwait(false); }
            catch (ChannelClosedException) { return null; }
        }

        public Task DrainErrorAsync() => Task.CompletedTask;

        public ValueTask DisposeAsync()
        {
            _running = false;
            _stdout.Writer.TryComplete();
            Exited?.Invoke(this, EventArgs.Empty);
            return ValueTask.CompletedTask;
        }
    }
}
