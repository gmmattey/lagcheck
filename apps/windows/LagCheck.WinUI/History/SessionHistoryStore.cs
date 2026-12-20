using System.Collections.ObjectModel;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Localization;
#if WINDOWS
using Microsoft.UI.Dispatching;
#endif

namespace LagCheck.WinUI.History;

/// <summary>
/// Espelho em memória do histórico v2 gerenciado pelo motor Kotlin (`history.snapshot` / `history.clear`).
/// Nunca lê, grava ou apaga arquivos em disco para preservar a migração v1→v2 do motor.
/// </summary>
public sealed class SessionHistoryStore
{
    public const string GeneralGameId = "general";

    public static bool IsGeneralId(string? gameId) =>
        string.IsNullOrWhiteSpace(gameId)
        || string.Equals(gameId, GeneralGameId, StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId, "generic-gaming", StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId, "BATTLE_ROYALE_COMPETITIVE", StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId, "MOBILE_REALTIME", StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId, "CASUAL_REALTIME", StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId, "BattleRoyaleCompetitive", StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId, "MobileRealtime", StringComparison.OrdinalIgnoreCase)
        || string.Equals(gameId, "CasualRealtime", StringComparison.OrdinalIgnoreCase);

    public static string? EffectiveGameKey(string? gameId, string? gameTitle)
    {
        if (!IsGeneralId(gameId)) return gameId!.Trim();
        if (!string.IsNullOrWhiteSpace(gameTitle)) return gameTitle.Trim();
        return null;
    }

    public static bool MatchesGame(SessionHistoryEntry entry, string? gameIdOrKey, string? gameTitle = null)
    {
        if (entry is null) return false;
        if (!string.IsNullOrWhiteSpace(gameIdOrKey))
        {
            var trimmedKey = gameIdOrKey.Trim();
            if (!IsGeneralId(entry.GameId) && string.Equals(entry.GameId?.Trim(), trimmedKey, StringComparison.OrdinalIgnoreCase))
                return true;
            if (!string.IsNullOrWhiteSpace(entry.GameTitle) && string.Equals(entry.GameTitle.Trim(), trimmedKey, StringComparison.OrdinalIgnoreCase))
                return true;
        }
        if (!string.IsNullOrWhiteSpace(gameTitle)
            && !string.IsNullOrWhiteSpace(entry.GameTitle)
            && string.Equals(entry.GameTitle.Trim(), gameTitle.Trim(), StringComparison.OrdinalIgnoreCase))
        {
            return true;
        }
        return false;
    }

    private bool _initialized;
#if WINDOWS
    private DispatcherQueue? _dispatcher;
#endif
    public ObservableCollection<SessionHistoryEntry> Entries { get; } = [];

    public void Initialize(DiagnosticEngineClient engine)
    {
        if (_initialized) return;
        _initialized = true;
#if WINDOWS
        _dispatcher = DispatcherQueue.GetForCurrentThread();
#endif
        engine.ResultReceived += OnResultReceived;
    }

    public async Task RefreshAsync(DiagnosticEngineClient engine, CancellationToken cancellationToken = default)
    {
        var entries = await engine.GetHistorySnapshotAsync(cancellationToken).ConfigureAwait(false);
        RunOnUi(() => ReplaceWithEngineSnapshot(entries));
    }

    public async Task TryRefreshAsync(DiagnosticEngineClient engine, CancellationToken cancellationToken = default)
    {
        try { await RefreshAsync(engine, cancellationToken); }
        catch (DiagnosticEngineException) { /* a UI exibe estado de erro ou vazio sem inventar dados */ }
        catch (OperationCanceledException) { }
    }

    public async Task ClearAsync(DiagnosticEngineClient engine, CancellationToken cancellationToken = default)
    {
        var entries = await engine.ClearHistoryAsync(cancellationToken).ConfigureAwait(false);
        RunOnUi(() => ReplaceWithEngineSnapshot(entries));
    }

    private void RunOnUi(Action action)
    {
#if WINDOWS
        _dispatcher?.TryEnqueue(() => action());
#else
        action();
#endif
    }

    private void OnResultReceived(object? sender, DiagnosticResult result)
    {
        RunOnUi(() =>
        {
            if (Entries.Any(entry => entry.SessionId == result.SessionId)) return;
            var gameId = IsGeneralId(result.GameId) ? null : result.GameId;
            Entries.Insert(0, new SessionHistoryEntry(
                result.SessionId,
                result.Verdict ?? Strings.Tr("— INCONCLUSIVO"),
                result.PingMs,
                result.JitterMs,
                result.PacketLossPercentage,
                result.RegionId,
                result.CapturedAtEpochMs is { } ms && ms > 0
                    ? DateTimeOffset.FromUnixTimeMilliseconds(ms)
                    : DateTimeOffset.Now,
                gameId,
                result.GameTitle,
                HasCapturedAt: true,
                LoadDeltaMs: result.LoadDeltaMs,
                WorstSpikeMs: result.WorstSpikeMs,
                NetworkType: result.ObservedTransport));
        });
    }

    public void ReplaceWithEngineSnapshot(IReadOnlyList<EngineHistoryEntry> snapshot)
    {
        var mapped = snapshot
            .Select(FromEngineEntry)
            .OrderByDescending(entry => entry.HasCapturedAt)
            .ThenByDescending(entry => entry.CapturedAt)
            .ToArray();

        Entries.Clear();
        foreach (var entry in mapped)
        {
            Entries.Add(entry);
        }
    }

    public static SessionHistoryEntry FromEngineEntry(EngineHistoryEntry entry)
    {
        var gameId = IsGeneralId(entry.GameId) ? null : entry.GameId;
        var hasCapturedAt = entry.CapturedAtEpochMs is { } ms && ms > 0;
        var capturedAt = hasCapturedAt
            ? DateTimeOffset.FromUnixTimeMilliseconds(entry.CapturedAtEpochMs!.Value)
            : DateTimeOffset.MinValue;
        return new SessionHistoryEntry(
            entry.SessionId,
            entry.Verdict ?? Strings.Tr("— INCONCLUSIVO"),
            entry.PingMs,
            entry.JitterMs,
            entry.PacketLossPercentage,
            entry.RegionId,
            capturedAt,
            gameId,
            entry.GameTitle,
            HasCapturedAt: hasCapturedAt,
            LoadDeltaMs: entry.LoadDeltaMs,
            WorstSpikeMs: entry.WorstSpikeMs,
            NetworkType: entry.ObservedTransport);
    }
}

public sealed record SessionHistoryEntry(
    string SessionId,
    string Verdict,
    double? PingMs,
    double? JitterMs,
    double? PacketLossPercentage,
    string? RegionId,
    DateTimeOffset CapturedAt,
    string? GameId = null,
    string? GameTitle = null,
    bool HasCapturedAt = true,
    double? LoadDeltaMs = null,
    double? WorstSpikeMs = null,
    string? NetworkType = null)
{
    public string? EffectiveGameKey => SessionHistoryStore.EffectiveGameKey(GameId, GameTitle);
    public string PingLabel => PingMs is { } value ? $"{value:0.#} ms" : "—";
    public string JitterLabel => JitterMs is { } value ? $"{value:0.#} ms" : "—";
    public string LossLabel => PacketLossPercentage is { } value ? $"{value:0.#}%" : "—";
    public string LoadDeltaLabel => LoadDeltaMs is { } value ? $"+{value:0.#} ms" : "—";
    public string SpikeLabel => WorstSpikeMs is { } value ? $"{value:0.#} ms" : "—";
    public string RegionLabel => string.IsNullOrWhiteSpace(RegionId) ? Strings.Tr("REGIÃO NÃO INFORMADA") : RegionId;
    public string TimeLabel => HasCapturedAt ? CapturedAt.ToLocalTime().ToString("HH:mm") : string.Empty;
}

public static class SessionHistoryServices { public static SessionHistoryStore Store { get; } = new(); }
