using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Diagnostic;

public enum XRayTab
{
    Internet,
    Server,
    Local,
}

public enum XRayStatusTone
{
    Ok,
    Warn,
    Bad,
    Neutral,
}

public enum XRayOutcomeStatus
{
    Completed,
    NoResponse,
    Inconclusive,
    Unobservable,
}

public sealed record XRayMetricItem(
    string Label,
    string Value,
    string Unit);

public sealed record XRayRegionChoice(
    string Id,
    string Label);

public sealed record XRayInternetRegionBar(
    string RegionId,
    string RegionLabel,
    double? P50Ms,
    double FillRatio,
    XRayOutcomeStatus Status,
    bool IsLatest);

public sealed record XRayServerValidationResult(
    bool IsValid,
    string Host,
    int Port,
    string? ErrorMessage);

public sealed record XRayLocalEnvironmentDisplay(
    string TransportLabel,
    string LocalIpText,
    string GatewayIpText,
    string MeteredText,
    bool CanProbeGateway,
    string? PreCheckNotice);

public sealed record XRayInternetResultPresentation(
    XRayOutcomeStatus Status,
    XRayStatusTone Tone,
    string Headline,
    string Subtitle,
    string ProtocolLabel,
    string RegionId,
    string RegionLabel,
    string ObservedTransportLabel,
    string ResponseCountText,
    IReadOnlyList<XRayMetricItem> Metrics,
    IReadOnlyList<XRayInternetRegionBar> ComparisonBars,
    IReadOnlyList<double> LiveSeries,
    string Disclaimer,
    double? RoutePingMs);

public sealed record XRayServerResultPresentation(
    XRayOutcomeStatus Status,
    XRayStatusTone Tone,
    string Headline,
    string Subtitle,
    string ProtocolLabel,
    bool IsTcpFallback,
    string? TcpFallbackNotice,
    bool TcpAbortedAfter5Failures,
    string? TcpAbortedNotice,
    string TargetDisplay,
    string UsedIpText,
    IReadOnlyList<string> ResolvedIpLabels,
    string ObservedTransportLabel,
    string ResponseCountText,
    IReadOnlyList<XRayMetricItem> Metrics,
    IReadOnlyList<double> LiveSeries,
    string Disclaimer);

public sealed record XRayLocalResultPresentation(
    XRayOutcomeStatus Status,
    XRayStatusTone Tone,
    string Headline,
    string Subtitle,
    string ProtocolLabel,
    string ObservedTransportLabel,
    string LocalIpText,
    string GatewayIpText,
    string ResponseCountText,
    IReadOnlyList<XRayMetricItem> Metrics,
    string Disclaimer,
    string CopyReportText);

public interface IXRayEngine
{
    NetworkEnvironmentSnapshot CurrentEnvironment { get; }
    Task<EngineCatalogSnapshot> GetCatalogSnapshotAsync(CancellationToken cancellationToken = default);
    Task<ApproximateLocation> GetApproximateLocationAsync(CancellationToken cancellationToken = default);
    Task<IReadOnlyList<SavedDiagnosticsTarget>> GetTargetsAsync(CancellationToken cancellationToken = default);
    Task<IReadOnlyList<SavedDiagnosticsTarget>> SaveTargetAsync(string host, int port, string? label, CancellationToken cancellationToken = default);
    Task<IReadOnlyList<SavedDiagnosticsTarget>> RemoveTargetAsync(string targetKey, CancellationToken cancellationToken = default);
    Task<IReadOnlyList<DiagnosticsHistoryEntry>> GetHistoryAsync(CancellationToken cancellationToken = default);
    Task<IReadOnlyList<DiagnosticsHistoryEntry>> ClearHistoryAsync(CancellationToken cancellationToken = default);
    Task<DiagnosticsResult> StartInternetAsync(string regionId, NetworkEnvironmentSnapshot env, CancellationToken cancellationToken = default);
    Task<DiagnosticsResult> StartServerAsync(string host, int port, NetworkEnvironmentSnapshot env, CancellationToken cancellationToken = default);
    Task<DiagnosticsResult> StartLocalAsync(NetworkEnvironmentSnapshot env, CancellationToken cancellationToken = default);
    Task CancelAsync(string reason, CancellationToken cancellationToken = default);
}

public sealed class EngineClientXRayAdapter : IXRayEngine
{
    private readonly DiagnosticEngineClient _client;

    public EngineClientXRayAdapter(DiagnosticEngineClient client) =>
        _client = client ?? throw new ArgumentNullException(nameof(client));

    public NetworkEnvironmentSnapshot CurrentEnvironment => _client.EnvironmentMonitor.Current;

    public Task<EngineCatalogSnapshot> GetCatalogSnapshotAsync(CancellationToken cancellationToken = default) =>
        _client.GetCatalogSnapshotV2Async(0, 600, cancellationToken);

    public async Task<ApproximateLocation> GetApproximateLocationAsync(CancellationToken cancellationToken = default)
    {
        var loc = await _client.GetApproximateLocationAsync(cancellationToken).ConfigureAwait(false);
        if (loc is { Enabled: true, HasCoordinates: false })
        {
            return await _client.RefreshApproximateLocationAsync(cancellationToken).ConfigureAwait(false);
        }
        return loc;
    }

    public Task<IReadOnlyList<SavedDiagnosticsTarget>> GetTargetsAsync(CancellationToken cancellationToken = default) =>
        _client.GetDiagnosticsTargetsAsync(cancellationToken);

    public Task<IReadOnlyList<SavedDiagnosticsTarget>> SaveTargetAsync(string host, int port, string? label, CancellationToken cancellationToken = default) =>
        _client.SaveDiagnosticsTargetAsync(host, port, label, cancellationToken);

    public Task<IReadOnlyList<SavedDiagnosticsTarget>> RemoveTargetAsync(string targetKey, CancellationToken cancellationToken = default) =>
        _client.RemoveDiagnosticsTargetAsync(targetKey, cancellationToken);

    public Task<IReadOnlyList<DiagnosticsHistoryEntry>> GetHistoryAsync(CancellationToken cancellationToken = default) =>
        _client.GetDiagnosticsHistoryAsync(cancellationToken);

    public Task<IReadOnlyList<DiagnosticsHistoryEntry>> ClearHistoryAsync(CancellationToken cancellationToken = default) =>
        _client.ClearDiagnosticsHistoryAsync(cancellationToken);

    public Task<DiagnosticsResult> StartInternetAsync(string regionId, NetworkEnvironmentSnapshot env, CancellationToken cancellationToken = default) =>
        _client.StartInternetDiagnosticsAsync(regionId, env, cancellationToken);

    public Task<DiagnosticsResult> StartServerAsync(string host, int port, NetworkEnvironmentSnapshot env, CancellationToken cancellationToken = default) =>
        _client.StartServerDiagnosticsAsync(host, port, env, cancellationToken);

    public Task<DiagnosticsResult> StartLocalAsync(NetworkEnvironmentSnapshot env, CancellationToken cancellationToken = default) =>
        _client.StartLocalDiagnosticsAsync(env, cancellationToken);

    public Task CancelAsync(string reason, CancellationToken cancellationToken = default) =>
        _client.CancelAsync(reason, cancellationToken);
}

/// <summary>
/// Regras puras de validação, formatação e apresentação do Raio-X (etapa 6).
/// Não calcula limiares, não atribui nota e nunca acusa roteador ou operadora.
/// </summary>
public static class XRayLogic
{
    public const string ClosestRegionId = "closest";

    public static XRayServerValidationResult ValidateServerInput(string? rawHost, string? rawPort)
    {
        var host = (rawHost ?? string.Empty).Trim();
        if (host.StartsWith('[') && host.EndsWith(']') && host.Length > 2)
        {
            host = host[1..^1].Trim();
        }

        if (string.IsNullOrEmpty(host))
        {
            return new XRayServerValidationResult(false, string.Empty, 0, Strings.Tr("Informe o endereço do servidor (IP ou domínio)."));
        }

        if (host.Any(char.IsWhiteSpace))
        {
            return new XRayServerValidationResult(false, host, 0, Strings.Tr("O endereço do servidor não pode conter espaços."));
        }

        if (string.Equals(host, "0.0.0.0", StringComparison.Ordinal)
            || string.Equals(host, "::", StringComparison.Ordinal)
            || string.Equals(host, "::0", StringComparison.Ordinal))
        {
            return new XRayServerValidationResult(false, host, 0, Strings.Tr("Endereço não especificado não é permitido."));
        }

        var portText = (rawPort ?? string.Empty).Trim();
        if (string.IsNullOrEmpty(portText))
        {
            return new XRayServerValidationResult(false, host, 0, Strings.Tr("Informe a porta do servidor (1 a 65535)."));
        }

        if (!int.TryParse(portText, NumberStyles.None, CultureInfo.InvariantCulture, out var port) || port < 1 || port > 65535)
        {
            return new XRayServerValidationResult(false, host, 0, Strings.Tr("Porta inválida. Use um número entre 1 e 65535."));
        }

        return new XRayServerValidationResult(true, host, port, null);
    }

    public static bool IsValidIpv4Literal(string? value)
    {
        if (string.IsNullOrWhiteSpace(value)) return false;
        var parts = value.Trim().Split('.');
        if (parts.Length != 4) return false;
        foreach (var part in parts)
        {
            if (part.Length == 0 || part.Length > 3) return false;
            for (var i = 0; i < part.Length; i++)
            {
                if (part[i] < '0' || part[i] > '9') return false;
            }
            if (part.Length > 1 && part[0] == '0') return false;
            if (!int.TryParse(part, NumberStyles.None, CultureInfo.InvariantCulture, out var octet) || octet < 0 || octet > 255)
            {
                return false;
            }
        }
        return true;
    }

    public static bool CanProbeGatewayDns(NetworkEnvironmentSnapshot? env)
    {
        if (env is null) return false;
        var isWiredOrWifi = string.Equals(env.TransportType, "ethernet", StringComparison.OrdinalIgnoreCase)
            || string.Equals(env.TransportType, "wifi", StringComparison.OrdinalIgnoreCase);
        return isWiredOrWifi && IsValidIpv4Literal(env.GatewayAddress);
    }

    public static XRayLocalEnvironmentDisplay BuildLocalEnvironmentDisplay(NetworkEnvironmentSnapshot? env)
    {
        var snapshot = env ?? NetworkEnvironmentSnapshot.Unknown;
        var transportLabel = DiagnosticFlowLogic.TransportLabel(snapshot.TransportType);
        var localIpText = string.IsNullOrWhiteSpace(snapshot.LocalIp) ? "—" : snapshot.LocalIp!;
        var gatewayIpText = string.IsNullOrWhiteSpace(snapshot.GatewayAddress) ? "—" : snapshot.GatewayAddress!;
        var meteredText = snapshot.IsMetered ? Strings.Tr("Limitada") : Strings.Tr("Sem limite informado");
        var canProbe = CanProbeGatewayDns(snapshot);

        string? notice = null;
        if (!canProbe)
        {
            notice = string.Equals(snapshot.TransportType, "ethernet", StringComparison.OrdinalIgnoreCase)
                || string.Equals(snapshot.TransportType, "wifi", StringComparison.OrdinalIgnoreCase)
                ? Strings.Tr("Sem gateway IPv4 válido informado pelo Windows. A sonda DNS local fica não observável.")
                : Strings.Tr("A sonda local até o gateway só roda em cabo ou Wi-Fi com gateway IPv4 válido.");
        }

        return new XRayLocalEnvironmentDisplay(
            TransportLabel: transportLabel,
            LocalIpText: localIpText,
            GatewayIpText: gatewayIpText,
            MeteredText: meteredText,
            CanProbeGateway: canProbe,
            PreCheckNotice: notice);
    }

    public static XRayOutcomeStatus ParseOutcomeStatus(string? rawStatus) => (rawStatus ?? string.Empty).Trim().ToUpperInvariant() switch
    {
        "COMPLETED" => XRayOutcomeStatus.Completed,
        "NO_RESPONSE" => XRayOutcomeStatus.NoResponse,
        "INSUFFICIENT_SAMPLES" => XRayOutcomeStatus.Inconclusive,
        _ => XRayOutcomeStatus.Unobservable,
    };

    public static XRayStatusTone ToneForStatus(XRayOutcomeStatus status) => status switch
    {
        XRayOutcomeStatus.Completed => XRayStatusTone.Ok,
        XRayOutcomeStatus.NoResponse => XRayStatusTone.Warn,
        XRayOutcomeStatus.Inconclusive => XRayStatusTone.Neutral,
        _ => XRayStatusTone.Neutral,
    };

    public static string FormatProtocolLabel(string? protocol)
    {
        var raw = (protocol ?? string.Empty).Trim();
        if (string.IsNullOrEmpty(raw)) return "—";
        return raw.ToUpperInvariant() switch
        {
            "UDP_STEAM_A2S" => Strings.Tr("UDP (Steam A2S)"),
            "TCP_CONNECT" => Strings.Tr("TCP Connect"),
            "UDP_DNS_LOCAL" => Strings.Tr("UDP (DNS local · porta 53)"),
            "UDP_GAMELIFT" or "UDP_BEACON" => Strings.Tr("UDP (GameLift)"),
            _ => raw,
        };
    }

    public static bool IsTcpFallbackProtocol(string? protocol) =>
        !string.IsNullOrWhiteSpace(protocol) && protocol.Contains("TCP", StringComparison.OrdinalIgnoreCase);

    public static string FormatIpKind(string? kind) => (kind ?? string.Empty).Trim().ToUpperInvariant() switch
    {
        "IPV4" => "IPv4",
        "IPV6" => "IPv6",
        _ => kind?.Trim() ?? string.Empty,
    };

    public static string FormatIpAddress(ResolvedIpAddress ip)
    {
        var kind = FormatIpKind(ip.Kind);
        return string.IsNullOrEmpty(kind) ? ip.Address : $"{ip.Address} ({kind})";
    }

    public static string FormatStageText(string? tab, string? stage)
    {
        return (stage ?? string.Empty).Trim().ToLowerInvariant() switch
        {
            "resolving_dns" => Strings.Tr("Resolvendo endereço (DNS)…"),
            "probing_udp_a2s" => Strings.Tr("Sondando servidor via UDP (Steam A2S)…"),
            "probing_tcp_connect" => Strings.Tr("Sem resposta UDP; testando conexão TCP…"),
            "probing_gateway_dns" => Strings.Tr("Sondando gateway IPv4 via DNS (UDP/53)…"),
            "selecting_region" => Strings.Tr("Procurando região de referência mais próxima…"),
            "probing_gamelift" => Strings.Tr("Medindo rota até a região selecionada…"),
            _ => string.Equals(tab, "server", StringComparison.OrdinalIgnoreCase)
                ? Strings.Tr("Medindo servidor…")
                : string.Equals(tab, "local", StringComparison.OrdinalIgnoreCase)
                    ? Strings.Tr("Lendo rede local…")
                    : Strings.Tr("Medindo rota na internet…"),
        };
    }

    public static IReadOnlyList<XRayRegionChoice> BuildRegionChoices(EngineCatalogSnapshot? catalog)
    {
        var list = new List<XRayRegionChoice>
        {
            new(ClosestRegionId, Strings.Tr("Mais próxima (automático)")),
        };

        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { ClosestRegionId };
        if (catalog is { Regions.Count: > 0 })
        {
            foreach (var region in catalog.Regions.OrderBy(r => r.Label, StringComparer.CurrentCultureIgnoreCase))
            {
                if (!string.IsNullOrWhiteSpace(region.Id) && seen.Add(region.Id))
                {
                    list.Add(new XRayRegionChoice(region.Id, region.Label));
                }
            }
        }
        else
        {
            foreach (var region in RegionCatalog.All.OrderBy(r => r.Name, StringComparer.CurrentCultureIgnoreCase))
            {
                if (seen.Add(region.Id))
                {
                    list.Add(new XRayRegionChoice(region.Id, $"{region.Name} · {region.Id}"));
                }
            }
        }

        return list;
    }

    public static IReadOnlyList<XRayInternetRegionBar> BuildInternetComparisonBars(
        IReadOnlyDictionary<string, DiagnosticsResult>? resultsByRegion,
        string? latestRegionId)
    {
        if (resultsByRegion is null || resultsByRegion.Count == 0)
        {
            return Array.Empty<XRayInternetRegionBar>();
        }

        var completedMax = resultsByRegion.Values
            .Select(r => r.Reading.P50Ms)
            .Where(ms => ms is { } v && double.IsFinite(v) && v > 0)
            .Select(ms => ms!.Value)
            .DefaultIfEmpty(0)
            .Max();

        return resultsByRegion.Values
            .Where(r => !string.IsNullOrWhiteSpace(r.RegionId))
            .OrderBy(r => r.Reading.P50Ms ?? double.MaxValue)
            .ThenBy(r => r.RegionLabel ?? r.RegionId, StringComparer.CurrentCultureIgnoreCase)
            .Select(r =>
            {
                var status = ParseOutcomeStatus(r.Reading.Status);
                var p50 = status == XRayOutcomeStatus.Completed ? r.Reading.P50Ms : null;
                var ratio = p50 is { } ms && completedMax > 0
                    ? Math.Clamp(ms / completedMax, 0.08, 1.0)
                    : 0.0;
                var regionId = r.RegionId!;
                var label = !string.IsNullOrWhiteSpace(r.RegionLabel)
                    ? r.RegionLabel!
                    : RegionCatalog.Find(regionId)?.Name ?? regionId;
                return new XRayInternetRegionBar(
                    RegionId: regionId,
                    RegionLabel: label,
                    P50Ms: p50,
                    FillRatio: ratio,
                    Status: status,
                    IsLatest: string.Equals(regionId, latestRegionId, StringComparison.OrdinalIgnoreCase));
            })
            .ToArray();
    }

    public static XRayInternetResultPresentation BuildInternetResult(
        DiagnosticsResult result,
        IReadOnlyDictionary<string, DiagnosticsResult>? sessionResults = null,
        IReadOnlyList<double>? liveSamples = null)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var reading = result.Reading;
        var status = ParseOutcomeStatus(reading.Status);
        var tone = ToneForStatus(status);
        var regionId = result.RegionId ?? string.Empty;
        var regionLabel = !string.IsNullOrWhiteSpace(result.RegionLabel)
            ? result.RegionLabel!
            : RegionCatalog.Find(regionId)?.Name ?? (string.IsNullOrWhiteSpace(regionId) ? Strings.Tr("Região de referência") : regionId);
        var protocolLabel = FormatProtocolLabel(reading.Protocol);
        var transportLabel = DiagnosticFlowLogic.TransportLabel(result.ObservedTransport);
        var responseCountText = FormatResponseCounts(reading);

        var (headline, subtitle) = status switch
        {
            XRayOutcomeStatus.Completed => (
                Strings.Format("MEDIANA ATÉ {0}", regionLabel.ToUpper(culture)),
                Strings.Format("Leitura concluída até {0}. Sem nota nem veredito de partida.", regionLabel)),
            XRayOutcomeStatus.NoResponse => (
                Strings.Tr("SEM RESPOSTA DA REGIÃO"),
                Strings.Format("Nenhuma resposta UDP válida chegou de {0}.", regionLabel)),
            XRayOutcomeStatus.Inconclusive => (
                Strings.Tr("— INCONCLUSIVO"),
                Strings.Tr("Faltaram respostas válidas para resumir a latência até esta região.")),
            _ => (
                Strings.Tr("NÃO OBSERVÁVEL"),
                Strings.Tr("Não foi possível medir a rota até esta região agora.")),
        };

        var metrics = status == XRayOutcomeStatus.Completed
            ? BuildReadingMetrics(reading, includeLoss: true, culture)
            : Array.Empty<XRayMetricItem>();

        var bars = BuildInternetComparisonBars(sessionResults, regionId);
        var series = status == XRayOutcomeStatus.Completed && liveSamples is { Count: >= 2 }
            ? liveSamples.ToArray()
            : Array.Empty<double>();

        return new XRayInternetResultPresentation(
            Status: status,
            Tone: tone,
            Headline: headline,
            Subtitle: subtitle,
            ProtocolLabel: protocolLabel,
            RegionId: regionId,
            RegionLabel: regionLabel,
            ObservedTransportLabel: transportLabel,
            ResponseCountText: responseCountText,
            Metrics: metrics,
            ComparisonBars: bars,
            LiveSeries: series,
            Disclaimer: Strings.Tr("Leitura sem nota e sem veredito de ranked. Não mede velocidade em Mbps."),
            RoutePingMs: status == XRayOutcomeStatus.Completed ? reading.P50Ms : null);
    }

    public static XRayServerResultPresentation BuildServerResult(
        DiagnosticsResult result,
        IReadOnlyList<double>? liveSamples = null)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var reading = result.Reading;
        var status = ParseOutcomeStatus(reading.Status);
        var tone = ToneForStatus(status);
        var protocolLabel = FormatProtocolLabel(reading.Protocol);
        var isTcp = IsTcpFallbackProtocol(reading.Protocol);
        var transportLabel = DiagnosticFlowLogic.TransportLabel(result.ObservedTransport);
        var responseCountText = FormatResponseCounts(reading);
        var targetDisplay = !string.IsNullOrWhiteSpace(result.TargetKey)
            ? result.TargetKey!
            : !string.IsNullOrWhiteSpace(result.Host)
                ? (result.Port is { } p ? $"{result.Host}:{p}" : result.Host!)
                : "—";

        var usedIpText = result.UsedIp is { } used
            ? FormatIpAddress(used)
            : Strings.Tr("Nenhum IP respondeu");

        var resolvedLabels = result.ResolvedIps.Count > 0
            ? result.ResolvedIps.Select(FormatIpAddress).ToArray()
            : Array.Empty<string>();

        string headline;
        string subtitle;
        if (result.TcpAbortedAfter5Failures)
        {
            headline = Strings.Tr("SEM RESPOSTA");
            subtitle = Strings.Tr("As 5 primeiras tentativas TCP falharam sem resposta; o teste foi encerrado antes das 20 sondas.");
        }
        else
        {
            (headline, subtitle) = status switch
            {
                XRayOutcomeStatus.Completed => (
                    Strings.Tr("LEITURA DO SERVIDOR CONCLUÍDA"),
                    isTcp
                        ? Strings.Tr("O servidor respondeu apenas por conexão TCP.")
                        : Strings.Tr("O servidor respondeu via UDP (Steam A2S).")),
                XRayOutcomeStatus.NoResponse => (
                    Strings.Tr("SEM RESPOSTA"),
                    result.ResolvedIps.Count == 0
                        ? Strings.Tr("Nenhum endereço IP foi encontrado para este destino.")
                        : Strings.Tr("O servidor não respondeu às tentativas UDP nem TCP.")),
                XRayOutcomeStatus.Inconclusive => (
                    Strings.Tr("— INCONCLUSIVO"),
                    Strings.Tr("Faltaram respostas válidas para resumir o tempo de resposta deste servidor.")),
                _ => (
                    Strings.Tr("NÃO OBSERVÁVEL"),
                    result.ResolvedIps.Count == 0
                        ? Strings.Tr("Não foi possível resolver o endereço DNS deste servidor.")
                        : Strings.Tr("Não foi possível observar a resposta deste destino.")),
            };
        }

        var tcpNotice = isTcp
            ? Strings.Tr("Conexão TCP (fallback): mede abertura de porta, não mede a perda de pacotes do jogo.")
            : null;
        var abortedNotice = result.TcpAbortedAfter5Failures
            ? Strings.Tr("Corte automático após 5 falhas seguidas de conexão TCP.")
            : null;

        var metrics = status == XRayOutcomeStatus.Completed
            ? BuildReadingMetrics(reading, includeLoss: !isTcp, culture)
            : Array.Empty<XRayMetricItem>();

        var series = status == XRayOutcomeStatus.Completed && liveSamples is { Count: >= 2 }
            ? liveSamples.ToArray()
            : Array.Empty<double>();

        return new XRayServerResultPresentation(
            Status: status,
            Tone: tone,
            Headline: headline,
            Subtitle: subtitle,
            ProtocolLabel: protocolLabel,
            IsTcpFallback: isTcp,
            TcpFallbackNotice: tcpNotice,
            TcpAbortedAfter5Failures: result.TcpAbortedAfter5Failures,
            TcpAbortedNotice: abortedNotice,
            TargetDisplay: targetDisplay,
            UsedIpText: usedIpText,
            ResolvedIpLabels: resolvedLabels,
            ObservedTransportLabel: transportLabel,
            ResponseCountText: responseCountText,
            Metrics: metrics,
            LiveSeries: series,
            Disclaimer: Strings.Tr("Leitura direta até o destino informado. Sem nota, sem veredito e sem acusar roteador ou operadora."));
    }

    public static XRayLocalResultPresentation BuildLocalResult(
        DiagnosticsResult result,
        NetworkEnvironmentSnapshot env)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var reading = result.Reading;
        var status = ParseOutcomeStatus(reading.Status);
        var tone = ToneForStatus(status);
        var effectiveTransport = !string.IsNullOrWhiteSpace(result.ObservedTransport)
            && !string.Equals(result.ObservedTransport, "unknown", StringComparison.OrdinalIgnoreCase)
            ? result.ObservedTransport
            : env.TransportType;
        var transportLabel = DiagnosticFlowLogic.TransportLabel(effectiveTransport);
        var localIpText = string.IsNullOrWhiteSpace(env.LocalIp) ? "—" : env.LocalIp!;
        var gatewayIpText = string.IsNullOrWhiteSpace(env.GatewayAddress) ? "—" : env.GatewayAddress!;
        var protocolLabel = FormatProtocolLabel(reading.Protocol);
        var responseCountText = FormatResponseCounts(reading);

        var (headline, subtitle) = status switch
        {
            XRayOutcomeStatus.Completed => (
                Strings.Tr("LEITURA ATÉ O GATEWAY CONCLUÍDA"),
                Strings.Format("Medição via {0} até o gateway {1}.", transportLabel.ToLower(culture), gatewayIpText)),
            XRayOutcomeStatus.NoResponse => (
                Strings.Tr("SEM RESPOSTA DO GATEWAY"),
                Strings.Tr("O gateway não respondeu às consultas DNS (UDP/53). Isso não indica defeito do roteador.")),
            XRayOutcomeStatus.Inconclusive => (
                Strings.Tr("— INCONCLUSIVO"),
                Strings.Tr("Faltaram respostas do gateway para resumir a leitura local.")),
            _ => (
                Strings.Tr("NÃO OBSERVÁVEL"),
                Strings.Tr("Não há gateway IPv4 válido ou a conexão atual não permite leitura local.")),
        };

        var metrics = status == XRayOutcomeStatus.Completed
            ? BuildReadingMetrics(reading, includeLoss: true, culture)
            : Array.Empty<XRayMetricItem>();

        var reportLines = new List<string>
        {
            Strings.Tr("RAIO-X · MINHA REDE"),
            $"{Strings.Tr("CONEXÃO")}: {transportLabel}",
            $"{Strings.Tr("IP LOCAL")}: {localIpText}",
            $"{Strings.Tr("GATEWAY IPV4")}: {gatewayIpText}",
            $"{Strings.Tr("PROTOCOLO MEDIDO")}: {protocolLabel}",
            $"{Strings.Tr("RESULTADO")}: {headline}",
            $"{Strings.Tr("Respostas")}: {responseCountText}",
        };
        foreach (var metric in metrics)
        {
            var val = string.IsNullOrEmpty(metric.Unit) ? metric.Value : $"{metric.Value} {metric.Unit}";
            reportLines.Add($"{metric.Label}: {val}");
        }

        return new XRayLocalResultPresentation(
            Status: status,
            Tone: tone,
            Headline: headline,
            Subtitle: subtitle,
            ProtocolLabel: protocolLabel,
            ObservedTransportLabel: transportLabel,
            LocalIpText: localIpText,
            GatewayIpText: gatewayIpText,
            ResponseCountText: responseCountText,
            Metrics: metrics,
            Disclaimer: Strings.Tr("Leitura observacional entre este PC e o gateway via DNS (UDP/53). Não mede Wi-Fi, sinal, NAT ou rota até o jogo."),
            CopyReportText: string.Join(Environment.NewLine, reportLines));
    }

    public static string FormatHistoryEntrySummary(DiagnosticsHistoryEntry entry, CultureInfo culture)
    {
        var status = ParseOutcomeStatus(entry.Status);
        var protocol = FormatProtocolLabel(entry.Protocol);
        var transport = DiagnosticFlowLogic.TransportLabel(entry.ObservedTransport);
        var time = entry.CapturedAtEpochMs > 0
            ? DateTimeOffset.FromUnixTimeMilliseconds(entry.CapturedAtEpochMs).ToLocalTime().ToString("dd/MM HH:mm", culture)
            : "—";

        var metricPart = status == XRayOutcomeStatus.Completed && entry.P50Ms is { } p50
            ? $"{p50.ToString("0.#", culture)} ms"
            : status switch
            {
                XRayOutcomeStatus.NoResponse => Strings.Tr("Sem resposta"),
                XRayOutcomeStatus.Inconclusive => Strings.Tr("Inconclusivo"),
                _ => Strings.Tr("Não observável"),
            };

        return $"{metricPart} · {protocol} · {transport} · {time}";
    }

    public static string FormatDiagnosticsError(DiagnosticEngineException ex)
    {
        return ex.Code switch
        {
            "SESSION_ACTIVE" => Strings.Tr("Já existe uma medição em andamento. Cancele ou aguarde o fim dela para iniciar outra."),
            "INVALID_TARGET" => !string.IsNullOrWhiteSpace(ex.Message) ? ex.Message : Strings.Tr("Endereço ou porta inválidos."),
            "INVALID_REGION_CHOICE" => Strings.Tr("A região escolhida não é válida para esta medição."),
            "CANCELLED" => ex.Reason switch
            {
                "network_changed" => Strings.Tr("A conexão mudou no meio; a medição foi cancelada e a leitura parcial descartada."),
                "power_suspended" => Strings.Tr("O PC entrou em suspensão; a medição foi cancelada e a leitura parcial descartada."),
                _ => Strings.Tr("Medição cancelada. Nenhuma leitura parcial foi mantida."),
            },
            _ => EngineErrorFormatter.Format(ex, "O serviço local de medição não respondeu. Tente de novo."),
        };
    }

    private static string FormatResponseCounts(DiagnosticsReadingResult reading)
    {
        if (reading.PlannedCount <= 0)
        {
            return Strings.Format("{0} respostas válidas", reading.ValidCount);
        }
        return Strings.Format("{0} de {1} respostas chegaram", reading.ValidCount, reading.PlannedCount);
    }

    private static IReadOnlyList<XRayMetricItem> BuildReadingMetrics(
        DiagnosticsReadingResult reading,
        bool includeLoss,
        CultureInfo culture)
    {
        var items = new List<XRayMetricItem>();
        if (reading.P50Ms is { } p50)
        {
            items.Add(new XRayMetricItem(Strings.Tr("Mediana"), p50.ToString("0.#", culture), "ms"));
        }
        if (reading.P95Ms is { } p95)
        {
            items.Add(new XRayMetricItem("p95", p95.ToString("0.#", culture), "ms"));
        }
        if (reading.JitterMs is { } jitter)
        {
            items.Add(new XRayMetricItem(Strings.Tr("Jitter"), jitter.ToString("0.#", culture), "ms"));
        }
        if (includeLoss && reading.PacketLossPercentage is { } loss)
        {
            items.Add(new XRayMetricItem(Strings.Tr("Perda"), loss.ToString("0.#", culture), "%"));
        }
        if (reading.MinMs is { } min)
        {
            items.Add(new XRayMetricItem(Strings.Tr("Mín"), min.ToString("0.#", culture), "ms"));
        }
        if (reading.MaxMs is { } max)
        {
            items.Add(new XRayMetricItem(Strings.Tr("Máx"), max.ToString("0.#", culture), "ms"));
        }
        return items;
    }
}

/// <summary>
/// Controlador puro da tela Raio-X: coordena execução única, cancelamento, coleta de amostras ao vivo
/// emitidas pelo motor, alvos salvos e histórico DX-04.
/// </summary>
public sealed class XRayController
{
    private readonly IXRayEngine _engine;
    private readonly Dictionary<string, DiagnosticsResult> _internetResults = new(StringComparer.OrdinalIgnoreCase);
    private readonly List<double> _liveSamples = new();

    public XRayController(IXRayEngine engine) =>
        _engine = engine ?? throw new ArgumentNullException(nameof(engine));

    public XRayTab ActiveTab { get; private set; } = XRayTab.Internet;
    public bool IsRunning { get; private set; }
    public string? ActiveRunTab { get; private set; }
    public string? LastErrorMessage { get; private set; }
    public string? LastCancelReason { get; private set; }
    public bool LastErrorWasSessionActive { get; private set; }

    public IReadOnlyList<SavedDiagnosticsTarget> SavedTargets { get; private set; } = Array.Empty<SavedDiagnosticsTarget>();
    public IReadOnlyList<DiagnosticsHistoryEntry> History { get; private set; } = Array.Empty<DiagnosticsHistoryEntry>();
    public IReadOnlyDictionary<string, DiagnosticsResult> InternetResultsByRegion => _internetResults;
    public DiagnosticsResult? LastInternetResult { get; private set; }
    public DiagnosticsResult? LastServerResult { get; private set; }
    public DiagnosticsResult? LastLocalResult { get; private set; }
    public IReadOnlyList<double> LastServerLiveSeries { get; private set; } = Array.Empty<double>();
    public IReadOnlyList<double> LastInternetLiveSeries { get; private set; } = Array.Empty<double>();

    public bool TrySelectTab(XRayTab tab)
    {
        if (IsRunning) return false;
        ActiveTab = tab;
        return true;
    }

    public void RecordProgressSample(DiagnosticsProgress progress)
    {
        if (!IsRunning) return;
        if (!string.Equals(progress.Tab, ActiveRunTab, StringComparison.OrdinalIgnoreCase)) return;
        if (progress.LatestPingMs is { } ms && double.IsFinite(ms) && ms >= 0)
        {
            _liveSamples.Add(ms);
        }
    }

    public async Task LoadSavedDataAsync(CancellationToken cancellationToken = default)
    {
        var targetsTask = _engine.GetTargetsAsync(cancellationToken);
        var historyTask = _engine.GetHistoryAsync(cancellationToken);
        await Task.WhenAll(targetsTask, historyTask).ConfigureAwait(false);
        SavedTargets = targetsTask.Result;
        History = historyTask.Result;
    }

    public async Task<bool> StartInternetAsync(string regionId, CancellationToken cancellationToken = default)
    {
        if (IsRunning)
        {
            SetAlreadyRunningError();
            return false;
        }

        var normalizedRegion = string.IsNullOrWhiteSpace(regionId) ? XRayLogic.ClosestRegionId : regionId.Trim();
        BeginRun("internet");
        try
        {
            var result = await _engine.StartInternetAsync(normalizedRegion, _engine.CurrentEnvironment, cancellationToken).ConfigureAwait(false);
            LastInternetResult = result;
            if (!string.IsNullOrWhiteSpace(result.RegionId))
            {
                _internetResults[result.RegionId!] = result;
            }
            LastInternetLiveSeries = _liveSamples.ToArray();
            return true;
        }
        catch (DiagnosticEngineException ex)
        {
            HandleEngineException(ex);
            return false;
        }
        catch (OperationCanceledException)
        {
            LastCancelReason = "user_cancelled";
            LastErrorMessage = Strings.Tr("Medição cancelada. Nenhuma leitura parcial foi mantida.");
            return false;
        }
        finally
        {
            EndRun();
        }
    }

    public async Task<bool> StartServerAsync(string? rawHost, string? rawPort, CancellationToken cancellationToken = default)
    {
        if (IsRunning)
        {
            SetAlreadyRunningError();
            return false;
        }

        var validation = XRayLogic.ValidateServerInput(rawHost, rawPort);
        if (!validation.IsValid)
        {
            LastErrorWasSessionActive = false;
            LastCancelReason = null;
            LastErrorMessage = validation.ErrorMessage;
            return false;
        }

        BeginRun("server");
        try
        {
            var result = await _engine.StartServerAsync(validation.Host, validation.Port, _engine.CurrentEnvironment, cancellationToken).ConfigureAwait(false);
            LastServerResult = result;
            LastServerLiveSeries = _liveSamples.ToArray();
            try
            {
                History = await _engine.GetHistoryAsync(cancellationToken).ConfigureAwait(false);
            }
            catch
            {
                // Não descarta o resultado medido se a atualização da lista falhar.
            }
            return true;
        }
        catch (DiagnosticEngineException ex)
        {
            HandleEngineException(ex);
            return false;
        }
        catch (OperationCanceledException)
        {
            LastCancelReason = "user_cancelled";
            LastErrorMessage = Strings.Tr("Medição cancelada. Nenhuma leitura parcial foi mantida.");
            return false;
        }
        finally
        {
            EndRun();
        }
    }

    public async Task<bool> StartLocalAsync(CancellationToken cancellationToken = default)
    {
        if (IsRunning)
        {
            SetAlreadyRunningError();
            return false;
        }

        BeginRun("local");
        try
        {
            var env = _engine.CurrentEnvironment;
            var result = await _engine.StartLocalAsync(env, cancellationToken).ConfigureAwait(false);
            LastLocalResult = result;
            return true;
        }
        catch (DiagnosticEngineException ex)
        {
            HandleEngineException(ex);
            return false;
        }
        catch (OperationCanceledException)
        {
            LastCancelReason = "user_cancelled";
            LastErrorMessage = Strings.Tr("Medição cancelada. Nenhuma leitura parcial foi mantida.");
            return false;
        }
        finally
        {
            EndRun();
        }
    }

    public async Task<bool> SaveTargetAsync(string? rawHost, string? rawPort, string? label, CancellationToken cancellationToken = default)
    {
        var validation = XRayLogic.ValidateServerInput(rawHost, rawPort);
        if (!validation.IsValid)
        {
            LastErrorWasSessionActive = false;
            LastCancelReason = null;
            LastErrorMessage = validation.ErrorMessage;
            return false;
        }

        try
        {
            var cleanLabel = string.IsNullOrWhiteSpace(label) ? null : label.Trim();
            SavedTargets = await _engine.SaveTargetAsync(validation.Host, validation.Port, cleanLabel, cancellationToken).ConfigureAwait(false);
            LastErrorMessage = null;
            return true;
        }
        catch (DiagnosticEngineException ex)
        {
            LastErrorWasSessionActive = false;
            LastErrorMessage = XRayLogic.FormatDiagnosticsError(ex);
            return false;
        }
    }

    public async Task<bool> RemoveTargetAsync(string targetKey, CancellationToken cancellationToken = default)
    {
        if (string.IsNullOrWhiteSpace(targetKey)) return false;
        try
        {
            SavedTargets = await _engine.RemoveTargetAsync(targetKey, cancellationToken).ConfigureAwait(false);
            return true;
        }
        catch (DiagnosticEngineException ex)
        {
            LastErrorMessage = XRayLogic.FormatDiagnosticsError(ex);
            return false;
        }
    }

    public async Task<bool> ClearHistoryAsync(CancellationToken cancellationToken = default)
    {
        try
        {
            History = await _engine.ClearHistoryAsync(cancellationToken).ConfigureAwait(false);
            return true;
        }
        catch (DiagnosticEngineException ex)
        {
            LastErrorMessage = XRayLogic.FormatDiagnosticsError(ex);
            return false;
        }
    }

    public Task CancelAsync(string reason = "user_cancelled", CancellationToken cancellationToken = default) =>
        _engine.CancelAsync(reason, cancellationToken);

    private void BeginRun(string tab)
    {
        IsRunning = true;
        ActiveRunTab = tab;
        LastErrorMessage = null;
        LastCancelReason = null;
        LastErrorWasSessionActive = false;
        _liveSamples.Clear();
    }

    private void EndRun()
    {
        IsRunning = false;
        ActiveRunTab = null;
        _liveSamples.Clear();
    }

    private void SetAlreadyRunningError()
    {
        LastErrorWasSessionActive = true;
        LastCancelReason = null;
        LastErrorMessage = Strings.Tr("Já existe uma medição em andamento. Cancele ou aguarde o fim dela para iniciar outra.");
    }

    private void HandleEngineException(DiagnosticEngineException ex)
    {
        LastErrorWasSessionActive = string.Equals(ex.Code, "SESSION_ACTIVE", StringComparison.Ordinal);
        LastCancelReason = string.Equals(ex.Code, "CANCELLED", StringComparison.Ordinal) ? (ex.Reason ?? "user_cancelled") : null;
        LastErrorMessage = XRayLogic.FormatDiagnosticsError(ex);
    }
}
