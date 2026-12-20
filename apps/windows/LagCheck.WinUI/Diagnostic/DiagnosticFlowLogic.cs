using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.Diagnostic;

public enum DiagnosticCheckMode
{
    Complete,
    Quick,
}

public enum DiagnosticFlowStep
{
    Idle,
    Confirming,
    ConsentRequired,
    SelectingRegion,
    Testing,
    ResultComplete,
    ResultQuick,
    ResultInconclusive,
    TechnicalDetails,
    Sharing,
    Interrupted,
}

public enum DiagnosticStepState
{
    Pending,
    Active,
    Completed,
}

public enum DiagnosticInterruptionKind
{
    None,
    UserCancelled,
    NetworkChanged,
    PowerSuspended,
    RegionChanged,
}

public sealed record DiagnosticStartRequest(
    string? GameId,
    string? GameTitle,
    bool AutoStart = true,
    DiagnosticCheckMode? InitialMode = null,
    string? RegionChoice = null,
    bool RememberChoice = false,
    bool ConsentGiven = false,
    bool OpenRegionPickerFirst = false,
    RegionDecision? InitialDecision = null,
    bool ReturnToConfirmOnPickerBack = false,
    string? DuelChallengeUri = null);

public sealed record DiagnosticProgressStep(
    string Key,
    string Label,
    string? Detail,
    DiagnosticStepState State);

public sealed record DiagnosticProgressPresentation(
    string ModeLabel,
    string ModeDurationHint,
    string PhaseTitle,
    string ContextLine,
    double Ratio,
    double? LivePingMs,
    double? LiveJitterMs,
    double? LiveLoadDeltaMs,
    IReadOnlyList<DiagnosticProgressStep> Steps,
    string? RegionId,
    string? RegionLabel);

public sealed record DiagnosticMetricDisplay(
    string Label,
    string Value,
    string Unit);

public sealed record DiagnosticResultFindingItem(
    string Severity,
    string Label,
    string? Detail = null);

public sealed record DiagnosticCompleteResultPresentation(
    string Status,
    VerdictTone Tone,
    string VerdictHeadline,
    string Subtitle,
    string PrimaryWeight,
    bool IsInconclusive,
    bool IsEstimate,
    int? Score,
    IReadOnlyList<DiagnosticMetricDisplay> Metrics,
    string? ResponseCountText,
    string? InconclusiveReasonText,
    IReadOnlyList<DiagnosticResultFindingItem> Findings,
    IReadOnlyList<string> Recommendations,
    IReadOnlyList<string> WhatItProves,
    IReadOnlyList<string> WhatItDoesNotProve,
    string? RouteRegionId,
    string? RouteRegionLabel,
    double? RoutePingMs,
    bool RegionIsGameScope,
    string ContextLine,
    bool CanPlayGame,
    bool PrimaryActionIsPlay,
    string ShareText,
    IReadOnlyList<double> LatencySeries,
    bool CanShare = false);

public sealed record DiagnosticQuickResultPresentation(
    bool Sufficient,
    bool TimedOut,
    bool IsEstimate,
    string Title,
    string Subtitle,
    IReadOnlyList<DiagnosticMetricDisplay> Metrics,
    string ResponseCountText,
    string? WifiSummaryText,
    IReadOnlyList<string> Notes,
    IReadOnlyList<string> WhatItProves,
    IReadOnlyList<string> WhatItDoesNotProve,
    string? RouteRegionId,
    string? RouteRegionLabel,
    double? RoutePingMs,
    string ContextLine)
{
    public bool HasScore => false;
    public bool RecordsHistory => false;
}

public sealed record DiagnosticDetailsPresentation(
    string Title,
    string ContextSubtitle,
    bool IsEstimate,
    IReadOnlyList<(string Key, string Value)> MetricRows,
    IReadOnlyList<(string Key, string Value)> RouteRows,
    IReadOnlyList<double> RestSeries,
    IReadOnlyList<double> LoadSeries,
    IReadOnlyList<DiagnosticResultFindingItem> Findings,
    IReadOnlyList<string> Recommendations,
    string CopyText);

public interface IDiagnosticFlowEngine
{
    NetworkEnvironmentSnapshot CurrentEnvironment { get; }
    Task<EngineSettings> GetSettingsAsync(CancellationToken cancellationToken = default);
    Task<RegionDecision> DecideRegionAsync(string? gameId, CancellationToken cancellationToken = default);
    Task<RegionRememberResult> RememberRegionAsync(string gameId, string choiceId, CancellationToken cancellationToken = default);
    Task<DiagnosticResult> StartCompleteAsync(
        string? gameId,
        string? gameTitle,
        string? regionChoice,
        bool rememberChoice,
        bool consentGiven,
        NetworkEnvironmentSnapshot? environmentOverride,
        CancellationToken cancellationToken = default);
    Task<QuickCheckResult> StartQuickAsync(
        string? gameId,
        string? gameTitle,
        string? regionChoice,
        bool rememberChoice,
        NetworkEnvironmentSnapshot? environmentOverride,
        CancellationToken cancellationToken = default);
    Task CancelAsync(string reason, CancellationToken cancellationToken = default);
}

public sealed class EngineClientFlowAdapter : IDiagnosticFlowEngine
{
    private readonly DiagnosticEngineClient _client;

    public EngineClientFlowAdapter(DiagnosticEngineClient client) =>
        _client = client ?? throw new ArgumentNullException(nameof(client));

    public NetworkEnvironmentSnapshot CurrentEnvironment => _client.EnvironmentMonitor.Current;

    public Task<EngineSettings> GetSettingsAsync(CancellationToken cancellationToken = default) =>
        _client.GetSettingsAsync(cancellationToken);

    public Task<RegionDecision> DecideRegionAsync(string? gameId, CancellationToken cancellationToken = default) =>
        _client.DecideRegionAsync(gameId, cancellationToken);

    public Task<RegionRememberResult> RememberRegionAsync(string gameId, string choiceId, CancellationToken cancellationToken = default) =>
        _client.RememberRegionAsync(gameId, choiceId, cancellationToken);

    public Task<DiagnosticResult> StartCompleteAsync(
        string? gameId,
        string? gameTitle,
        string? regionChoice,
        bool rememberChoice,
        bool consentGiven,
        NetworkEnvironmentSnapshot? environmentOverride,
        CancellationToken cancellationToken = default) =>
        _client.StartCompleteAsync(gameId, gameTitle, regionChoice, rememberChoice, consentGiven, environmentOverride, cancellationToken);

    public Task<QuickCheckResult> StartQuickAsync(
        string? gameId,
        string? gameTitle,
        string? regionChoice,
        bool rememberChoice,
        NetworkEnvironmentSnapshot? environmentOverride,
        CancellationToken cancellationToken = default) =>
        _client.StartQuickAsync(gameId, gameTitle, regionChoice, rememberChoice, environmentOverride, cancellationToken);

    public Task CancelAsync(string reason, CancellationToken cancellationToken = default) =>
        _client.CancelAsync(reason, cancellationToken);
}

public static class DiagnosticFlowLogic
{
    public static bool IsGenericGameId(string? gameId) =>
        string.IsNullOrWhiteSpace(gameId)
        || string.Equals(gameId.Trim(), "generic-gaming", StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId.Trim(), "general", StringComparison.OrdinalIgnoreCase);

    public static DiagnosticCheckMode ParseMode(string? rawMode) =>
        string.Equals(rawMode?.Trim(), "quick", StringComparison.OrdinalIgnoreCase)
            ? DiagnosticCheckMode.Quick
            : DiagnosticCheckMode.Complete;

    public static string ToWireMode(DiagnosticCheckMode mode) =>
        mode == DiagnosticCheckMode.Quick ? "quick" : "complete";

    public static bool ShouldRecordHistory(DiagnosticCheckMode mode) =>
        mode == DiagnosticCheckMode.Complete;

    public static bool IsInconclusive(DiagnosticResult result) =>
        result is null
        || string.Equals(result.Status, "inconclusive", StringComparison.OrdinalIgnoreCase)
        || string.Equals(result.Verdict, "inconclusive", StringComparison.OrdinalIgnoreCase)
        || result.PingMs is null;

    public static bool CanShowScore(DiagnosticResult result) =>
        !IsInconclusive(result) && result.Score is not null;

    public static bool CanShowScore(QuickCheckResult _) => false;

    public static string TransportLabel(string? transportType) => (transportType ?? "unknown").ToLowerInvariant() switch
    {
        "ethernet" => Strings.Tr("Cabo"),
        "wifi" => Strings.Tr("Wi-Fi"),
        "cellular" => Strings.Tr("Rede móvel"),
        _ => Strings.Tr("Desconhecida"),
    };

    public static string ConnectionSubtitle(bool isInstalled, bool hasGame, string? transportType, bool isEstimate)
    {
        var conn = (transportType ?? "unknown").ToLowerInvariant() switch
        {
            "ethernet" => Strings.Tr("conectado por cabo"),
            "wifi" => Strings.Tr("conectado por Wi-Fi"),
            "cellular" => Strings.Tr("conectado por rede móvel"),
            _ => Strings.Tr("conexão desconhecida"),
        };

        var main = !hasGame
            ? Strings.Format("Teste geral · {0}", conn)
            : isInstalled
                ? Strings.Format("Instalado neste PC · {0}", conn)
                : Strings.Format("No catálogo · {0}", conn);

        return isEstimate ? $"{main} · {Strings.Tr("Estimativa")}" : main;
    }

    public static string? FindRegionLabel(RegionDecision? decision, string? regionId)
    {
        if (string.IsNullOrWhiteSpace(regionId)) return null;
        if (decision is not null)
        {
            foreach (var group in decision.Groups)
            {
                foreach (var option in group.Regions)
                {
                    if (string.Equals(option.Id, regionId, StringComparison.OrdinalIgnoreCase))
                    {
                        return option.Label;
                    }
                }
            }
        }
        return RegionCatalog.Find(regionId)?.Name ?? regionId;
    }

    public static string ServerSummaryText(RegionDecision? decision, string? selectedRegionId)
    {
        if (!string.IsNullOrWhiteSpace(selectedRegionId))
        {
            return FindRegionLabel(decision, selectedRegionId) ?? selectedRegionId;
        }
        if (decision is null)
        {
            return Strings.Tr("Automático");
        }
        if (decision.Ask)
        {
            return Strings.Tr("Escolher servidor");
        }

        // Com mais de uma região confirmada o motor mede todas e escolhe a mais próxima:
        // nomear a primeira da lista mostraria um servidor que não vai ser o usado.
        if (decision.Source == "confirmed" && decision.RegionIds.Count > 1)
        {
            return Strings.Tr("Mais próximo · automático");
        }

        var firstId = decision.RegionIds.FirstOrDefault();
        var label = FindRegionLabel(decision, firstId);
        if (string.IsNullOrWhiteSpace(label))
        {
            return Strings.Tr("Automático");
        }

        return decision.Source switch
        {
            "confirmed" => Strings.Format("{0} · automático", label),
            "settings" => Strings.Format("{0} · fixo em Ajustes", label),
            "remembered" => Strings.Format("{0} · lembrado", label),
            "nearby" => Strings.Format("{0} · sugerido", label),
            _ => label,
        };
    }

    public static string? InitialSelectedRegion(RegionDecision? decision, string? explicitRegionChoice)
    {
        if (!string.IsNullOrWhiteSpace(explicitRegionChoice)
            && !string.Equals(explicitRegionChoice, "automatic", StringComparison.OrdinalIgnoreCase))
        {
            return explicitRegionChoice;
        }
        // Várias regiões confirmadas: qual será medida só se sabe no teste, então nada vem marcado.
        if (decision is { Ask: false, Source: "confirmed", RegionIds.Count: > 1 })
        {
            return null;
        }
        if (decision is { Ask: false, RegionIds.Count: > 0 })
        {
            return decision.RegionIds[0];
        }
        if (decision is { SuggestedOption: true, RegionIds.Count: > 0 })
        {
            return decision.RegionIds[0];
        }
        return null;
    }

    public static DiagnosticProgressPresentation BuildProgressPresentation(
        DiagnosticCheckMode mode,
        DiagnosticProgress progress,
        string gameTitle,
        NetworkEnvironmentSnapshot env,
        string? fallbackRegionLabel = null)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var effectiveTitle = string.IsNullOrWhiteSpace(gameTitle) ? Strings.Tr("Conexão geral") : gameTitle;
        var regionLabel = !string.IsNullOrWhiteSpace(progress.RegionLabel)
            ? progress.RegionLabel
            : !string.IsNullOrWhiteSpace(progress.RegionId)
                ? RegionCatalog.Find(progress.RegionId)?.Name ?? progress.RegionId
                : fallbackRegionLabel;

        var transport = TransportLabel(env.TransportType);
        var contextParts = new List<string> { effectiveTitle, transport };
        if (!string.IsNullOrWhiteSpace(regionLabel)) contextParts.Add(regionLabel!);
        var contextLine = string.Join(" · ", contextParts);

        var isWifi = string.Equals(env.TransportType, "wifi", StringComparison.OrdinalIgnoreCase);

        if (mode == DiagnosticCheckMode.Quick)
        {
            var stage = (progress.Stage ?? progress.Phase ?? "regional").ToLowerInvariant();
            var includeWifi = isWifi || stage == "wifi" || progress.WifiReading is not null;
            var activeIdx = stage switch
            {
                "regional" => 0,
                "wifi" => 1,
                "route" => includeWifi ? 2 : 1,
                _ => 0,
            };

            var steps = new List<DiagnosticProgressStep>();
            steps.Add(new DiagnosticProgressStep(
                "regional",
                Strings.Tr("Rota de referência"),
                regionLabel,
                activeIdx > 0 ? DiagnosticStepState.Completed : DiagnosticStepState.Active));

            if (includeWifi)
            {
                var wifiDetail = progress.WifiReading is { } wr && wr.Count > 0
                    ? string.Format(culture, "{0:0} ms", wr.Typical)
                    : null;
                steps.Add(new DiagnosticProgressStep(
                    "wifi",
                    Strings.Tr("Wi-Fi local"),
                    wifiDetail,
                    activeIdx > 1 ? DiagnosticStepState.Completed : activeIdx == 1 ? DiagnosticStepState.Active : DiagnosticStepState.Pending));
            }

            var routeIdx = includeWifi ? 2 : 1;
            steps.Add(new DiagnosticProgressStep(
                "route",
                Strings.Tr("Rota em repouso"),
                null,
                activeIdx > routeIdx ? DiagnosticStepState.Completed : activeIdx == routeIdx ? DiagnosticStepState.Active : DiagnosticStepState.Pending));

            var phaseTitle = stage switch
            {
                "regional" => Strings.Tr("ESCOLHENDO ROTA"),
                "wifi" => Strings.Tr("WI-FI LOCAL"),
                "route" => Strings.Tr("MEDINDO A ROTA"),
                _ => Strings.Tr("MEDINDO"),
            };

            return new DiagnosticProgressPresentation(
                ModeLabel: Strings.Tr("TESTE RÁPIDO"),
                ModeDurationHint: Strings.Tr("20 s"),
                PhaseTitle: phaseTitle,
                ContextLine: contextLine,
                Ratio: Math.Clamp(progress.Ratio, 0.0, 1.0),
                LivePingMs: progress.LatestPingMs,
                LiveJitterMs: null,
                LiveLoadDeltaMs: null,
                Steps: steps,
                RegionId: progress.RegionId,
                RegionLabel: regionLabel);
        }

        var phase = (progress.Phase ?? "preread").ToLowerInvariant();
        var includeLocal = isWifi || phase == "local" || progress.LocalReading is not null;
        var currentStep = phase switch
        {
            "preread" => 0,
            "local" => 1,
            "rest" => includeLocal ? 2 : 1,
            "load" => includeLocal ? 3 : 2,
            _ => 0,
        };

        var completeSteps = new List<DiagnosticProgressStep>
        {
            new(
                "preread",
                Strings.Tr("Rota de referência"),
                regionLabel,
                currentStep > 0 ? DiagnosticStepState.Completed : DiagnosticStepState.Active),
        };

        if (includeLocal)
        {
            var localDetail = progress.LocalReading is { } lr && lr.Count > 0
                ? string.Format(culture, "{0:0} ms", lr.Typical)
                : null;
            completeSteps.Add(new DiagnosticProgressStep(
                "local",
                Strings.Tr("Rede local · Wi-Fi"),
                localDetail,
                currentStep > 1 ? DiagnosticStepState.Completed : currentStep == 1 ? DiagnosticStepState.Active : DiagnosticStepState.Pending));
        }

        var restIdx = includeLocal ? 2 : 1;
        var restDetail = progress.RestBaseline is { } baseline
            ? string.Format(culture, Strings.Tr("Parado: {0:0} ms"), baseline.P50Ms)
            : null;
        completeSteps.Add(new DiagnosticProgressStep(
            "rest",
            Strings.Tr("Rede parada"),
            restDetail,
            currentStep > restIdx ? DiagnosticStepState.Completed : currentStep == restIdx ? DiagnosticStepState.Active : DiagnosticStepState.Pending));

        var loadIdx = restIdx + 1;
        var loadDetail = currentStep == loadIdx
            ? (progress.LiveLoadDeltaMs is { } delta
                ? string.Format(culture, delta >= 0 ? "+{0:0} ms" : "{0:0} ms", delta)
                : Strings.Tr("Baixando para ver se o ping sobe"))
            : null;
        completeSteps.Add(new DiagnosticProgressStep(
            "load",
            Strings.Tr("Rede ocupada"),
            loadDetail,
            currentStep == loadIdx ? DiagnosticStepState.Active : DiagnosticStepState.Pending));

        var completePhaseTitle = phase switch
        {
            "preread" => Strings.Tr("ESCOLHENDO ROTA"),
            "local" => Strings.Tr("REDE LOCAL"),
            "rest" => Strings.Tr("REDE PARADA"),
            "load" => Strings.Tr("REDE OCUPADA"),
            _ => Strings.Tr("MEDINDO"),
        };

        return new DiagnosticProgressPresentation(
            ModeLabel: Strings.Tr("TESTE COMPLETO"),
            ModeDurationHint: Strings.Tr("até 35 s"),
            PhaseTitle: completePhaseTitle,
            ContextLine: contextLine,
            Ratio: Math.Clamp(progress.Ratio, 0.0, 1.0),
            LivePingMs: progress.LatestPingMs,
            LiveJitterMs: progress.LiveJitterMs,
            LiveLoadDeltaMs: progress.LiveLoadDeltaMs,
            Steps: completeSteps,
            RegionId: progress.RegionId,
            RegionLabel: regionLabel);
    }

    public static DiagnosticCompleteResultPresentation BuildCompleteResult(
        DiagnosticResult result,
        bool isInstalled = false,
        bool isLaunchable = false)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var inconclusive = IsInconclusive(result);
        var tone = inconclusive ? VerdictTone.Unknown : Verdicts.ToneOf(result.Verdict);
        var gameName = !string.IsNullOrWhiteSpace(result.GameTitle)
            ? result.GameTitle!
            : Strings.Tr("Conexão geral");
        var regionLabel = !string.IsNullOrWhiteSpace(result.RegionLabel)
            ? result.RegionLabel!
            : RegionCatalog.Find(result.RegionId)?.Name ?? result.RegionId ?? Strings.Tr("Região de referência");
        var transport = TransportLabel(result.ObservedTransport);
        var platformTag = result.IsEstimate
            ? Strings.Tr("Estimativa")
            : (!string.IsNullOrWhiteSpace(result.EffectivePlatform) ? result.EffectivePlatform!.ToUpperInvariant() : "PC");
        var contextLine = $"{gameName} · {platformTag} · {regionLabel} · {transport}";

        var responseCountText = result.PlannedCount > 0
            ? Strings.Format("{0} de {1} respostas chegaram", result.ValidResponseCount, result.PlannedCount)
            : null;

        var findings = (result.Findings ?? Array.Empty<DiagnosticFinding>())
            .Select(f => new DiagnosticResultFindingItem(f.Severity, f.Label, f.Detail))
            .ToList();

        var proves = result.WhatItProves is { Count: > 0 }
            ? result.WhatItProves
            : new[]
            {
                inconclusive
                    ? Strings.Tr("Apenas quantas respostas UDP chegaram antes do encerramento.")
                    : Strings.Tr("Latência, jitter e perda até a região medida via UDP."),
            };
        var doesNotProve = result.WhatItDoesNotProve is { Count: > 0 }
            ? result.WhatItDoesNotProve
            : new[]
            {
                Strings.Tr("Não é o ping real do servidor da sua partida nem garante desempenho futuro."),
            };

        if (inconclusive)
        {
            var reasonText = FormatInconclusiveReason(result.InconclusiveReason ?? result.AbortReason, result.Subtitle);
            return new DiagnosticCompleteResultPresentation(
                Status: "inconclusive",
                Tone: VerdictTone.Unknown,
                VerdictHeadline: !string.IsNullOrWhiteSpace(result.Headline) ? result.Headline! : Strings.Tr("— INCONCLUSIVO"),
                Subtitle: reasonText,
                PrimaryWeight: result.PrimaryWeight ?? string.Empty,
                IsInconclusive: true,
                IsEstimate: result.IsEstimate,
                Score: null,
                Metrics: Array.Empty<DiagnosticMetricDisplay>(),
                ResponseCountText: responseCountText,
                InconclusiveReasonText: reasonText,
                Findings: findings,
                Recommendations: result.Recommendations ?? Array.Empty<string>(),
                WhatItProves: proves,
                WhatItDoesNotProve: doesNotProve,
                RouteRegionId: result.RegionId,
                RouteRegionLabel: regionLabel,
                RoutePingMs: null,
                RegionIsGameScope: result.RegionIsGameScope,
                ContextLine: contextLine,
                CanPlayGame: false,
                PrimaryActionIsPlay: false,
                ShareText: string.Empty,
                LatencySeries: Array.Empty<double>(),
                CanShare: false);
        }

        var ping = result.PingMs!.Value;
        var metrics = new[]
        {
            new DiagnosticMetricDisplay(Strings.Tr("Ping"), ping.ToString("0", culture), "ms"),
            new DiagnosticMetricDisplay(Strings.Tr("Jitter"), result.JitterMs is { } j ? j.ToString("0.#", culture) : "—", result.JitterMs.HasValue ? "ms" : string.Empty),
            new DiagnosticMetricDisplay(Strings.Tr("Perda"), result.PacketLossPercentage is { } l ? l.ToString("0.#", culture) : "—", result.PacketLossPercentage.HasValue ? "%" : string.Empty),
        };

        var headline = Verdicts.Headline(result.Verdict, result.Headline);
        var subtitle = !string.IsNullOrWhiteSpace(result.Subtitle)
            ? result.Subtitle!
            : Strings.Format("Rota medida até {0}.", regionLabel);
        var canPlay = isInstalled && isLaunchable;
        var primaryPlay = tone == VerdictTone.Ok && canPlay;

        var shareParts = new List<string> { $"{ping.ToString("0", culture)} ms" };
        if (result.JitterMs is { } jVal) shareParts.Add($"{Strings.Tr("JITTER").ToLower(culture)} {jVal.ToString("0.#", culture)} ms");
        if (result.PacketLossPercentage is { } lVal) shareParts.Add($"{Strings.Tr("PERDA").ToLower(culture)} {lVal.ToString("0.#", culture)}%");
        if (result.LoadMeasured && result.LoadDeltaMs is { } dVal) shareParts.Add($"{Strings.Tr("SOB CARGA").ToLower(culture)} {(dVal >= 0 ? "+" : "")}{dVal.ToString("0.#", culture)} ms");
        var shareText = $"{gameName}: {headline} — {string.Join(" · ", shareParts)} · {regionLabel} (Lagcheck)";

        return new DiagnosticCompleteResultPresentation(
            Status: "completed",
            Tone: tone,
            VerdictHeadline: headline,
            Subtitle: subtitle,
            PrimaryWeight: result.PrimaryWeight ?? string.Empty,
            IsInconclusive: false,
            IsEstimate: result.IsEstimate,
            Score: result.Score,
            Metrics: metrics,
            ResponseCountText: responseCountText,
            InconclusiveReasonText: null,
            Findings: findings,
            Recommendations: result.Recommendations ?? Array.Empty<string>(),
            WhatItProves: proves,
            WhatItDoesNotProve: doesNotProve,
            RouteRegionId: result.RegionId,
            RouteRegionLabel: regionLabel,
            RoutePingMs: ping,
            RegionIsGameScope: result.RegionIsGameScope,
            ContextLine: contextLine,
            CanPlayGame: canPlay,
            PrimaryActionIsPlay: primaryPlay,
            ShareText: shareText,
            LatencySeries: result.LatencySeries ?? Array.Empty<double>(),
            CanShare: true);
    }

    public static DiagnosticQuickResultPresentation BuildQuickResult(QuickCheckResult result)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var gameName = !string.IsNullOrWhiteSpace(result.GameTitle)
            ? result.GameTitle
            : Strings.Tr("Conexão geral");
        var regionLabel = !string.IsNullOrWhiteSpace(result.RegionLabel)
            ? result.RegionLabel!
            : RegionCatalog.Find(result.RegionId)?.Name ?? result.RegionId ?? Strings.Tr("Região de referência");
        var transport = TransportLabel(result.ObservedTransport);
        var platformTag = result.IsEstimate
            ? Strings.Tr("Estimativa")
            : (!string.IsNullOrWhiteSpace(result.EffectivePlatform) ? result.EffectivePlatform.ToUpperInvariant() : "PC");
        var contextLine = $"{gameName} · {platformTag} · {regionLabel} · {transport}";

        var sufficient = string.Equals(result.Status, "completed", StringComparison.OrdinalIgnoreCase)
            && result.RouteReading is { Sufficient: true, P50Ms: not null };

        var metrics = sufficient
            ? new[]
            {
                new DiagnosticMetricDisplay(Strings.Tr("Ping típico"), result.RouteReading!.P50Ms!.Value.ToString("0", culture), "ms"),
                new DiagnosticMetricDisplay(
                    Strings.Tr("Maior resposta"),
                    result.RouteReading.MaxMs is { } maxMs ? maxMs.ToString("0", culture) : "—",
                    result.RouteReading.MaxMs.HasValue ? "ms" : string.Empty),
            }
            : Array.Empty<DiagnosticMetricDisplay>();

        var responseCountText = result.RouteReading is { } rr && rr.PlannedCount > 0
            ? Strings.Format("{0} de {1} respostas chegaram", rr.ValidCount, rr.PlannedCount)
            : Strings.Format("{0} respostas válidas", result.ValidRouteResponseCount);

        string? wifiSummary = null;
        if (result.WifiReading is { } wifi)
        {
            wifiSummary = wifi.Sufficient && wifi.P50Ms is { } wp50
                ? Strings.Format("Wi-Fi local: {0:0} ms (máx {1:0} ms)", wp50, wifi.MaxMs ?? wp50)
                : Strings.Tr("Wi-Fi local: respostas insuficientes");
        }

        var notes = new List<string>
        {
            Strings.Tr("Leitura de 20 s, só com a rede parada"),
            Strings.Tr("Não entra no histórico e não dá veredito"),
        };
        if (result.TimedOut)
        {
            notes.Add(Strings.Tr("Encerrado no limite de 20 s."));
        }

        var proves = new List<string>
        {
            sufficient
                ? Strings.Format("O ping até {0} nestes 20 s, com a rede parada.", regionLabel)
                : Strings.Tr("Apenas quantas respostas UDP chegaram dentro de 20 s."),
        };

        var doesNotProve = new List<string>
        {
            Strings.Tr("Como fica com a rede ocupada, nem o servidor da partida."),
        };
        if (result.IsEstimate)
        {
            doesNotProve.Add(Strings.Tr("Para este jogo sem versão nativa de PC, é uma estimativa regional medida pelo computador."));
        }

        var title = sufficient ? Strings.Tr("LEITURA RÁPIDA") : Strings.Tr("NÃO FOI POSSÍVEL MEDIR");
        var subtitle = sufficient
            ? Strings.Format("Leitura em repouso até {0}.", regionLabel)
            : Strings.Tr("Faltaram respostas UDP válidas nos 20 s para resumir o ping.");

        return new DiagnosticQuickResultPresentation(
            Sufficient: sufficient,
            TimedOut: result.TimedOut,
            IsEstimate: result.IsEstimate,
            Title: title,
            Subtitle: subtitle,
            Metrics: metrics,
            ResponseCountText: responseCountText,
            WifiSummaryText: wifiSummary,
            Notes: notes,
            WhatItProves: proves,
            WhatItDoesNotProve: doesNotProve,
            RouteRegionId: result.RegionId,
            RouteRegionLabel: regionLabel,
            RoutePingMs: sufficient ? result.RouteReading!.P50Ms : null,
            ContextLine: contextLine);
    }

    public static DiagnosticDetailsPresentation BuildDetails(DiagnosticResult result)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var inconclusive = IsInconclusive(result);
        var gameName = !string.IsNullOrWhiteSpace(result.GameTitle) ? result.GameTitle! : Strings.Tr("Conexão geral");
        var timeLabel = result.CapturedAtEpochMs is { } ms && ms > 0
            ? DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("dd/MM, HH:mm", culture)
            : string.Empty;
        var contextSubtitle = string.IsNullOrEmpty(timeLabel) ? gameName : $"{gameName} · {timeLabel}";

        var metricRows = new List<(string Key, string Value)>();
        if (!inconclusive && result.PingMs is { } ping)
        {
            metricRows.Add((Strings.Tr("Ping típico"), $"{ping.ToString("0.#", culture)} ms"));
            if (result.P95Ms is { } p95) metricRows.Add((Strings.Tr("95% das respostas até"), $"{p95.ToString("0.#", culture)} ms"));
            if (result.P99Ms is { } p99) metricRows.Add((Strings.Tr("99% das respostas até"), $"{p99.ToString("0.#", culture)} ms"));
            if (result.WorstSpikeMs is { } spike) metricRows.Add((Strings.Tr("Maior pico"), $"{spike.ToString("0.#", culture)} ms"));
            if (result.JitterMs is { } jitter) metricRows.Add((Strings.Tr("Jitter"), $"{jitter.ToString("0.#", culture)} ms"));
            if (result.PacketLossPercentage is { } loss) metricRows.Add((Strings.Tr("Perda"), $"{loss.ToString("0.#", culture)}%"));
            if (result.OutOfOrderCount > 0)
            {
                metricRows.Add((Strings.Tr("Fora de ordem"), $"{result.OutOfOrderCount} ({result.OutOfOrderRatePercentage.ToString("0.#", culture)}%)"));
            }
            if (result.LoadMeasured && result.LoadDeltaMs is { } loadDelta)
            {
                metricRows.Add((Strings.Tr("Rede ocupada"), $"{(loadDelta >= 0 ? "+" : "")}{loadDelta.ToString("0.#", culture)} ms"));
            }
        }

        if (result.PlannedCount > 0)
        {
            metricRows.Add((Strings.Tr("Respostas"), Strings.Format("{0} de {1}", result.ValidResponseCount, result.PlannedCount)));
        }
        if (result.TimeoutCount > 0)
        {
            metricRows.Add((Strings.Tr("Sem resposta (timeout)"), result.TimeoutCount.ToString(culture)));
        }
        if (!inconclusive && result.Score is { } score)
        {
            metricRows.Add((Strings.Tr("Nota (0 a 100)"), score.ToString(culture)));
        }
        if (!string.IsNullOrWhiteSpace(result.PrimaryWeight))
        {
            metricRows.Add((Strings.Tr("Peso principal"), result.PrimaryWeight!));
        }
        if (result.SuitableUses is { Count: > 0 } uses && !inconclusive)
        {
            metricRows.Add((Strings.Tr("Usos adequados"), string.Join(", ", uses)));
        }

        var regionLabel = !string.IsNullOrWhiteSpace(result.RegionLabel)
            ? result.RegionLabel!
            : RegionCatalog.Find(result.RegionId)?.Name ?? result.RegionId ?? "—";
        var regionDisplay = !string.IsNullOrWhiteSpace(result.RegionId) && !regionLabel.Contains(result.RegionId!, StringComparison.OrdinalIgnoreCase)
            ? $"{regionLabel} · {result.RegionId}"
            : regionLabel;

        var routeRows = new List<(string Key, string Value)>
        {
            (result.RegionIsGameScope ? Strings.Tr("Região do jogo") : Strings.Tr("Região de referência"), regionDisplay),
            (Strings.Tr("Protocolo"), "UDP"),
            (Strings.Tr("Conexão"), TransportLabel(result.ObservedTransport)),
        };

        if (result.IsEstimate)
        {
            routeRows.Add((Strings.Tr("Tipo"), Strings.Tr("Estimativa regional medida pelo PC")));
        }

        if (result.RuleVersions is not null && result.RuleVersions.TryGetValue("readiness", out var ruleVersion) && !string.IsNullOrWhiteSpace(ruleVersion))
        {
            routeRows.Add((Strings.Tr("Versão da regra"), ruleVersion));
        }

        var series = result.LatencySeries ?? Array.Empty<double>();
        IReadOnlyList<double> restSeries;
        IReadOnlyList<double> loadSeries;
        if (!inconclusive && result.LoadMeasured && result.LoadStartIndex is { } split && split > 0 && split <= series.Count)
        {
            restSeries = series.Take(split).ToArray();
            loadSeries = series.Skip(split).ToArray();
        }
        else
        {
            restSeries = inconclusive ? Array.Empty<double>() : series;
            loadSeries = Array.Empty<double>();
        }

        var findings = (result.Findings ?? Array.Empty<DiagnosticFinding>())
            .Select(f => new DiagnosticResultFindingItem(f.Severity, f.Label, f.Detail))
            .ToList();

        var copyLines = new List<string> { contextSubtitle };
        foreach (var (k, v) in metricRows) copyLines.Add($"{k}: {v}");
        foreach (var (k, v) in routeRows) copyLines.Add($"{k}: {v}");

        return new DiagnosticDetailsPresentation(
            Title: Strings.Tr("DETALHES TÉCNICOS"),
            ContextSubtitle: contextSubtitle,
            IsEstimate: result.IsEstimate,
            MetricRows: metricRows,
            RouteRows: routeRows,
            RestSeries: restSeries,
            LoadSeries: loadSeries,
            Findings: findings,
            Recommendations: result.Recommendations ?? Array.Empty<string>(),
            CopyText: string.Join(Environment.NewLine, copyLines));
    }

    public static DiagnosticDetailsPresentation BuildDetails(EngineHistoryEntry entry)
    {
        var synthetic = new DiagnosticResult(
            SessionId: entry.SessionId,
            Status: string.Equals(entry.Verdict, "inconclusive", StringComparison.OrdinalIgnoreCase) ? "inconclusive" : "completed",
            Verdict: entry.Verdict,
            Score: entry.Score,
            PingMs: entry.PingMs,
            JitterMs: entry.JitterMs,
            PacketLossPercentage: entry.PacketLossPercentage,
            WorstSpikeMs: entry.WorstSpikeMs,
            LoadMeasured: entry.LoadMeasured,
            RegionId: entry.RegionId,
            ProfileId: entry.ProfileId,
            AbortReason: null,
            LatencySeries: Array.Empty<double>(),
            LoadDeltaMs: entry.LoadDeltaMs,
            LoadTier: null,
            GameId: entry.GameId,
            GameTitle: entry.GameTitle,
            Mode: "complete",
            Headline: entry.Headline,
            Subtitle: entry.Subtitle,
            PrimaryWeight: entry.PrimaryWeight,
            SuitableUses: Array.Empty<string>(),
            EffectivePlatform: entry.EffectivePlatform,
            IsEstimate: entry.IsEstimate,
            ObservedTransport: entry.ObservedTransport,
            RegionLabel: entry.RegionLabel,
            RegionSource: entry.RegionSource,
            RegionIsGameScope: false,
            PlannedCount: entry.PlannedCount ?? 0,
            ValidResponseCount: entry.ValidResponseCount ?? 0,
            TimeoutCount: 0,
            InvalidResponseCount: 0,
            P95Ms: entry.P95Ms,
            P99Ms: entry.P99Ms,
            OutOfOrderCount: 0,
            OutOfOrderRatePercentage: 0,
            SpikePattern: null,
            LoadTransfer: entry.LoadTransfer,
            BufferbloatGrade: entry.BufferbloatGrade,
            LoadStartIndex: null,
            Findings: entry.Findings,
            Recommendations: entry.Recommendations,
            PrimaryCause: null,
            InconclusiveReason: null,
            WhatItProves: Array.Empty<string>(),
            WhatItDoesNotProve: Array.Empty<string>(),
            RuleVersions: entry.RuleVersions,
            CapturedAtEpochMs: entry.CapturedAtEpochMs);
        return BuildDetails(synthetic);
    }

    public static string FormatInconclusiveReason(string? code, string? motorSubtitle)
    {
        if (!string.IsNullOrWhiteSpace(motorSubtitle)) return motorSubtitle!;
        return (code ?? string.Empty).ToUpperInvariant() switch
        {
            "FAILED_NO_BYTES" => Strings.Tr("O download sob carga não conseguiu transferir dados."),
            "INSUFFICIENT_TRANSFER" => Strings.Tr("A rede ocupada não teve respostas suficientes para avaliar."),
            "POOR_SAMPLE_QUALITY" => Strings.Tr("Muitas sondas ficaram sem resposta durante o teste."),
            "INSUFFICIENT_UDP_RESPONSES" => Strings.Tr("Faltaram respostas UDP suficientes para avaliar a rota."),
            _ => Strings.Tr("Não recebemos respostas suficientes para avaliar sua rota com segurança."),
        };
    }
}

/// <summary>
/// Controlador puro do fluxo de teste (Confirmar -> Consentimento 50 MB -> Servidor -> Testando -> Resultado/Detalhes).
/// Toda decisão vem do motor e dos sensores; nenhuma nota, limiar ou veredito é calculado aqui.
/// </summary>
public sealed class DiagnosticFlowController
{
    private readonly IDiagnosticFlowEngine _engine;
    private CancellationTokenSource? _preStartCts;
    private string? _pendingCancelReason;
    private int _runGeneration;

    public DiagnosticFlowController(IDiagnosticFlowEngine engine) =>
        _engine = engine ?? throw new ArgumentNullException(nameof(engine));

    public DiagnosticFlowStep Step { get; private set; } = DiagnosticFlowStep.Idle;
    public DiagnosticCheckMode Mode { get; private set; } = DiagnosticCheckMode.Complete;
    public string? GameId { get; private set; }
    public string? GameTitle { get; private set; }
    public RegionDecision? Decision { get; private set; }
    public string? SelectedRegionChoice { get; private set; }
    public bool RememberChoice { get; private set; }
    public bool ConsentGiven { get; private set; }
    public DiagnosticInterruptionKind LastInterruption { get; private set; } = DiagnosticInterruptionKind.None;
    public string? LastErrorMessage { get; private set; }
    public DiagnosticResult? LastCompleteResult { get; private set; }
    public QuickCheckResult? LastQuickResult { get; private set; }

    public void InitializeContext(string? gameId, string? gameTitle, DiagnosticCheckMode mode, RegionDecision? decision = null, string? regionChoice = null, bool consentGiven = false)
    {
        GameId = gameId;
        GameTitle = gameTitle;
        Mode = mode;
        Decision = decision;
        SelectedRegionChoice = regionChoice;
        ConsentGiven = consentGiven;
        LastInterruption = DiagnosticInterruptionKind.None;
        LastErrorMessage = null;
        _pendingCancelReason = null;
    }

    public async Task<RegionDecision?> LoadDecisionAndDefaultsAsync(string? gameId, string? gameTitle, bool loadDefaultMode = true, CancellationToken cancellationToken = default)
    {
        GameId = gameId;
        GameTitle = gameTitle;

        if (loadDefaultMode)
        {
            try
            {
                var settings = await _engine.GetSettingsAsync(cancellationToken).ConfigureAwait(false);
                Mode = DiagnosticFlowLogic.ParseMode(settings.DefaultCheckMode);
            }
            catch (OperationCanceledException) { throw; }
            catch
            {
                Mode = DiagnosticCheckMode.Complete;
            }
        }

        Decision = await _engine.DecideRegionAsync(gameId, cancellationToken).ConfigureAwait(false);
        return Decision;
    }

    public async Task<DiagnosticFlowStep> StartTestAsync(
        DiagnosticCheckMode mode,
        string? regionChoice,
        bool rememberChoice,
        bool consentGiven,
        CancellationToken cancellationToken = default)
    {
        var runGeneration = ++_runGeneration;
        Mode = mode;
        SelectedRegionChoice = regionChoice;
        RememberChoice = rememberChoice;
        ConsentGiven = consentGiven;
        LastInterruption = DiagnosticInterruptionKind.None;
        LastErrorMessage = null;
        _pendingCancelReason = null;

        using var preStartCts = CancellationTokenSource.CreateLinkedTokenSource(cancellationToken);
        _preStartCts = preStartCts;

        try
        {
            if (Decision is null)
            {
                try
                {
                    Decision = await _engine.DecideRegionAsync(GameId, preStartCts.Token).ConfigureAwait(false);
                }
                catch (OperationCanceledException)
                {
                    return HandleSupersededOrCancelled(runGeneration);
                }
                catch (DiagnosticEngineException ex)
                {
                    if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
                    LastErrorMessage = ex.Message;
                    Step = DiagnosticFlowStep.Interrupted;
                    return Step;
                }
                if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
            }

            if (Decision is { Ask: true } && string.IsNullOrWhiteSpace(regionChoice))
            {
                Step = DiagnosticFlowStep.SelectingRegion;
                return Step;
            }

            if (rememberChoice
                && !string.IsNullOrWhiteSpace(regionChoice)
                && !DiagnosticFlowLogic.IsGenericGameId(GameId))
            {
                try
                {
                    await _engine.RememberRegionAsync(GameId!, regionChoice!, preStartCts.Token).ConfigureAwait(false);
                }
                catch (OperationCanceledException)
                {
                    return HandleSupersededOrCancelled(runGeneration);
                }
                catch
                {
                    // Se falhar lembrar, ainda inicia o teste com regionChoice.
                }
                if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
            }

            if (_pendingCancelReason is not null || cancellationToken.IsCancellationRequested)
            {
                return HandleSupersededOrCancelled(runGeneration);
            }
        }
        finally
        {
            if (ReferenceEquals(_preStartCts, preStartCts))
            {
                _preStartCts = null;
            }
        }

        var env = _engine.CurrentEnvironment;
        Step = DiagnosticFlowStep.Testing;

        try
        {
            if (mode == DiagnosticCheckMode.Quick)
            {
                LastCompleteResult = null;
                var quick = await _engine.StartQuickAsync(
                    GameId,
                    GameTitle,
                    regionChoice,
                    rememberChoice: false,
                    environmentOverride: env,
                    cancellationToken: cancellationToken).ConfigureAwait(false);
                if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
                LastQuickResult = quick;
                Step = DiagnosticFlowStep.ResultQuick;
                return Step;
            }

            LastQuickResult = null;
            var complete = await _engine.StartCompleteAsync(
                GameId,
                GameTitle,
                regionChoice,
                rememberChoice: false,
                consentGiven: consentGiven,
                environmentOverride: env,
                cancellationToken: cancellationToken).ConfigureAwait(false);
            if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
            LastCompleteResult = complete;
            Step = DiagnosticFlowLogic.IsInconclusive(complete)
                ? DiagnosticFlowStep.ResultInconclusive
                : DiagnosticFlowStep.ResultComplete;
            return Step;
        }
        catch (OperationCanceledException)
        {
            return HandleSupersededOrCancelled(runGeneration);
        }
        catch (DiagnosticEngineException ex) when (ex.Code == "METERED_CONSENT_REQUIRED")
        {
            if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
            Step = DiagnosticFlowStep.ConsentRequired;
            return Step;
        }
        catch (DiagnosticEngineException ex) when (ex.Code == "CANCELLED")
        {
            if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
            LastInterruption = ex.Reason switch
            {
                "network_changed" => DiagnosticInterruptionKind.NetworkChanged,
                "power_suspended" => DiagnosticInterruptionKind.PowerSuspended,
                "region_changed" => DiagnosticInterruptionKind.RegionChanged,
                _ => DiagnosticInterruptionKind.UserCancelled,
            };
            Step = LastInterruption == DiagnosticInterruptionKind.RegionChanged
                ? DiagnosticFlowStep.SelectingRegion
                : DiagnosticFlowStep.Interrupted;
            return Step;
        }
        catch (DiagnosticEngineException ex)
        {
            if (runGeneration != _runGeneration) return HandleSupersededOrCancelled(runGeneration);
            LastErrorMessage = ex.Message;
            LastInterruption = DiagnosticInterruptionKind.None;
            Step = DiagnosticFlowStep.Interrupted;
            return Step;
        }
    }

    private DiagnosticFlowStep HandleSupersededOrCancelled(int runGeneration)
    {
        // Se uma nova corrida já começou após o cancelamento/troca, não altera o estado da corrida nova.
        if (runGeneration != _runGeneration && _pendingCancelReason is null)
        {
            return Step;
        }
        return ApplyCancelledPreStart();
    }

    private DiagnosticFlowStep ApplyCancelledPreStart()
    {
        if (string.Equals(_pendingCancelReason, "region_changed", StringComparison.Ordinal))
        {
            LastInterruption = DiagnosticInterruptionKind.RegionChanged;
            Step = DiagnosticFlowStep.SelectingRegion;
            return Step;
        }
        LastInterruption = DiagnosticInterruptionKind.UserCancelled;
        Step = DiagnosticFlowStep.Interrupted;
        return Step;
    }

    public Task<DiagnosticFlowStep> GrantConsentAndStartAsync(CancellationToken cancellationToken = default) =>
        StartTestAsync(Mode, SelectedRegionChoice, RememberChoice, consentGiven: true, cancellationToken);

    public void DeclineConsent()
    {
        ConsentGiven = false;
        Step = DiagnosticFlowStep.Confirming;
    }

    public async Task<DiagnosticFlowStep> SwitchRegionDuringTestAsync(CancellationToken cancellationToken = default)
    {
        var generation = ++_runGeneration;
        _pendingCancelReason = "region_changed";
        _preStartCts?.Cancel();
        await _engine.CancelAsync("region_changed", cancellationToken).ConfigureAwait(false);
        if (generation != _runGeneration) return Step;
        LastInterruption = DiagnosticInterruptionKind.RegionChanged;
        LastCompleteResult = null;
        LastQuickResult = null;
        Decision ??= await _engine.DecideRegionAsync(GameId, cancellationToken).ConfigureAwait(false);
        if (generation != _runGeneration) return Step;
        Step = DiagnosticFlowStep.SelectingRegion;
        return Step;
    }

    public Task<DiagnosticFlowStep> ConfirmRegionAndStartAsync(string regionId, bool remember = true, CancellationToken cancellationToken = default) =>
        StartTestAsync(Mode, regionId, remember, ConsentGiven, cancellationToken);

    public async Task CancelByUserAsync(CancellationToken cancellationToken = default)
    {
        var generation = ++_runGeneration;
        _pendingCancelReason = "user_cancelled";
        _preStartCts?.Cancel();
        await _engine.CancelAsync("user_cancelled", cancellationToken).ConfigureAwait(false);
        if (generation != _runGeneration) return;
        LastInterruption = DiagnosticInterruptionKind.UserCancelled;
        LastCompleteResult = null;
        LastQuickResult = null;
        Step = DiagnosticFlowStep.Interrupted;
    }
}
