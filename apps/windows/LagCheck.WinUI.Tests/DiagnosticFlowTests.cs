using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using LagCheck.WinUI.Controls;
using LagCheck.WinUI.Diagnostic;
using LagCheck.WinUI.Localization;
using Xunit;

namespace LagCheck.WinUI.Tests;

[Collection("Idioma")]
public sealed class DiagnosticFlowTests : IDisposable
{
    private readonly AppLanguage _prevLang = LocalizationService.Instance.SelectedLanguage;

    public DiagnosticFlowTests()
    {
        LocalizationService.Instance.SelectedLanguage = AppLanguage.PtBr;
    }

    [Fact]
    public void Several_confirmed_regions_are_not_labelled_with_the_first_one()
    {
        var decision = new RegionDecision("valorant", false, "confirmed", ["ap-east-1", "sa-east-1"], false, false, []);

        Assert.Equal("Mais próximo · automático", DiagnosticFlowLogic.ServerSummaryText(decision, null));
    }

    [Fact]
    public void Server_picker_does_not_preselect_one_of_several_confirmed_regions()
    {
        var decision = new RegionDecision("valorant", false, "confirmed", ["ap-east-1", "sa-east-1"], false, false, []);

        Assert.Null(DiagnosticFlowLogic.InitialSelectedRegion(decision, null));
    }

    public void Dispose()
    {
        LocalizationService.Instance.SelectedLanguage = _prevLang;
    }

    [Fact]
    public async Task StartTestAsync_delegates_metered_consent_to_engine_without_client_heuristic()
    {
        var unknownEnv = NetworkEnvironmentSnapshot.Unknown;
        var unknownEngine = new FakeFlowEngine(unknownEnv);
        var unknownCtrl = new DiagnosticFlowController(unknownEngine);
        unknownCtrl.InitializeContext("fortnite", "Fortnite", DiagnosticCheckMode.Complete, DefaultDecision("fortnite"));

        // Sem heurística local em C#: unknown segue ao motor sem bloquear no cliente.
        var unknownStep = await unknownCtrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);
        Assert.Equal(DiagnosticFlowStep.ResultComplete, unknownStep);
        Assert.Equal(1, unknownEngine.CompleteStartCalls);
        Assert.False(unknownEngine.LastConsentGiven);

        // Quando o motor exige consentimento (cellular ou isMetered), o controlador entra em ConsentRequired sem medir antes.
        var consentEngine = new FakeFlowEngine(new NetworkEnvironmentSnapshot("cellular", IsMetered: false, null, null))
        {
            CompleteHandler = (_, _, _, _, consent) => consent
                ? new DiagnosticResult("c-cons", "completed", "ready", 95, 18.0, 1.0, 0.0, 21.0, true, "sa-east-1", "BattleRoyale", null, [18.0])
                : throw new DiagnosticEngineException("METERED_CONSENT_REQUIRED", "Consentimento obrigatório"),
        };
        var ctrl = new DiagnosticFlowController(consentEngine);
        ctrl.InitializeContext("fortnite", "Fortnite", DiagnosticCheckMode.Complete, DefaultDecision("fortnite"));

        var step = await ctrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);
        Assert.Equal(DiagnosticFlowStep.ConsentRequired, step);
        Assert.Equal(1, consentEngine.CompleteStartCalls);
        Assert.Null(ctrl.LastCompleteResult);

        ctrl.DeclineConsent();
        Assert.Equal(DiagnosticFlowStep.Confirming, ctrl.Step);

        var grantedStep = await ctrl.GrantConsentAndStartAsync();
        Assert.Equal(DiagnosticFlowStep.ResultComplete, grantedStep);
        Assert.Equal(2, consentEngine.CompleteStartCalls);
        Assert.True(consentEngine.LastConsentGiven);
    }

    [Fact]
    public async Task Engine_METERED_CONSENT_REQUIRED_error_transitions_to_consent_without_inventing_result()
    {
        var env = new NetworkEnvironmentSnapshot("ethernet", IsMetered: false, "192.168.0.1", "192.168.0.10");
        var engine = new FakeFlowEngine(env)
        {
            CompleteHandler = (_, _, _, _, _) => throw new DiagnosticEngineException("METERED_CONSENT_REQUIRED", "Consentimento obrigatório"),
        };
        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("cs2", "Counter-Strike 2", DiagnosticCheckMode.Complete, DefaultDecision("cs2"));

        var step = await ctrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);

        Assert.Equal(DiagnosticFlowStep.ConsentRequired, step);
        Assert.Null(ctrl.LastCompleteResult);
    }

    [Fact]
    public async Task Quick_mode_on_metered_connection_does_not_require_50mb_consent()
    {
        var meteredEnv = new NetworkEnvironmentSnapshot("cellular", IsMetered: true, null, "10.0.0.2");
        var engine = new FakeFlowEngine(meteredEnv);
        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("fortnite", "Fortnite", DiagnosticCheckMode.Quick, DefaultDecision("fortnite"));

        var step = await ctrl.StartTestAsync(DiagnosticCheckMode.Quick, "sa-east-1", rememberChoice: false, consentGiven: false);

        Assert.Equal(DiagnosticFlowStep.ResultQuick, step);
        Assert.Equal(1, engine.QuickStartCalls);
        Assert.Equal(0, engine.CompleteStartCalls);
    }

    [Fact]
    public async Task Switching_region_during_test_cancels_with_region_changed_remembers_and_restarts()
    {
        var env = new NetworkEnvironmentSnapshot("ethernet", IsMetered: false, "192.168.0.1", "192.168.0.20");
        var engine = new FakeFlowEngine(env);
        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("apex", "Apex Legends", DiagnosticCheckMode.Complete, DefaultDecision("apex", ask: false));

        var switchStep = await ctrl.SwitchRegionDuringTestAsync();

        Assert.Equal(DiagnosticFlowStep.SelectingRegion, switchStep);
        Assert.Equal(["region_changed"], engine.CancelReasons);

        var restartStep = await ctrl.ConfirmRegionAndStartAsync("us-east-1", remember: true);

        Assert.Equal(DiagnosticFlowStep.ResultComplete, restartStep);
        Assert.Equal(("apex", "us-east-1"), Assert.Single(engine.RememberedRegions));
        Assert.Equal("us-east-1", engine.LastRegionChoice);
    }

    [Fact]
    public async Task Switching_region_while_test_is_running_cancels_once_and_allows_immediate_retest()
    {
        var env = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.20");
        var firstStarted = new TaskCompletionSource();
        var cancelSignalled = new TaskCompletionSource<string>();
        var callCount = 0;

        var engine = new FakeFlowEngine(env)
        {
            AsyncCompleteHandler = async (gameId, gameTitle, regionChoice, _, _, _) =>
            {
                if (Interlocked.Increment(ref callCount) == 1)
                {
                    firstStarted.TrySetResult();
                    var reason = await cancelSignalled.Task;
                    throw new DiagnosticEngineException("CANCELLED", "Cancelado", reason: reason);
                }

                return new DiagnosticResult(
                    SessionId: "c-2",
                    Status: "completed",
                    Verdict: "ready",
                    Score: 95,
                    PingMs: 18.0,
                    JitterMs: 1.0,
                    PacketLossPercentage: 0.0,
                    WorstSpikeMs: 22.0,
                    LoadMeasured: true,
                    RegionId: regionChoice ?? "us-east-1",
                    ProfileId: "BattleRoyaleCompetitive",
                    AbortReason: null,
                    LatencySeries: [18.0, 19.0],
                    GameId: gameId ?? "apex",
                    GameTitle: gameTitle ?? "Apex Legends",
                    ObservedTransport: "ethernet",
                    RegionLabel: "Virgínia");
            },
            CancelHandler = reason => cancelSignalled.TrySetResult(reason),
        };

        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("apex", "Apex Legends", DiagnosticCheckMode.Complete, DefaultDecision("apex", ask: false));

        var runningTask = ctrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);
        await firstStarted.Task;

        var switchStep = await ctrl.SwitchRegionDuringTestAsync();
        var originalFlowStep = await runningTask;

        Assert.Equal(DiagnosticFlowStep.SelectingRegion, switchStep);
        Assert.Equal(DiagnosticFlowStep.SelectingRegion, originalFlowStep);
        Assert.Equal(["region_changed"], engine.CancelReasons);

        var nextStep = await ctrl.ConfirmRegionAndStartAsync("us-east-1", remember: true);
        Assert.Equal(DiagnosticFlowStep.ResultComplete, nextStep);
        Assert.NotNull(ctrl.LastCompleteResult);
        Assert.Equal("us-east-1", ctrl.LastCompleteResult!.RegionId);
    }

    [Fact]
    public async Task Cancelling_by_user_while_test_is_running_sends_single_user_cancelled_and_discards_result()
    {
        var env = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.20");
        var started = new TaskCompletionSource();
        var cancelSignalled = new TaskCompletionSource<string>();

        var engine = new FakeFlowEngine(env)
        {
            AsyncCompleteHandler = async (_, _, _, _, _, _) =>
            {
                started.TrySetResult();
                var reason = await cancelSignalled.Task;
                throw new DiagnosticEngineException("CANCELLED", "Cancelado", reason: reason);
            },
            CancelHandler = reason => cancelSignalled.TrySetResult(reason),
        };

        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("cs2", "Counter-Strike 2", DiagnosticCheckMode.Complete, DefaultDecision("cs2"));

        var runTask = ctrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);
        await started.Task;

        await ctrl.CancelByUserAsync();
        var step = await runTask;

        Assert.Equal(DiagnosticFlowStep.Interrupted, step);
        Assert.Equal(DiagnosticInterruptionKind.UserCancelled, ctrl.LastInterruption);
        Assert.Equal(["user_cancelled"], engine.CancelReasons);
        Assert.Null(ctrl.LastCompleteResult);
    }

    [Fact]
    public async Task Late_result_after_region_switch_or_cancel_does_not_overwrite_controller_state()
    {
        var env = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.20");
        var started = new TaskCompletionSource();
        var releaseLateResult = new TaskCompletionSource();

        var engine = new FakeFlowEngine(env)
        {
            AsyncCompleteHandler = async (gameId, gameTitle, regionChoice, _, _, _) =>
            {
                started.TrySetResult();
                await releaseLateResult.Task;
                return new DiagnosticResult(
                    SessionId: "late-1",
                    Status: "completed",
                    Verdict: "ready",
                    Score: 98,
                    PingMs: 14.0,
                    JitterMs: 1.0,
                    PacketLossPercentage: 0.0,
                    WorstSpikeMs: 17.0,
                    LoadMeasured: true,
                    RegionId: regionChoice ?? "sa-east-1",
                    ProfileId: "Competitive",
                    AbortReason: null,
                    LatencySeries: [14.0],
                    GameId: gameId ?? "cs2",
                    GameTitle: gameTitle ?? "Counter-Strike 2");
            },
        };

        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("cs2", "Counter-Strike 2", DiagnosticCheckMode.Complete, DefaultDecision("cs2"));

        var runTask = ctrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);
        await started.Task;

        var switchStep = await ctrl.SwitchRegionDuringTestAsync();
        Assert.Equal(DiagnosticFlowStep.SelectingRegion, switchStep);

        releaseLateResult.TrySetResult();
        var lateStep = await runTask;

        Assert.Equal(DiagnosticFlowStep.SelectingRegion, lateStep);
        Assert.Equal(DiagnosticFlowStep.SelectingRegion, ctrl.Step);
        Assert.Null(ctrl.LastCompleteResult);

        // Repete para cancelamento pelo usuário quando o motor já estava concluindo.
        var started2 = new TaskCompletionSource();
        var releaseLateResult2 = new TaskCompletionSource();
        var engine2 = new FakeFlowEngine(env)
        {
            AsyncCompleteHandler = async (gameId, gameTitle, regionChoice, _, _, _) =>
            {
                started2.TrySetResult();
                await releaseLateResult2.Task;
                return new DiagnosticResult(
                    SessionId: "late-2",
                    Status: "completed",
                    Verdict: "ready",
                    Score: 98,
                    PingMs: 14.0,
                    JitterMs: 1.0,
                    PacketLossPercentage: 0.0,
                    WorstSpikeMs: 17.0,
                    LoadMeasured: true,
                    RegionId: regionChoice ?? "sa-east-1",
                    ProfileId: "Competitive",
                    AbortReason: null,
                    LatencySeries: [14.0],
                    GameId: gameId ?? "cs2",
                    GameTitle: gameTitle ?? "Counter-Strike 2");
            },
        };

        var ctrl2 = new DiagnosticFlowController(engine2);
        ctrl2.InitializeContext("cs2", "Counter-Strike 2", DiagnosticCheckMode.Complete, DefaultDecision("cs2"));

        var runTask2 = ctrl2.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);
        await started2.Task;

        await ctrl2.CancelByUserAsync();
        Assert.Equal(DiagnosticFlowStep.Interrupted, ctrl2.Step);

        releaseLateResult2.TrySetResult();
        var lateStep2 = await runTask2;

        Assert.Equal(DiagnosticFlowStep.Interrupted, lateStep2);
        Assert.Equal(DiagnosticFlowStep.Interrupted, ctrl2.Step);
        Assert.Null(ctrl2.LastCompleteResult);
    }

    [Fact]
    public async Task Generic_check_never_calls_region_remember_and_ask_opens_picker_before_start()
    {
        var env = new NetworkEnvironmentSnapshot("ethernet", IsMetered: false, "192.168.0.1", "192.168.0.20");
        var engine = new FakeFlowEngine(env)
        {
            DecisionOverride = DefaultDecision("apex", ask: true),
        };
        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("apex", "Apex Legends", DiagnosticCheckMode.Complete);

        var askStep = await ctrl.StartTestAsync(DiagnosticCheckMode.Complete, regionChoice: null, rememberChoice: true, consentGiven: false);
        Assert.Equal(DiagnosticFlowStep.SelectingRegion, askStep);
        Assert.Equal(0, engine.CompleteStartCalls);

        // Teste geral nunca fixa região por jogo.
        var genericEngine = new FakeFlowEngine(env)
        {
            DecisionOverride = DefaultDecision("generic-gaming", ask: false),
        };
        var genericCtrl = new DiagnosticFlowController(genericEngine);
        genericCtrl.InitializeContext(null, null, DiagnosticCheckMode.Complete);

        var genericStep = await genericCtrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: true, consentGiven: false);
        Assert.Equal(DiagnosticFlowStep.ResultComplete, genericStep);
        Assert.Empty(genericEngine.RememberedRegions);
    }

    [Fact]
    public void Quick_result_has_no_score_and_never_records_history()
    {
        var quick = new QuickCheckResult(
            SessionId: "q-1",
            Status: "completed",
            GameId: "mario-kart-tour",
            GameTitle: "Mario Kart Tour",
            EffectivePlatform: "iphone",
            IsEstimate: true,
            ObservedTransport: "wifi",
            RegionId: "sa-east-1",
            RegionLabel: "São Paulo",
            TimedOut: false,
            ValidRouteResponseCount: 20,
            RouteReading: new QuickReadingSummary(19.0, 41.0, 2.0, 20, 40, Sufficient: true),
            WifiReading: new QuickReadingSummary(2.0, 5.0, 0.5, 5, 5, Sufficient: true));

        Assert.False(DiagnosticFlowLogic.ShouldRecordHistory(DiagnosticCheckMode.Quick));
        Assert.False(DiagnosticFlowLogic.CanShowScore(quick));

        var vm = DiagnosticFlowLogic.BuildQuickResult(quick);
        Assert.False(vm.HasScore);
        Assert.False(vm.RecordsHistory);
        Assert.True(vm.Sufficient);
        Assert.True(vm.IsEstimate);
        Assert.Contains("Estimativa", vm.ContextLine);
        Assert.Equal(2, vm.Metrics.Count);
        Assert.Equal("19", vm.Metrics[0].Value);
        Assert.Equal("41", vm.Metrics[1].Value);
    }

    [Fact]
    public void Inconclusive_result_strips_score_and_shows_reason_and_counts()
    {
        var raw = new DiagnosticResult(
            SessionId: "inc-1",
            Status: "inconclusive",
            Verdict: "inconclusive",
            Score: 88, // Mesmo se chegasse algo indevido, a UI nunca exibe nota em inconclusivo.
            PingMs: null,
            JitterMs: null,
            PacketLossPercentage: null,
            WorstSpikeMs: null,
            LoadMeasured: false,
            RegionId: "sa-east-1",
            ProfileId: "Competitive",
            AbortReason: "INSUFFICIENT_UDP_RESPONSES",
            LatencySeries: Array.Empty<double>(),
            GameId: "valorant",
            GameTitle: "Valorant",
            EffectivePlatform: "iphone",
            IsEstimate: true,
            ObservedTransport: "ethernet",
            RegionLabel: "São Paulo",
            PlannedCount: 60,
            ValidResponseCount: 11,
            TimeoutCount: 49,
            InvalidResponseCount: 0,
            InconclusiveReason: "INSUFFICIENT_UDP_RESPONSES",
            WhatItProves: ["Apenas 11 respostas chegaram."],
            WhatItDoesNotProve: ["Qualidade da rede."]);

        Assert.True(DiagnosticFlowLogic.IsInconclusive(raw));
        Assert.False(DiagnosticFlowLogic.CanShowScore(raw));

        var vm = DiagnosticFlowLogic.BuildCompleteResult(raw, isInstalled: true, isLaunchable: true);
        Assert.True(vm.IsInconclusive);
        Assert.Null(vm.Score);
        Assert.Empty(vm.Metrics);
        Assert.Equal("11 de 60 respostas chegaram", vm.ResponseCountText);
        Assert.False(string.IsNullOrWhiteSpace(vm.InconclusiveReasonText));
        Assert.False(vm.CanPlayGame);
        Assert.True(vm.IsEstimate);
        Assert.Contains("Estimativa", vm.ContextLine);

        var details = DiagnosticFlowLogic.BuildDetails(raw);
        Assert.DoesNotContain(details.MetricRows, row => row.Key.Contains("Nota", StringComparison.OrdinalIgnoreCase));
        Assert.Contains(details.MetricRows, row => row.Key == "Respostas" && row.Value == "11 de 60");
        Assert.Contains(details.RouteRows, row => row.Key == "Tipo");
    }

    [Fact]
    public async Task Network_changed_cancellation_produces_interrupted_state_without_result()
    {
        var env = new NetworkEnvironmentSnapshot("wifi", IsMetered: false, "192.168.1.1", "192.168.1.50");
        var engine = new FakeFlowEngine(env)
        {
            CompleteHandler = (_, _, _, _, _) => throw new DiagnosticEngineException("CANCELLED", "Cancelado", reason: "network_changed"),
        };
        var ctrl = new DiagnosticFlowController(engine);
        ctrl.InitializeContext("cs2", "Counter-Strike 2", DiagnosticCheckMode.Complete, DefaultDecision("cs2"));

        var step = await ctrl.StartTestAsync(DiagnosticCheckMode.Complete, "sa-east-1", rememberChoice: false, consentGiven: false);

        Assert.Equal(DiagnosticFlowStep.Interrupted, step);
        Assert.Equal(DiagnosticInterruptionKind.NetworkChanged, ctrl.LastInterruption);
        Assert.Null(ctrl.LastCompleteResult);
    }

    [Fact]
    public void Progress_mapping_uses_only_real_engine_stages_without_inventing_local_on_ethernet()
    {
        var ethernetEnv = new NetworkEnvironmentSnapshot("ethernet", false, "192.168.0.1", "192.168.0.10");
        var progress = new DiagnosticProgress(
            SessionId: "s-1",
            Phase: "load",
            Ratio: 0.72,
            LatestPingMs: 21.0,
            LiveJitterMs: 1.5,
            LiveLoadDeltaMs: 4.0,
            RegionId: "sa-east-1",
            Mode: "complete",
            RegionLabel: "São Paulo",
            RestBaseline: new RestBaselineSnapshot(17.0, 1.2));

        var presentation = DiagnosticFlowLogic.BuildProgressPresentation(
            DiagnosticCheckMode.Complete,
            progress,
            "Fortnite",
            ethernetEnv);

        Assert.Equal("REDE OCUPADA", presentation.PhaseTitle);
        Assert.Equal(3, presentation.Steps.Count); // preread, rest, load (sem etapa local inventada no cabo)
        Assert.DoesNotContain(presentation.Steps, s => s.Key == "local");
        Assert.Equal(DiagnosticStepState.Active, presentation.Steps[^1].State);
    }

    [Fact]
    public void Verdicts_maps_only_motor_verdicts_without_threshold_heuristics()
    {
        Assert.Equal(VerdictTone.Ok, Verdicts.ToneOf("ready"));
        Assert.Equal(VerdictTone.Warn, Verdicts.ToneOf("caution"));
        Assert.Equal(VerdictTone.Bad, Verdicts.ToneOf("not_ready"));
        Assert.Equal(VerdictTone.Unknown, Verdicts.ToneOf("inconclusive"));
        Assert.Equal(VerdictTone.Unknown, Verdicts.ToneOf("texto livre inventado"));
    }

    private static RegionDecision DefaultDecision(string gameId, bool ask = false) =>
        new(
            GameId: gameId,
            Ask: ask,
            Source: ask ? "ask" : "confirmed",
            RegionIds: ["sa-east-1"],
            ManualRegion: false,
            SuggestedOption: true,
            Groups:
            [
                new RegionGroup("sa", "América do Sul", [new RegionOption("sa-east-1", "São Paulo", -23.55, -46.63)]),
                new RegionGroup("na", "América do Norte", [new RegionOption("us-east-1", "Virgínia", 38.95, -77.45)]),
            ]);

    private sealed class FakeFlowEngine(NetworkEnvironmentSnapshot env) : IDiagnosticFlowEngine
    {
        public NetworkEnvironmentSnapshot CurrentEnvironment { get; } = env;
        public RegionDecision? DecisionOverride { get; init; }
        public Func<string?, string?, string?, bool, bool, DiagnosticResult>? CompleteHandler { get; init; }
        public Func<string?, string?, string?, bool, bool, CancellationToken, Task<DiagnosticResult>>? AsyncCompleteHandler { get; init; }
        public Action<string>? CancelHandler { get; init; }

        public int CompleteStartCalls { get; private set; }
        public int QuickStartCalls { get; private set; }
        public bool LastConsentGiven { get; private set; }
        public string? LastRegionChoice { get; private set; }
        public List<string> CancelReasons { get; } = [];
        public List<(string GameId, string ChoiceId)> RememberedRegions { get; } = [];

        public Task<EngineSettings> GetSettingsAsync(CancellationToken cancellationToken = default) =>
            Task.FromResult(new EngineSettings(false, true, true, true, true, DefaultCheckMode: "complete"));

        public Task<RegionDecision> DecideRegionAsync(string? gameId, CancellationToken cancellationToken = default) =>
            Task.FromResult(DecisionOverride ?? DefaultDecision(gameId ?? "generic-gaming"));

        public Task<RegionRememberResult> RememberRegionAsync(string gameId, string choiceId, CancellationToken cancellationToken = default)
        {
            RememberedRegions.Add((gameId, choiceId));
            return Task.FromResult(new RegionRememberResult(gameId, choiceId));
        }

        public Task<DiagnosticResult> StartCompleteAsync(
            string? gameId,
            string? gameTitle,
            string? regionChoice,
            bool rememberChoice,
            bool consentGiven,
            NetworkEnvironmentSnapshot? environmentOverride,
            CancellationToken cancellationToken = default)
        {
            CompleteStartCalls++;
            LastConsentGiven = consentGiven;
            LastRegionChoice = regionChoice;

            if (AsyncCompleteHandler is not null)
            {
                return AsyncCompleteHandler(gameId, gameTitle, regionChoice, rememberChoice, consentGiven, cancellationToken);
            }

            if (CompleteHandler is not null)
            {
                return Task.FromResult(CompleteHandler(gameId, gameTitle, regionChoice, rememberChoice, consentGiven));
            }

            return Task.FromResult(new DiagnosticResult(
                SessionId: "c-1",
                Status: "completed",
                Verdict: "ready",
                Score: 95,
                PingMs: 17.0,
                JitterMs: 1.5,
                PacketLossPercentage: 0.0,
                WorstSpikeMs: 22.0,
                LoadMeasured: true,
                RegionId: regionChoice ?? "sa-east-1",
                ProfileId: "BattleRoyaleCompetitive",
                AbortReason: null,
                LatencySeries: [17.0, 18.0, 19.0],
                LoadDeltaMs: 2.0,
                GameId: gameId ?? "generic-gaming",
                GameTitle: gameTitle ?? "Conexão geral",
                EffectivePlatform: "pc",
                IsEstimate: false,
                ObservedTransport: CurrentEnvironment.TransportType,
                RegionLabel: "São Paulo",
                PlannedCount: 60,
                ValidResponseCount: 60,
                WhatItProves: ["Rota medida via UDP."],
                WhatItDoesNotProve: ["Não é o servidor da partida."]));
        }

        public Task<QuickCheckResult> StartQuickAsync(
            string? gameId,
            string? gameTitle,
            string? regionChoice,
            bool rememberChoice,
            NetworkEnvironmentSnapshot? environmentOverride,
            CancellationToken cancellationToken = default)
        {
            QuickStartCalls++;
            LastRegionChoice = regionChoice;
            return Task.FromResult(new QuickCheckResult(
                SessionId: "q-1",
                Status: "completed",
                GameId: gameId ?? "generic-gaming",
                GameTitle: gameTitle ?? "Conexão geral",
                EffectivePlatform: "pc",
                IsEstimate: false,
                ObservedTransport: CurrentEnvironment.TransportType,
                RegionId: regionChoice ?? "sa-east-1",
                RegionLabel: "São Paulo",
                TimedOut: false,
                ValidRouteResponseCount: 20,
                RouteReading: new QuickReadingSummary(18.0, 28.0, 1.4, 20, 40, Sufficient: true),
                WifiReading: null));
        }

        public Task CancelAsync(string reason, CancellationToken cancellationToken = default)
        {
            CancelReasons.Add(reason);
            CancelHandler?.Invoke(reason);
            return Task.CompletedTask;
        }
    }
}
