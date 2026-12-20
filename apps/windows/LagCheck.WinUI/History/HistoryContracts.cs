using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text.Json;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Localization;

namespace LagCheck.WinUI.History;

/// <summary>Ponto da série de estabilidade emitido pelo motor (`history.stability`).</summary>
public sealed record EngineStabilityPoint(
    double PingMs,
    double? JitterMs,
    double? LossPercentage,
    double? LoadDeltaMs,
    VerdictTone Tone,
    string? GameId,
    string? GameTitle,
    string? RegionId,
    DateTimeOffset CapturedAt,
    bool ConnectToPrevious,
    int SegmentIndex,
    string? NetworkType);

public sealed record EngineStabilityRingMetric(
    double? Value,
    VerdictTone Tone,
    double FillRatio);

public sealed record EngineStabilityRings(
    EngineStabilityRingMetric Ping,
    EngineStabilityRingMetric Jitter,
    EngineStabilityRingMetric Loss,
    EngineStabilityRingMetric Load);

/// <summary>
/// Projeção direta do resumo de estabilidade calculado pelo motor KMP (`stability-summary-v2`).
/// Nenhum limiar, nota, anel ou conexão de curva é recalculado no C#.
/// </summary>
public sealed record EngineStabilitySummary(
    string RuleVersion,
    int WindowDays,
    IReadOnlyList<EngineStabilityPoint> Points,
    bool CanDrawCurve,
    bool HasSummary,
    bool HasMixedContexts,
    IReadOnlyList<string> AvailableNetworks,
    string? SummaryNetworkType,
    string? SummaryRegionId,
    int TotalComparableCount,
    int ReadyCount,
    int CautionCount,
    int BadCount,
    int InconclusiveCount,
    int? StabilityPercentage,
    VerdictTone StabilityTone,
    string HeadlineKey,
    string Headline,
    double? MinPingMs,
    double? AvgPingMs,
    double? MaxPingMs,
    EngineStabilityRings? Rings,
    EngineStabilityPoint? Latest)
{
    public bool HasData => TotalComparableCount > 0 || Points.Count > 0;

    public static EngineStabilitySummary Empty { get; } = new(
        RuleVersion: string.Empty,
        WindowDays: 14,
        Points: Array.Empty<EngineStabilityPoint>(),
        CanDrawCurve: false,
        HasSummary: false,
        HasMixedContexts: false,
        AvailableNetworks: Array.Empty<string>(),
        SummaryNetworkType: null,
        SummaryRegionId: null,
        TotalComparableCount: 0,
        ReadyCount: 0,
        CautionCount: 0,
        BadCount: 0,
        InconclusiveCount: 0,
        StabilityPercentage: null,
        StabilityTone: VerdictTone.Unknown,
        HeadlineKey: "stability.headline.empty",
        Headline: Strings.Tr("Sem medições"),
        MinPingMs: null,
        AvgPingMs: null,
        MaxPingMs: null,
        Rings: null,
        Latest: null);
}

public static class EngineStabilityParser
{
    public static EngineStabilitySummary Parse(JsonElement? summaryElement)
    {
        if (summaryElement is not { ValueKind: JsonValueKind.Object } root)
        {
            return EngineStabilitySummary.Empty;
        }

        var points = ReadArray(root, "points")
            .Select(ParsePoint)
            .Where(p => p is not null)
            .Cast<EngineStabilityPoint>()
            .ToArray();

        var availableNetworks = ReadArray(root, "availableNetworks")
            .Where(e => e.ValueKind == JsonValueKind.String)
            .Select(e => e.GetString()!)
            .Where(s => !string.IsNullOrWhiteSpace(s))
            .ToArray();

        var rings = root.TryGetProperty("rings", out var ringsEl) && ringsEl.ValueKind == JsonValueKind.Object
            ? new EngineStabilityRings(
                Ping: ParseRing(ringsEl, "ping"),
                Jitter: ParseRing(ringsEl, "jitter"),
                Loss: ParseRing(ringsEl, "loss"),
                Load: ParseRing(ringsEl, "load"))
            : null;

        var latest = root.TryGetProperty("latest", out var latestEl) && latestEl.ValueKind == JsonValueKind.Object
            ? ParsePoint(latestEl)
            : points.LastOrDefault();

        var headlineKey = ReadString(root, "headlineKey") ?? "stability.headline.empty";
        var headline = ReadString(root, "headline");
        if (string.IsNullOrWhiteSpace(headline))
        {
            headline = FallbackHeadline(headlineKey);
        }

        return new EngineStabilitySummary(
            RuleVersion: ReadString(root, "ruleVersion") ?? string.Empty,
            WindowDays: ReadInt(root, "windowDays") ?? 14,
            Points: points,
            CanDrawCurve: ReadBool(root, "canDrawCurve"),
            HasSummary: ReadBool(root, "hasSummary"),
            HasMixedContexts: ReadBool(root, "hasMixedContexts"),
            AvailableNetworks: availableNetworks,
            SummaryNetworkType: ReadString(root, "summaryNetworkType"),
            SummaryRegionId: ReadString(root, "summaryRegionId"),
            TotalComparableCount: ReadInt(root, "totalComparableCount") ?? 0,
            ReadyCount: ReadInt(root, "readyCount") ?? 0,
            CautionCount: ReadInt(root, "cautionCount") ?? 0,
            BadCount: ReadInt(root, "badCount") ?? 0,
            InconclusiveCount: ReadInt(root, "inconclusiveCount") ?? 0,
            StabilityPercentage: ReadInt(root, "stabilityPercentage"),
            StabilityTone: ParseTone(ReadString(root, "stabilityTone")),
            HeadlineKey: headlineKey,
            Headline: headline,
            MinPingMs: ReadDouble(root, "minPingMs"),
            AvgPingMs: ReadDouble(root, "avgPingMs"),
            MaxPingMs: ReadDouble(root, "maxPingMs"),
            Rings: rings,
            Latest: latest);
    }

    public static VerdictTone ParseTone(string? raw)
    {
        if (string.IsNullOrWhiteSpace(raw)) return VerdictTone.Unknown;
        return raw.Trim().ToUpperInvariant() switch
        {
            "OK" or "READY" => VerdictTone.Ok,
            "WARN" or "CAUTION" => VerdictTone.Warn,
            "BAD" or "NOT_READY" or "NOTREADY" => VerdictTone.Bad,
            _ => VerdictTone.Unknown,
        };
    }

    public static string LocalizedNetworkLabel(string? networkType) => (networkType ?? string.Empty).Trim().ToUpperInvariant() switch
    {
        "ETHERNET" or "CABLE" => Strings.Tr("Cabo"),
        "WIFI" or "WI-FI" => Strings.Tr("Wi-Fi"),
        "CELLULAR" or "MOBILE" => Strings.Tr("Rede móvel"),
        _ => Strings.Tr("Outro"),
    };

    private static EngineStabilityPoint? ParsePoint(JsonElement element)
    {
        var ping = ReadDouble(element, "pingMs");
        var capturedMs = ReadLong(element, "capturedAtEpochMs");
        if (ping is null || !double.IsFinite(ping.Value) || capturedMs is null || capturedMs.Value <= 0)
        {
            return null;
        }

        return new EngineStabilityPoint(
            PingMs: ping.Value,
            JitterMs: ReadDouble(element, "jitterMs"),
            LossPercentage: ReadDouble(element, "packetLossPercentage"),
            LoadDeltaMs: ReadDouble(element, "loadDeltaMs"),
            Tone: ParseTone(ReadString(element, "verdict")),
            GameId: ReadString(element, "gameId"),
            GameTitle: ReadString(element, "gameTitle"),
            RegionId: ReadString(element, "regionId"),
            CapturedAt: DateTimeOffset.FromUnixTimeMilliseconds(capturedMs.Value),
            ConnectToPrevious: ReadBool(element, "connectToPrevious"),
            SegmentIndex: ReadInt(element, "segmentIndex") ?? 0,
            NetworkType: ReadString(element, "networkType"));
    }

    private static EngineStabilityRingMetric ParseRing(JsonElement ringsEl, string key)
    {
        if (!ringsEl.TryGetProperty(key, out var item) || item.ValueKind != JsonValueKind.Object)
        {
            return new EngineStabilityRingMetric(null, VerdictTone.Unknown, 0);
        }

        return new EngineStabilityRingMetric(
            Value: ReadDouble(item, "value"),
            Tone: ParseTone(ReadString(item, "tone")),
            FillRatio: Math.Clamp(ReadDouble(item, "fillRatio") ?? 0, 0, 1));
    }

    private static string FallbackHeadline(string headlineKey) => headlineKey switch
    {
        "stability.headline.stable" => Strings.Tr("Rede estável"),
        "stability.headline.never_ready" => Strings.Tr("Instável em todos os testes"),
        "stability.headline.moderate" => Strings.Tr("Condições instáveis"),
        "stability.headline.unstable" => Strings.Tr("Rede instável"),
        "stability.headline.insufficient" => Strings.Tr("Poucas medições ainda"),
        _ => Strings.Tr("Sem medições"),
    };

    private static string? ReadString(JsonElement obj, string name) =>
        obj.TryGetProperty(name, out var prop) && prop.ValueKind == JsonValueKind.String ? prop.GetString() : null;

    private static bool ReadBool(JsonElement obj, string name) =>
        obj.TryGetProperty(name, out var prop) && (prop.ValueKind is JsonValueKind.True or JsonValueKind.False) && prop.GetBoolean();

    private static int? ReadInt(JsonElement obj, string name) =>
        obj.TryGetProperty(name, out var prop) && prop.TryGetInt32(out var val) ? val : null;

    private static long? ReadLong(JsonElement obj, string name) =>
        obj.TryGetProperty(name, out var prop) && prop.TryGetInt64(out var val) ? val : null;

    private static double? ReadDouble(JsonElement obj, string name) =>
        obj.TryGetProperty(name, out var prop) && prop.TryGetDouble(out var val) && double.IsFinite(val) ? val : null;

    private static IEnumerable<JsonElement> ReadArray(JsonElement obj, string name) =>
        obj.TryGetProperty(name, out var prop) && prop.ValueKind == JsonValueKind.Array ? prop.EnumerateArray() : Array.Empty<JsonElement>();
}

public sealed record HistoryScopeOption(string Id, string Title);

public static class HistoryFilterLogic
{
    public static IReadOnlyList<HistoryScopeOption> ExtractScopeOptions(
        IReadOnlyList<EngineHistoryEntry> entries,
        string? selectedGameId,
        string? selectedGameTitle,
        Func<string?, string?, string?> resolveGameName)
    {
        var list = new List<HistoryScopeOption>();
        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);

        foreach (var entry in entries)
        {
            var key = SessionHistoryStore.EffectiveGameKey(entry.GameId, entry.GameTitle);
            if (string.IsNullOrWhiteSpace(key) || !seen.Add(key)) continue;
            var label = resolveGameName(entry.GameId, entry.GameTitle) ?? key;
            list.Add(new HistoryScopeOption(key, label));
        }

        if (!string.IsNullOrWhiteSpace(selectedGameId) && seen.Add(selectedGameId))
        {
            var label = resolveGameName(selectedGameId, selectedGameTitle) ?? selectedGameId;
            list.Add(new HistoryScopeOption(selectedGameId, label));
        }

        return list;
    }

    public static bool MatchesScope(EngineHistoryEntry entry, string? selectedGameId, string? selectedGameTitle = null)
    {
        if (string.IsNullOrWhiteSpace(selectedGameId)) return true;
        var key = SessionHistoryStore.EffectiveGameKey(entry.GameId, entry.GameTitle);
        if (!string.IsNullOrWhiteSpace(key) && string.Equals(key, selectedGameId.Trim(), StringComparison.OrdinalIgnoreCase))
            return true;
        if (!string.IsNullOrWhiteSpace(selectedGameTitle)
            && !string.IsNullOrWhiteSpace(entry.GameTitle)
            && string.Equals(entry.GameTitle.Trim(), selectedGameTitle.Trim(), StringComparison.OrdinalIgnoreCase))
            return true;
        return false;
    }

    public static bool MatchesNetwork(EngineHistoryEntry entry, string? networkFilter)
    {
        if (string.IsNullOrWhiteSpace(networkFilter)) return true;
        return string.Equals(
            NormalizeTransport(entry.ObservedTransport),
            NormalizeTransport(networkFilter),
            StringComparison.OrdinalIgnoreCase);
    }

    public static IReadOnlyList<EngineHistoryEntry> FilterEntries(
        IReadOnlyList<EngineHistoryEntry> entries,
        string? selectedGameId,
        string? selectedGameTitle,
        string? networkFilter,
        string? searchQuery,
        Func<string?, string?, string?> resolveGameName)
    {
        var trimmed = (searchQuery ?? string.Empty).Trim();
        var filtered = new List<EngineHistoryEntry>();

        foreach (var entry in entries)
        {
            if (!MatchesScope(entry, selectedGameId, selectedGameTitle)) continue;
            if (!MatchesNetwork(entry, networkFilter)) continue;

            if (trimmed.Length > 0)
            {
                var gameName = resolveGameName(entry.GameId, entry.GameTitle) ?? Strings.Tr("Conexão geral");
                var region = !string.IsNullOrWhiteSpace(entry.RegionLabel)
                    ? entry.RegionLabel!
                    : RegionCatalog.Label(entry.RegionId);
                var verdict = Verdicts.Headline(entry.Verdict, entry.Headline);

                var matches = gameName.Contains(trimmed, StringComparison.OrdinalIgnoreCase)
                    || region.Contains(trimmed, StringComparison.OrdinalIgnoreCase)
                    || verdict.Contains(trimmed, StringComparison.OrdinalIgnoreCase);
                if (!matches) continue;
            }

            filtered.Add(entry);
        }

        return filtered;
    }

    public static IReadOnlyList<EngineHistoryEntry> CollectComparableCandidates(IReadOnlyList<EngineHistoryEntry> entries) =>
        entries
            .Where(e => !string.IsNullOrWhiteSpace(e.SessionId)
                && Verdicts.ToneOf(e.Verdict) != VerdictTone.Unknown
                && e.PingMs is not null)
            .OrderByDescending(e => e.CapturedAtEpochMs ?? long.MinValue)
            .ToArray();

    public static (string SessionIdA, string SessionIdB)? PickDefaultComparisonPair(
        IReadOnlyList<EngineHistoryEntry> entries,
        string? preferredGameId = null)
    {
        var candidates = CollectComparableCandidates(entries);
        if (candidates.Count < 2) return null;

        if (!string.IsNullOrWhiteSpace(preferredGameId))
        {
            var scoped = candidates.Where(e => MatchesScope(e, preferredGameId)).ToArray();
            // Sem par compatível no jogo do filtro, segue para o par compatível de outro jogo.
            if (FindCompatiblePair(scoped) is { } pair) return pair;
        }

        return FindCompatiblePair(candidates) ?? (candidates[1].SessionId, candidates[0].SessionId);
    }

    /// <summary>Testes que dá para comparar com <paramref name="sessionId"/>: mesmo jogo, região e tipo de rede.</summary>
    public static IReadOnlyList<EngineHistoryEntry> CompatibleWith(IReadOnlyList<EngineHistoryEntry> entries, string sessionId)
    {
        var candidates = CollectComparableCandidates(entries);
        var chosen = candidates.FirstOrDefault(e => string.Equals(e.SessionId, sessionId, StringComparison.Ordinal));
        if (chosen is null) return Array.Empty<EngineHistoryEntry>();
        return candidates.Where(e => !string.Equals(e.SessionId, sessionId, StringComparison.Ordinal) && Comparable(chosen, e)).ToArray();
    }

    public static bool HasComparablePair(IReadOnlyList<EngineHistoryEntry> entries) =>
        FindCompatiblePair(CollectComparableCandidates(entries)) is not null;

    private static bool Comparable(EngineHistoryEntry left, EngineHistoryEntry right) =>
        SameBucket(left.GameId, right.GameId)
        && !string.IsNullOrWhiteSpace(left.RegionId)
        && string.Equals(left.RegionId, right.RegionId, StringComparison.OrdinalIgnoreCase)
        && !string.Equals(left.ObservedTransport, "unknown", StringComparison.OrdinalIgnoreCase)
        && string.Equals(left.ObservedTransport, right.ObservedTransport, StringComparison.OrdinalIgnoreCase);

    private static (string SessionIdA, string SessionIdB)? FindCompatiblePair(IReadOnlyList<EngineHistoryEntry> orderedNewestFirst)
    {
        for (var i = 0; i < orderedNewestFirst.Count; i++)
        {
            var newer = orderedNewestFirst[i];
            for (var j = i + 1; j < orderedNewestFirst.Count; j++)
            {
                var older = orderedNewestFirst[j];
                if (Comparable(newer, older))
                {
                    // Entry A = anterior, Entry B = mais recente.
                    return (older.SessionId, newer.SessionId);
                }
            }
        }
        return null;
    }

    private static bool SameBucket(string? left, string? right)
    {
        var leftGen = SessionHistoryStore.IsGeneralId(left);
        var rightGen = SessionHistoryStore.IsGeneralId(right);
        if (leftGen && rightGen) return true;
        if (leftGen || rightGen) return false;
        return string.Equals(left?.Trim(), right?.Trim(), StringComparison.OrdinalIgnoreCase);
    }

    private static string NormalizeTransport(string? raw) => (raw ?? string.Empty).Trim().ToUpperInvariant() switch
    {
        "CABLE" or "ETHERNET" => "ETHERNET",
        "WI-FI" or "WIFI" => "WIFI",
        "MOBILE" or "CELLULAR" => "CELLULAR",
        _ => (raw ?? string.Empty).Trim().ToUpperInvariant(),
    };

    public static string? NormalizeTransportFilterForEngine(string? networkFilter)
    {
        if (string.IsNullOrWhiteSpace(networkFilter)) return null;
        return NormalizeTransport(networkFilter);
    }
}

public sealed record HistoryCompareDeltaItem(
    string Label,
    VerdictTone Tone);

public sealed record HistoryCompareColumnModel(
    string SessionId,
    string TimestampLabel,
    string GameTitle,
    string RegionLabel,
    string VerdictHeadline,
    VerdictTone Tone,
    string PingText,
    string JitterText,
    string LossText,
    string LoadDeltaText);

public sealed record HistoryComparePresentation(
    bool Comparable,
    string Subtitle,
    string? IncompatibilityReason,
    string SummaryText,
    HistoryCompareColumnModel EntryA,
    HistoryCompareColumnModel EntryB,
    IReadOnlyList<HistoryCompareDeltaItem> Deltas,
    string Footnote);

public static class HistoryCompareLogic
{
    public static HistoryComparePresentation Build(HistoryComparisonResult comparison)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var a = BuildColumn(comparison.EntryA, culture);
        var b = BuildColumn(comparison.EntryB, culture);

        var deltas = new List<HistoryCompareDeltaItem>();
        if (comparison.Comparable)
        {
            if (comparison.Deltas.PingMs is { } dPing)
                deltas.Add(FormatDelta(Strings.Tr("Ping"), dPing, "ms", lowerIsBetter: true, culture));
            if (comparison.Deltas.JitterMs is { } dJitter)
                deltas.Add(FormatDelta(Strings.Tr("Jitter"), dJitter, "ms", lowerIsBetter: true, culture));
            if (comparison.Deltas.PacketLossPercentage is { } dLoss)
                deltas.Add(FormatDelta(Strings.Tr("Perda"), dLoss, "%", lowerIsBetter: true, culture));
            if (comparison.Deltas.LoadDeltaMs is { } dLoad)
                deltas.Add(FormatDelta(Strings.Tr("Rede ocupada"), dLoad, "ms", lowerIsBetter: true, culture));
        }

        var subtitle = comparison.Comparable
            ? $"{b.GameTitle} · {b.RegionLabel}"
            : (comparison.IncompatibilityReason ?? Strings.Tr("Medições de contextos diferentes"));

        return new HistoryComparePresentation(
            Comparable: comparison.Comparable,
            Subtitle: subtitle,
            IncompatibilityReason: comparison.IncompatibilityReason,
            SummaryText: comparison.SummaryText,
            EntryA: a,
            EntryB: b,
            Deltas: deltas,
            Footnote: Strings.Tr("A comparação mostra o que foi medido. Não aponta culpado."));
    }

    private static HistoryCompareColumnModel BuildColumn(EngineHistoryEntry entry, CultureInfo culture)
    {
        var tone = Verdicts.ToneOf(entry.Verdict);
        var headline = Verdicts.Headline(entry.Verdict, entry.Headline);
        var gameTitle = SessionHistoryStore.IsGeneralId(entry.GameId)
            ? Strings.Tr("Conexão geral")
            : (!string.IsNullOrWhiteSpace(entry.GameTitle) ? entry.GameTitle! : entry.GameId ?? Strings.Tr("Conexão geral"));
        var region = !string.IsNullOrWhiteSpace(entry.RegionLabel)
            ? entry.RegionLabel!
            : RegionCatalog.Label(entry.RegionId);
        if (string.IsNullOrWhiteSpace(region)) region = Strings.Tr("Região de referência");

        var timestamp = entry.CapturedAtEpochMs is { } ms && ms > 0
            ? DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime().ToString("dd/MM, HH:mm", culture)
            : "—";

        var ping = entry.PingMs is { } p ? p.ToString("0.#", culture) : "—";
        var jitter = entry.JitterMs is { } j ? j.ToString("0.#", culture) : "—";
        var loss = entry.PacketLossPercentage is { } l ? l.ToString("0.#", culture) : "—";
        var load = entry.LoadDeltaMs is { } ld
            ? $"{(ld >= 0 ? "+" : "")}{ld.ToString("0.#", culture)}"
            : "—";

        return new HistoryCompareColumnModel(
            entry.SessionId,
            timestamp,
            gameTitle,
            region,
            headline,
            tone,
            ping,
            jitter,
            loss,
            load);
    }

    private static HistoryCompareDeltaItem FormatDelta(string metricName, double delta, string unit, bool lowerIsBetter, CultureInfo culture)
    {
        if (Math.Abs(delta) < 0.05)
        {
            return new HistoryCompareDeltaItem(Strings.Format("{0}: igual", metricName), VerdictTone.Unknown);
        }

        var absStr = Math.Abs(delta).ToString("0.#", culture);
        var improved = lowerIsBetter ? delta < 0 : delta > 0;
        var label = delta < 0
            ? Strings.Format("{0}: {1} {2} menor", metricName, absStr, unit)
            : Strings.Format("{0}: {1} {2} maior", metricName, absStr, unit);

        return new HistoryCompareDeltaItem(label, improved ? VerdictTone.Ok : VerdictTone.Bad);
    }
}

public sealed record ShareSquadPresentation(
    string SessionId,
    string GameTitle,
    string VerdictHeadline,
    VerdictTone Tone,
    string PingValue,
    string JitterValue,
    string LossValue,
    string RegionLabel,
    string? WideArtworkPath,
    bool HasIgdbCredit,
    string DiscordText,
    string WebUrl,
    string CustomSchemeUrl,
    long ExpiresAtEpochMs,
    QrMatrix? Qr = null);

public static class ShareSquadLogic
{
    public static bool IsShareEligible(
        string? gameId,
        string? verdict,
        IReadOnlyList<EngineCatalogGame>? catalogGames = null)
    {
        if (Verdicts.ToneOf(verdict) == VerdictTone.Unknown)
        {
            return false;
        }

        if (SessionHistoryStore.IsGeneralId(gameId))
        {
            return true;
        }

        var trimmed = gameId!.Trim();
        if (catalogGames is { Count: > 0 })
        {
            return catalogGames.Any(g => string.Equals(g.Id, trimmed, StringComparison.OrdinalIgnoreCase));
        }

        return true;
    }

    public static ShareSquadPresentation Build(
        string sessionId,
        string? gameId,
        string? gameTitle,
        string? verdict,
        string? headline,
        double pingMs,
        double? jitterMs,
        double? packetLossPct,
        string? regionId,
        string? regionLabel,
        string? wideArtworkPath,
        bool hasIgdbCredit,
        DuelCreateResult duel)
    {
        var culture = LocalizationService.Instance.EffectiveCulture;
        var resolvedTitle = SessionHistoryStore.IsGeneralId(gameId)
            ? Strings.Tr("Conexão geral")
            : (!string.IsNullOrWhiteSpace(gameTitle) ? gameTitle! : gameId ?? Strings.Tr("Conexão geral"));
        var resolvedRegion = !string.IsNullOrWhiteSpace(regionLabel)
            ? regionLabel!
            : RegionCatalog.Label(regionId);
        if (string.IsNullOrWhiteSpace(resolvedRegion)) resolvedRegion = Strings.Tr("Região de referência");

        return new ShareSquadPresentation(
            SessionId: sessionId,
            GameTitle: resolvedTitle,
            VerdictHeadline: Verdicts.Headline(verdict, headline),
            Tone: Verdicts.ToneOf(verdict),
            PingValue: pingMs.ToString("0", culture),
            JitterValue: jitterMs is { } j ? j.ToString("0.#", culture) : "—",
            LossValue: packetLossPct is { } l ? l.ToString("0.#", culture) : "—",
            RegionLabel: resolvedRegion,
            WideArtworkPath: wideArtworkPath,
            HasIgdbCredit: hasIgdbCredit && !string.IsNullOrWhiteSpace(wideArtworkPath),
            // O texto pro squad conta o resultado; o convite de duelo fica em "Desafiar o duo".
            DiscordText: Strings.Format(
                "Meu teste: {0}. {1} ms, {2}% de perda até {3}.",
                Verdicts.Headline(verdict, headline).ToLower(culture),
                pingMs.ToString("0", culture),
                packetLossPct is { } shared ? shared.ToString("0.#", culture) : "—",
                resolvedRegion) + " " + duel.WebUrl,
            WebUrl: duel.WebUrl,
            CustomSchemeUrl: duel.CustomSchemeUrl,
            ExpiresAtEpochMs: duel.ExpiresAtEpochMs,
            Qr: duel.Qr);
    }
}

public static class EngineErrorFormatter
{
    public static string Format(Exception? error, string fallbackPtKey)
    {
        if (error is DiagnosticEngineException diag)
        {
            return diag.Code switch
            {
                "CATALOG_UNAVAILABLE" or "CATALOG_STALE_EMPTY" =>
                    Strings.Tr("Conecte à internet uma vez. Depois a lista fica salva neste PC."),
                "HOST_NOT_FOUND" or "HOST_START_FAILED" or "HOST_OFFLINE" or "HOST_EXITED"
                    or "PROTOCOL_MISMATCH" or "PROTOCOL_READ_FAILED" or "ENGINE_FAILURE" =>
                    Strings.Tr("O serviço local de medição não respondeu. Tente de novo."),
                "METERED_CONSENT_REQUIRED" =>
                    Strings.Tr("Confirme o uso de até 50 MB antes de iniciar o teste completo."),
                "SESSION_ACTIVE" =>
                    Strings.Tr("Já existe uma medição em andamento. Cancele ou aguarde o fim dela para iniciar outra."),
                "SESSION_NOT_FOUND" =>
                    Strings.Tr("Nenhuma medição ativa foi encontrada para cancelar."),
                "NO_VIABLE_ROUTE" =>
                    Strings.Tr("Nenhuma rota viável respondeu na pré-leitura."),
                "NO_REGIONAL_CANDIDATES" =>
                    Strings.Tr("Nenhuma região disponível para testar este jogo agora."),
                "INVALID_REGION_CHOICE" =>
                    Strings.Tr("A região escolhida não é válida para esta medição."),
                "UNSUPPORTED_GAME" =>
                    Strings.Tr("Este jogo ainda não tem medição disponível."),
                "GAME_NOT_FOUND" =>
                    Strings.Tr("Esse jogo não foi encontrado no catálogo."),
                "INVALID_ARTWORK_REQUEST" =>
                    Strings.Tr("Não foi possível atualizar essas capas agora."),
                "INVALID_TARGET" =>
                    FormatInvalidTarget(diag.Message),
                "QUICK_ACCESS_FULL" =>
                    Strings.Tr("O Acesso Rápido já tem 3 jogos."),
                "DUEL_INVALID_URI" =>
                    Strings.Tr("Link de duelo inválido. Peça um novo link pelo Lagcheck."),
                "DUEL_EXPIRED" =>
                    Strings.Tr("Este duelo expirou (limite de 30 minutos)."),
                "DUEL_UNSUPPORTED_GAME" =>
                    Strings.Tr("Só jogos do catálogo ou o teste geral podem ser compartilhados."),
                "DUEL_INCONCLUSIVE_SOURCE" =>
                    Strings.Tr("Medições inconclusivas não podem ser compartilhadas."),
                "HISTORY_ENTRY_NOT_FOUND" =>
                    Strings.Tr("Essa medição não está mais no histórico."),
                "INVALID_SETTINGS" =>
                    Strings.Tr("Não foi possível salvar os ajustes. Nada foi alterado."),
                "CANCELLED" =>
                    Strings.Tr("Medição cancelada."),
                _ => Strings.Tr(fallbackPtKey),
            };
        }

        return Strings.Tr(fallbackPtKey);
    }

    public static string FormatInvalidTarget(string? rawMessage)
    {
        var normalized = (rawMessage ?? string.Empty).Trim().TrimEnd('.');
        if (normalized.Contains("não especificado", StringComparison.OrdinalIgnoreCase)
            || normalized.Contains("unspecified", StringComparison.OrdinalIgnoreCase))
        {
            return Strings.Tr("Endereço não especificado não é permitido.");
        }

        if (normalized.Contains("65535", StringComparison.Ordinal)
            || normalized.Contains("porta", StringComparison.OrdinalIgnoreCase)
            || normalized.Contains("port", StringComparison.OrdinalIgnoreCase))
        {
            return Strings.Tr("Porta inválida. Use um número entre 1 e 65535.");
        }

        if (normalized.Contains("informe o endereço", StringComparison.OrdinalIgnoreCase)
            || normalized.Contains("enter the server", StringComparison.OrdinalIgnoreCase))
        {
            return Strings.Tr("Informe o endereço do servidor.");
        }

        return Strings.Tr("Endereço ou porta inválidos.");
    }

    public static bool IsCatalogConnectivityError(Exception? error) =>
        error is DiagnosticEngineException { Code: "CATALOG_UNAVAILABLE" or "CATALOG_STALE_EMPTY" };
}
