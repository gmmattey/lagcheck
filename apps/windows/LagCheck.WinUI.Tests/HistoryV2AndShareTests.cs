using System;
using System.Collections.Generic;
using System.Text.Json;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.History;
using LagCheck.WinUI.Localization;
using Xunit;

namespace LagCheck.WinUI.Tests;

[Collection("Idioma")]
public sealed class HistoryV2AndShareTests : IDisposable
{
    private readonly AppLanguage _prevLang = LocalizationService.Instance.SelectedLanguage;

    public HistoryV2AndShareTests()
    {
        LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;
    }

    public void Dispose()
    {
        LocalizationService.Instance.SelectedLanguage = _prevLang;
    }

    [Fact]
    public void EngineStabilityParser_returns_empty_without_inventing_data_for_null_or_non_object()
    {
        var fromNull = EngineStabilityParser.Parse(null);
        Assert.False(fromNull.HasData);
        Assert.False(fromNull.HasSummary);
        Assert.False(fromNull.CanDrawCurve);
        Assert.Null(fromNull.StabilityPercentage);
        Assert.Equal(VerdictTone.Unknown, fromNull.StabilityTone);
        Assert.Empty(fromNull.Points);

        using var arrDoc = JsonDocument.Parse("[]");
        var fromArr = EngineStabilityParser.Parse(arrDoc.RootElement);
        Assert.False(fromArr.HasData);
        Assert.Null(fromArr.Rings);
    }

    [Fact]
    public void EngineStabilityParser_projects_engine_rings_headline_and_points_verbatim()
    {
        const string json = """
            {
              "ruleVersion": "stability-summary-v2",
              "windowDays": 14,
              "canDrawCurve": true,
              "hasSummary": true,
              "hasMixedContexts": false,
              "availableNetworks": ["ETHERNET", "WIFI"],
              "summaryNetworkType": "ETHERNET",
              "summaryRegionId": "sa-east-1",
              "totalComparableCount": 4,
              "readyCount": 3,
              "cautionCount": 1,
              "badCount": 0,
              "inconclusiveCount": 1,
              "stabilityPercentage": 75,
              "stabilityTone": "CAUTION",
              "headlineKey": "stability.headline.moderate",
              "headline": "Texto exato emitido pelo motor",
              "minPingMs": 16.0,
              "avgPingMs": 22.5,
              "maxPingMs": 31.0,
              "rings": {
                "ping": { "value": 22.5, "tone": "OK", "fillRatio": 0.88 },
                "jitter": { "value": 4.2, "tone": "CAUTION", "fillRatio": 0.61 },
                "loss": { "value": 0.0, "tone": "OK", "fillRatio": 1.0 },
                "load": { "value": 18.0, "tone": "NOT_READY", "fillRatio": 0.35 }
              },
              "points": [
                {
                  "pingMs": 16.0,
                  "jitterMs": 1.2,
                  "packetLossPercentage": 0.0,
                  "loadDeltaMs": 3.0,
                  "verdict": "ready",
                  "gameId": "fortnite",
                  "gameTitle": "Fortnite",
                  "regionId": "sa-east-1",
                  "capturedAtEpochMs": 1765000000000,
                  "connectToPrevious": false,
                  "segmentIndex": 0,
                  "networkType": "ETHERNET"
                },
                {
                  "pingMs": 31.0,
                  "jitterMs": 7.4,
                  "packetLossPercentage": 0.0,
                  "loadDeltaMs": 24.0,
                  "verdict": "caution",
                  "gameId": "fortnite",
                  "gameTitle": "Fortnite",
                  "regionId": "sa-east-1",
                  "capturedAtEpochMs": 1765003600000,
                  "connectToPrevious": true,
                  "segmentIndex": 0,
                  "networkType": "ETHERNET"
                }
              ]
            }
            """;

        using var doc = JsonDocument.Parse(json);
        var summary = EngineStabilityParser.Parse(doc.RootElement);

        Assert.Equal("stability-summary-v2", summary.RuleVersion);
        Assert.Equal(14, summary.WindowDays);
        Assert.True(summary.HasData);
        Assert.True(summary.HasSummary);
        Assert.True(summary.CanDrawCurve);
        Assert.Equal(75, summary.StabilityPercentage);
        Assert.Equal(VerdictTone.Warn, summary.StabilityTone);
        Assert.Equal("Texto exato emitido pelo motor", summary.Headline);
        Assert.Equal(new[] { "ETHERNET", "WIFI" }, summary.AvailableNetworks);
        Assert.Equal(1, summary.InconclusiveCount);

        Assert.NotNull(summary.Rings);
        Assert.Equal(22.5, summary.Rings!.Ping.Value);
        Assert.Equal(VerdictTone.Ok, summary.Rings.Ping.Tone);
        Assert.Equal(0.88, summary.Rings.Ping.FillRatio);
        Assert.Equal(VerdictTone.Bad, summary.Rings.Load.Tone);

        Assert.Equal(2, summary.Points.Count);
        Assert.False(summary.Points[0].ConnectToPrevious);
        Assert.True(summary.Points[1].ConnectToPrevious);
    }

    [Fact]
    public void HistoryFilterLogic_collects_only_valid_comparable_candidates_and_picks_compatible_pair()
    {
        var entries = new[]
        {
            Entry("inc-1", "inconclusive", null, "fortnite", "sa-east-1", "ethernet", 5000),
            Entry("val-newer", "ready", 19.0, "fortnite", "sa-east-1", "ethernet", 4000),
            Entry("other-game", "ready", 24.0, "valorant", "sa-east-1", "ethernet", 3000),
            Entry("val-older", "not_ready", 41.0, "fortnite", "sa-east-1", "ethernet", 2000),
        };

        var candidates = HistoryFilterLogic.CollectComparableCandidates(entries);
        Assert.Equal(3, candidates.Count);
        Assert.DoesNotContain(candidates, e => e.SessionId == "inc-1");

        var pair = HistoryFilterLogic.PickDefaultComparisonPair(entries, "fortnite");
        Assert.NotNull(pair);
        Assert.Equal("val-older", pair!.Value.SessionIdA);
        Assert.Equal("val-newer", pair.Value.SessionIdB);
    }

    [Fact]
    public void HistoryCompareLogic_formats_deltas_and_preserves_incompatibility_without_blaming()
    {
        var a = Entry("a", "not_ready", 34.0, "fortnite", "sa-east-1", "ethernet", 1000, jitter: 8.0, loss: 1.0, loadDelta: 40.0);
        var b = Entry("b", "ready", 18.0, "fortnite", "sa-east-1", "ethernet", 2000, jitter: 2.0, loss: 0.0, loadDelta: 4.0);

        var comparable = HistoryCompareLogic.Build(new HistoryComparisonResult(
            Comparable: true,
            IncompatibilityReason: null,
            EntryA: a,
            EntryB: b,
            Deltas: new HistoryComparisonDeltas(-16.0, -6.0, -1.0, -36.0),
            SummaryText: "A rede melhorou entre as duas medições"));

        Assert.True(comparable.Comparable);
        Assert.Equal(4, comparable.Deltas.Count);
        Assert.All(comparable.Deltas, d => Assert.Equal(VerdictTone.Ok, d.Tone));
        Assert.Contains("Não aponta culpado", comparable.Footnote);

        var incompatible = HistoryCompareLogic.Build(new HistoryComparisonResult(
            Comparable: false,
            IncompatibilityReason: "Regiões diferentes",
            EntryA: a,
            EntryB: b,
            Deltas: new HistoryComparisonDeltas(null, null, null, null),
            SummaryText: string.Empty));

        Assert.False(incompatible.Comparable);
        Assert.Empty(incompatible.Deltas);
        Assert.Equal("Regiões diferentes", incompatible.Subtitle);
    }

    [Fact]
    public void ShareSquadLogic_allows_only_valid_catalog_or_general_results()
    {
        var catalog = new[]
        {
            new EngineCatalogGame("fortnite", "Fortnite", null, "sa-east-1", "São Paulo"),
        };

        Assert.True(ShareSquadLogic.IsShareEligible("fortnite", "ready", catalog));
        Assert.True(ShareSquadLogic.IsShareEligible("general", "caution", catalog));
        Assert.False(ShareSquadLogic.IsShareEligible("fortnite", "inconclusive", catalog));
        Assert.False(ShareSquadLogic.IsShareEligible("unknown-custom", "ready", catalog));

        var duel = new DuelCreateResult(
            WebUrl: "https://lagcheck.signallq.com/duel?d=abc",
            CustomSchemeUrl: "lagcheck://duel?d=abc",
            DiscordText: "Pronto pra ranked: 18 ms até São Paulo",
            ExpiresAtEpochMs: 1765001800000);

        var presentation = ShareSquadLogic.Build(
            "sess-1",
            "fortnite",
            "Fortnite",
            "ready",
            "Pronto para ranked",
            18.0,
            2.0,
            0.0,
            "sa-east-1",
            "São Paulo",
            wideArtworkPath: null,
            hasIgdbCredit: true,
            duel: duel);

        Assert.False(presentation.HasIgdbCredit);
        Assert.StartsWith("Meu teste: ", presentation.DiscordText);
        Assert.Contains("ms, ", presentation.DiscordText);
        Assert.EndsWith(duel.WebUrl, presentation.DiscordText);
        Assert.Equal(duel.WebUrl, presentation.WebUrl);
    }

    [Fact]
    public void EngineErrorFormatter_maps_codes_to_clean_human_messages_without_jargon()
    {
        var connMsg = EngineErrorFormatter.Format(
            new DiagnosticEngineException("CATALOG_UNAVAILABLE", "HTTP 503 stack"),
            "Fallback");
        Assert.Contains("internet", connMsg, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("503", connMsg);

        var hostMsg = EngineErrorFormatter.Format(
            new DiagnosticEngineException("HOST_OFFLINE", "java.io.IOException: pipe broken"),
            "Fallback");
        Assert.DoesNotContain("IOException", hostMsg);
        Assert.DoesNotContain("pipe", hostMsg);
    }

    [Theory]
    [InlineData("METERED_CONSENT_REQUIRED")]
    [InlineData("SESSION_ACTIVE")]
    [InlineData("NO_VIABLE_ROUTE")]
    [InlineData("NO_REGIONAL_CANDIDATES")]
    [InlineData("INVALID_REGION_CHOICE")]
    [InlineData("UNSUPPORTED_GAME")]
    [InlineData("GAME_NOT_FOUND")]
    [InlineData("SESSION_NOT_FOUND")]
    [InlineData("QUICK_ACCESS_FULL")]
    [InlineData("INVALID_ARTWORK_REQUEST")]
    [InlineData("DUEL_INVALID_URI")]
    [InlineData("DUEL_EXPIRED")]
    public void EngineErrorFormatter_maps_protocol_codes_without_generic_service_fallback(string code)
    {
        const string serviceFallback = "O serviço local de medição não respondeu. Tente de novo.";
        var msg = EngineErrorFormatter.Format(new DiagnosticEngineException(code, "raw message"), serviceFallback);

        Assert.False(string.IsNullOrWhiteSpace(msg));
        Assert.NotEqual(serviceFallback, msg);
        Assert.NotEqual("raw message", msg);
    }

    private static EngineHistoryEntry Entry(
        string id,
        string verdict,
        double? ping,
        string gameId,
        string regionId,
        string transport,
        long capturedAtMs,
        double? jitter = 2.0,
        double? loss = 0.0,
        double? loadDelta = 5.0) =>
        new(
            SessionId: id,
            Verdict: verdict,
            PingMs: ping,
            JitterMs: jitter,
            PacketLossPercentage: loss,
            RegionId: regionId,
            ProfileId: "BattleRoyaleCompetitive",
            GameId: gameId,
            CapturedAtEpochMs: capturedAtMs,
            GameTitle: gameId,
            ObservedTransport: transport,
            RegionLabel: "São Paulo",
            LoadMeasured: loadDelta.HasValue,
            LoadDeltaMs: loadDelta);
}
