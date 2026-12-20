using System.Text.Json;

namespace LagCheck.WinUI.Diagnostic;

/// <summary>
/// A interface apenas transporta estas mensagens. Cálculo de métrica e regras de veredito ficam no motor Kotlin.
/// </summary>
public static class EngineProtocol
{
    public const string Version = "lagcheck-engine-v2";

    public static string ClientVersion { get; } =
        typeof(EngineProtocol).Assembly.GetName().Version is { } v
            ? $"{v.Major}.{v.Minor}.{Math.Max(0, v.Build)}"
            : "0.3.0";

    internal static readonly JsonSerializerOptions Json = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase,
        PropertyNameCaseInsensitive = true,
    };
}

public sealed record EngineHello(
    string Protocol,
    string Engine,
    IReadOnlyList<string>? Capabilities = null);

public sealed record NetworkEnvironmentSnapshot(
    string TransportType,
    bool IsMetered,
    string? GatewayAddress,
    string? LocalIp,
    string? InterfaceId = null)
{
    public static NetworkEnvironmentSnapshot Unknown { get; } = new("unknown", false, null, null, null);

    public bool HasRouteChangedFrom(NetworkEnvironmentSnapshot other) =>
        !string.Equals(InterfaceId, other.InterfaceId, StringComparison.OrdinalIgnoreCase)
        || !string.Equals(TransportType, other.TransportType, StringComparison.Ordinal)
        || !string.Equals(LocalIp, other.LocalIp, StringComparison.Ordinal)
        || !string.Equals(GatewayAddress, other.GatewayAddress, StringComparison.Ordinal);
}

public sealed record CheckReadingResult(double Typical, double Minimum, double Peak, int Count);

public sealed record RestBaselineSnapshot(double P50Ms, double JitterMs);

public sealed record DiagnosticProgress(
    string SessionId,
    string Phase,
    double Ratio,
    double? LatestPingMs,
    double? LiveJitterMs = null,
    double? LiveLoadDeltaMs = null,
    string? RegionId = null,
    string Mode = "complete",
    string? Stage = null,
    string? RegionLabel = null,
    RestBaselineSnapshot? RestBaseline = null,
    CheckReadingResult? LocalReading = null,
    CheckReadingResult? WifiReading = null);

public sealed record DiagnosticFinding(
    string Kind,
    string Severity,
    string Label,
    string? Detail = null);

public sealed record DiagnosticResult(
    string SessionId,
    string Status,
    string? Verdict,
    int? Score,
    double? PingMs,
    double? JitterMs,
    double? PacketLossPercentage,
    double? WorstSpikeMs,
    bool LoadMeasured,
    string? RegionId,
    string? ProfileId,
    string? AbortReason,
    IReadOnlyList<double> LatencySeries,
    double? LoadDeltaMs = null,
    string? LoadTier = null,
    string? GameId = null,
    string? GameTitle = null,
    string Mode = "complete",
    string? Headline = null,
    string? Subtitle = null,
    string? PrimaryWeight = null,
    IReadOnlyList<string>? SuitableUses = null,
    string? EffectivePlatform = null,
    bool IsEstimate = false,
    string? ObservedTransport = null,
    string? RegionLabel = null,
    string? RegionSource = null,
    bool RegionIsGameScope = false,
    int PlannedCount = 0,
    int ValidResponseCount = 0,
    int TimeoutCount = 0,
    int InvalidResponseCount = 0,
    double? P95Ms = null,
    double? P99Ms = null,
    int OutOfOrderCount = 0,
    double OutOfOrderRatePercentage = 0,
    string? SpikePattern = null,
    string? LoadTransfer = null,
    string? BufferbloatGrade = null,
    int? LoadStartIndex = null,
    IReadOnlyList<DiagnosticFinding>? Findings = null,
    IReadOnlyList<string>? Recommendations = null,
    string? PrimaryCause = null,
    string? InconclusiveReason = null,
    IReadOnlyList<string>? WhatItProves = null,
    IReadOnlyList<string>? WhatItDoesNotProve = null,
    IReadOnlyDictionary<string, string>? RuleVersions = null,
    long? CapturedAtEpochMs = null);

public sealed record QuickReadingSummary(
    double? P50Ms,
    double? MaxMs,
    double? JitterMs,
    int ValidCount,
    int PlannedCount,
    bool Sufficient);

public sealed record QuickCheckResult(
    string SessionId,
    string Status,
    string GameId,
    string GameTitle,
    string EffectivePlatform,
    bool IsEstimate,
    string ObservedTransport,
    string? RegionId,
    string? RegionLabel,
    bool TimedOut,
    int ValidRouteResponseCount,
    QuickReadingSummary? RouteReading,
    QuickReadingSummary? WifiReading);

public sealed record EngineCatalogRegion(
    string Id,
    string Area,
    string Label,
    double? Latitude,
    double? Longitude);

public sealed record EngineCatalogGame(
    string Id,
    string Name,
    string? ArtworkResource,
    string? RegionId,
    string? RegionLabel,
    long IgdbId = 0,
    string Category = "",
    IReadOnlyList<string>? PlatformKeys = null,
    string? WidePath = null,
    string CoverCredit = "IGDB",
    IReadOnlyList<string>? ConfirmedRegions = null,
    IReadOnlyList<string>? SuggestedRegions = null,
    bool ManualRegion = false,
    bool IsPcNative = true)
{
    public string? CoverPath => ArtworkResource;
}

public sealed record EngineCatalogSnapshot(
    string Status,
    long? Revision,
    long? FetchedAtEpochMs,
    long? AgeSeconds,
    int TotalGames,
    int Offset,
    IReadOnlyList<EngineCatalogGame> Games,
    IReadOnlyList<EngineCatalogRegion> Regions,
    string? ErrorMessage = null);

public sealed record EngineCatalogSearchResult(
    int Total,
    bool FromServer,
    IReadOnlyList<EngineCatalogGame> Games);

public sealed record EngineCatalogArtworkItem(
    string Id,
    string? CoverPath,
    string? WidePath);

public sealed record EngineLibraryArtworkItem(
    string Id,
    string? CoverArtworkPath,
    string? HeroArtworkPath,
    string? LogoArtworkPath);

public sealed record EngineArtworkResolutionResult(
    int Count,
    int Available);

public sealed record QuickAccessItem(
    string GameId,
    string Name,
    string? CoverPath,
    string? LastVerdict,
    double? LastPingMs,
    long? LastTestedEpochMs);

public sealed record QuickAccessList(
    int MaxSlots,
    IReadOnlyList<QuickAccessItem> Items);

public sealed record RegionOption(
    string Id,
    string Label,
    double? Latitude,
    double? Longitude);

public sealed record RegionGroup(
    string Area,
    string Name,
    IReadOnlyList<RegionOption> Regions);

public sealed record RegionDecision(
    string GameId,
    bool Ask,
    string Source,
    IReadOnlyList<string> RegionIds,
    bool ManualRegion,
    bool SuggestedOption,
    IReadOnlyList<RegionGroup> Groups);

public sealed record RegionRememberResult(
    string GameId,
    string ChoiceId);

public sealed record EngineHistoryEntry(
    string SessionId,
    string? Verdict,
    double? PingMs,
    double? JitterMs,
    double? PacketLossPercentage,
    string? RegionId,
    string? ProfileId,
    string? GameId = null,
    long? CapturedAtEpochMs = null,
    string? GameTitle = null,
    string? EffectivePlatform = null,
    bool IsEstimate = false,
    string? ObservedTransport = null,
    string? Headline = null,
    string? Subtitle = null,
    string? PrimaryWeight = null,
    int? Score = null,
    double? WorstSpikeMs = null,
    double? P95Ms = null,
    double? P99Ms = null,
    int? ValidResponseCount = null,
    int? PlannedCount = null,
    string? RegionLabel = null,
    string? RegionSource = null,
    bool LoadMeasured = false,
    string? LoadTransfer = null,
    double? LoadDeltaMs = null,
    string? BufferbloatGrade = null,
    IReadOnlyList<DiagnosticFinding>? Findings = null,
    IReadOnlyList<string>? Recommendations = null,
    IReadOnlyDictionary<string, string>? RuleVersions = null);

public sealed record HistoryComparisonDeltas(
    double? PingMs,
    double? JitterMs,
    double? PacketLossPercentage,
    double? LoadDeltaMs);

public sealed record HistoryComparisonResult(
    bool Comparable,
    string? IncompatibilityReason,
    EngineHistoryEntry EntryA,
    EngineHistoryEntry EntryB,
    HistoryComparisonDeltas Deltas,
    string SummaryText);

public sealed record DuelParticipant(
    string GameId,
    string GameName,
    string RegionId,
    string RegionLabel,
    double P50Ms,
    double PacketLossPercent,
    double JitterMs,
    string Verdict,
    long Timestamp,
    string ChallengerNick);

public sealed record QrMatrix(int Size, IReadOnlyList<string> Rows)
{
    public bool IsValid =>
        Size >= 21
        && Rows is not null
        && Rows.Count == Size
        && Rows.All(r => r is not null && r.Length == Size && r.All(ch => ch is '0' or '1'));
}

public sealed record QrEncodeResult(string Content, QrMatrix Qr);

public sealed record DuelCreateResult(
    string WebUrl,
    string CustomSchemeUrl,
    string DiscordText,
    long ExpiresAtEpochMs,
    QrMatrix? Qr = null);

public sealed record DuelParseResult(
    DuelParticipant Challenger,
    bool Expired,
    long RemainingSeconds);

public sealed record DuelResolveResult(
    string Winner,
    double DeltaMs,
    string Headline,
    string Subheadline,
    bool ChallengerLead,
    DuelParticipant Challenger,
    DuelParticipant Opponent);

public sealed record ResolvedIpAddress(string Address, string Kind);

public sealed record DiagnosticsReadingResult(
    string RuleVersion,
    string Protocol,
    string Status,
    int PlannedCount,
    int ValidCount,
    int FailureCount,
    int TimeoutCount,
    int TransportErrorCount,
    int InvalidResponseCount,
    double? P50Ms,
    double? P95Ms,
    double? MinMs,
    double? MaxMs,
    double? JitterMs,
    double? PacketLossPercentage);

public sealed record DiagnosticsProgress(
    string SessionId,
    string Tab,
    string Stage,
    int Completed,
    int Planned,
    double? LatestPingMs,
    IReadOnlyList<ResolvedIpAddress> ResolvedIps,
    string? RegionId,
    string? RegionLabel);

public sealed record DiagnosticsResult(
    string SessionId,
    string Tab,
    string? TargetKey,
    string? Host,
    int? Port,
    ResolvedIpAddress? UsedIp,
    IReadOnlyList<ResolvedIpAddress> ResolvedIps,
    string? RegionId,
    string? RegionLabel,
    string ObservedTransport,
    bool TcpAbortedAfter5Failures,
    DiagnosticsReadingResult Reading);

public sealed record SavedDiagnosticsTarget(
    string TargetKey,
    string Host,
    int Port,
    string Kind,
    string? Label,
    long SavedAtEpochMs);

public sealed record DiagnosticsHistoryEntry(
    string Id,
    string TargetKey,
    string Host,
    int Port,
    string Kind,
    long CapturedAtEpochMs,
    string Protocol,
    string Status,
    int PlannedCount,
    int ValidCount,
    int FailureCount,
    int TimeoutCount,
    int TransportErrorCount,
    int InvalidResponseCount,
    double? P50Ms,
    double? P95Ms,
    double? MinMs,
    double? MaxMs,
    double? JitterMs,
    double? PacketLossPercentage,
    string? UsedIp,
    IReadOnlyList<string> ResolvedIps,
    string ObservedTransport,
    bool TcpAbortedAfter5Failures);

public sealed record EngineSettings(
    bool ReduceMotion,
    bool ArtworkDownloadEnabled,
    bool ApproximateLocationEnabled,
    bool AnalyticsEnabled,
    bool AutomaticUpdates,
    string Language = "pt-BR",
    string DefaultCheckMode = "complete",
    string? ManualRegionId = null,
    bool OnboardingCompleted = false,
    string GamerNick = "",
    bool ReminderEnabled = false,
    int ReminderHour = 20,
    int ReminderMinute = 0,
    string? ReminderGameId = null);

public sealed class EngineSettingsPatch
{
    public bool? ReduceMotion { get; init; }
    public bool? ArtworkDownloadEnabled { get; init; }
    public bool? ApproximateLocationEnabled { get; init; }
    public bool? AnalyticsEnabled { get; init; }
    public bool? AutomaticUpdates { get; init; }
    public string? Language { get; init; }
    public string? DefaultCheckMode { get; init; }
    public bool ClearManualRegionId { get; init; }
    public string? ManualRegionId { get; init; }
    public bool? OnboardingCompleted { get; init; }
    public string? GamerNick { get; init; }
    public bool? ReminderEnabled { get; init; }
    public int? ReminderHour { get; init; }
    public int? ReminderMinute { get; init; }
    public bool ClearReminderGameId { get; init; }
    public string? ReminderGameId { get; init; }
}

public sealed record EngineUpdateStatus(bool Configured, long? LastCheckedEpochMs, string State, string? Version);

public sealed record ApproximateLocation(bool Enabled, string? City, string? Country, double? Latitude, double? Longitude)
{
    public bool HasCoordinates => Latitude is >= -90 and <= 90 && Longitude is >= -180 and <= 180;
    public string Label => City ?? Country ?? "Local aproximado indisponível";
}

public sealed class DiagnosticEngineException : Exception
{
    public DiagnosticEngineException(
        string code,
        string message,
        string? reason = null,
        IReadOnlyList<QuickAccessItem>? quickAccessItems = null)
        : base(message)
    {
        Code = code;
        Reason = reason;
        QuickAccessItems = quickAccessItems;
    }

    public string Code { get; }
    public string? Reason { get; }
    public IReadOnlyList<QuickAccessItem>? QuickAccessItems { get; }
}

internal sealed class EngineWireMessage
{
    public string? Type { get; init; }
    public string? RequestId { get; init; }
    public string? SessionId { get; init; }
    public string? Protocol { get; init; }
    public string? Engine { get; init; }
    public string[]? Capabilities { get; init; }

    public string? Mode { get; init; }
    public string? Phase { get; init; }
    public string? Stage { get; init; }
    public double? Ratio { get; init; }
    public double? LatestPingMs { get; init; }
    public double? LiveJitterMs { get; init; }
    public double? LiveLoadDeltaMs { get; init; }
    public string? Reason { get; init; }
    public JsonElement? RestBaseline { get; init; }
    public JsonElement? LocalReading { get; init; }
    public JsonElement? WifiReading { get; init; }

    public string? Status { get; init; }
    public string? Verdict { get; init; }
    public int? Score { get; init; }
    public string? Headline { get; init; }
    public string? Subtitle { get; init; }
    public string? PrimaryWeight { get; init; }
    public string[]? SuitableUses { get; init; }
    public string? GameId { get; init; }
    public string? GameTitle { get; init; }
    public string? EffectivePlatform { get; init; }
    public bool IsEstimate { get; init; }
    public string? ObservedTransport { get; init; }

    public double? PingMs { get; init; }
    public double? JitterMs { get; init; }
    public double? PacketLossPercentage { get; init; }
    public double? WorstSpikeMs { get; init; }
    public double? P95Ms { get; init; }
    public double? P99Ms { get; init; }
    public int OutOfOrderCount { get; init; }
    public double OutOfOrderRatePercentage { get; init; }
    public string? SpikePattern { get; init; }
    public bool LoadMeasured { get; init; }
    public string? LoadTransfer { get; init; }
    public double? LoadDeltaMs { get; init; }
    public string? LoadTier { get; init; }
    public string? BufferbloatGrade { get; init; }
    public int? LoadStartIndex { get; init; }
    public string? RegionId { get; init; }
    public string? RegionLabel { get; init; }
    public string? RegionSource { get; init; }
    public bool RegionIsGameScope { get; init; }
    public int PlannedCount { get; init; }
    public int ValidResponseCount { get; init; }
    public int TimeoutCount { get; init; }
    public int InvalidResponseCount { get; init; }
    public string? ProfileId { get; init; }
    public string? AbortReason { get; init; }
    public double[]? LatencySeries { get; init; }
    public JsonElement? Findings { get; init; }
    public string[]? Recommendations { get; init; }
    public string? PrimaryCause { get; init; }
    public string? InconclusiveReason { get; init; }
    public string[]? WhatItProves { get; init; }
    public string[]? WhatItDoesNotProve { get; init; }
    public JsonElement? RuleVersions { get; init; }
    public long? CapturedAtEpochMs { get; init; }

    public bool TimedOut { get; init; }
    public int ValidRouteResponseCount { get; init; }
    public JsonElement? RouteReading { get; init; }

    public string? Code { get; init; }
    public string? Message { get; init; }
    public bool? Started { get; init; }
    public JsonElement? Snapshot { get; init; }

    public long? Revision { get; init; }
    public long? FetchedAtEpochMs { get; init; }
    public long? AgeSeconds { get; init; }
    public int? TotalGames { get; init; }
    public int? Offset { get; init; }
    public JsonElement? Games { get; init; }
    public JsonElement? Regions { get; init; }
    public string? ErrorMessage { get; init; }
    public int? Total { get; init; }
    public bool? FromServer { get; init; }
    public int? Count { get; init; }
    public int? Available { get; init; }
    public string? Id { get; init; }
    public string? CoverPath { get; init; }
    public string? WidePath { get; init; }
    public string? CoverArtworkPath { get; init; }
    public string? HeroArtworkPath { get; init; }
    public string? LogoArtworkPath { get; init; }

    public int? MaxSlots { get; init; }
    public JsonElement? Items { get; init; }

    public bool? Ask { get; init; }
    public string? Source { get; init; }
    public string[]? RegionIds { get; init; }
    public bool? ManualRegion { get; init; }
    public bool? SuggestedOption { get; init; }
    public JsonElement? Groups { get; init; }
    public string? ChoiceId { get; init; }

    public JsonElement? Entries { get; init; }
    public JsonElement? Summary { get; init; }
    public bool? Comparable { get; init; }
    public string? IncompatibilityReason { get; init; }
    public JsonElement? EntryA { get; init; }
    public JsonElement? EntryB { get; init; }
    public JsonElement? Deltas { get; init; }
    public string? SummaryText { get; init; }

    public string? WebUrl { get; init; }
    public string? CustomSchemeUrl { get; init; }
    public string? DiscordText { get; init; }
    public long? ExpiresAtEpochMs { get; init; }
    public JsonElement? Qr { get; init; }
    public string? Content { get; init; }
    public JsonElement? Challenger { get; init; }
    public bool? Expired { get; init; }
    public long? RemainingSeconds { get; init; }
    public string? Winner { get; init; }
    public double? DeltaMs { get; init; }
    public string? Subheadline { get; init; }
    public bool? ChallengerLead { get; init; }
    public JsonElement? Opponent { get; init; }

    public string? Tab { get; init; }
    public int? Completed { get; init; }
    public int? Planned { get; init; }
    public JsonElement? ResolvedIps { get; init; }
    public string? TargetKey { get; init; }
    public string? Host { get; init; }
    public int? Port { get; init; }
    public JsonElement? UsedIp { get; init; }
    public bool TcpAbortedAfter5Failures { get; init; }
    public JsonElement? Reading { get; init; }
    public JsonElement? Targets { get; init; }

    public JsonElement? Settings { get; init; }
    public JsonElement? Update { get; init; }
    public bool? Enabled { get; init; }
    public string? City { get; init; }
    public string? Country { get; init; }
    public double? Latitude { get; init; }
    public double? Longitude { get; init; }
    public string? Event { get; init; }
}
