package com.lagcheck.session

import com.google.common.truth.Truth.assertThat
import com.lagcheck.catalog.GameContext
import com.lagcheck.catalog.MeasurementStrategy
import com.lagcheck.catalog.Platform
import com.lagcheck.catalog.ProbeDestination
import com.lagcheck.catalog.ProbeProtocolKind
import com.lagcheck.catalog.ResolvedMeasurementContext
import com.lagcheck.domain.model.MeasurementConfidence
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.rules.CheckReading
import com.lagcheck.network.local.GatewayExchange
import com.lagcheck.network.local.GatewayProber
import com.lagcheck.network.transport.ProbeCollection
import com.lagcheck.network.transport.ProbeProgress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QuickCheckOrchestratorTest {
    private val ctx = ResolvedMeasurementContext(
        context = GameContext("fortnite", "BR", Platform.MOBILE),
        catalogVersion = "t",
        profileId = QualityProfileId.BATTLE_ROYALE_COMPETITIVE,
        profileRuleVersion = "pilot-2026.09.08.1",
        regionId = "sa-east-1",
        destination = ProbeDestination("h", 7770, ProbeProtocolKind.GAMELIFT_PING),
        strategy = MeasurementStrategy.GENERIC_REGION,
        confidence = MeasurementConfidence.MEDIUM,
        precisionKey = "regionalReference"
    )

    @Test
    fun collectsUdpRouteAndLocalWifiReadingWithin20sWithoutLoad() = runTest {
        val local = LocalDiagnostics(
            gateway = GatewayProber(GatewayExchange { _, _ -> 3.0 })
        )
        val collector = ProbeCollector { _, plan, onProgress ->
            val samples = (0 until plan.count).map { seq ->
                val sample = ProbeSample(seq, 22.0 + (seq % 5), ProbeOutcome.RECEIVED, seq)
                onProgress(ProbeProgress.Sent(seq, plan.count))
                onProgress(ProbeProgress.Received(sample))
                sample
            }
            ProbeCollection(samples, null)
        }
        val orchestrator = QuickCheckOrchestrator(
            probes = collector,
            local = local,
            nanoTime = { testScheduler.currentTime * 1_000_000L }
        )

        val progressEvents = mutableListOf<QuickCheckProgress>()
        val result = orchestrator.run(
            env = CheckEnvironment(isWiFi = true, gatewayAddress = "192.168.0.1"),
            startedAtNanos = testScheduler.currentTime * 1_000_000L,
            prepareRegional = {
                delay(1_000L)
                ctx
            },
            onProgress = { progressEvents += it }
        )

        assertThat(result.timedOut).isFalse()
        assertThat(result.routeReading).isNotNull()
        assertThat(result.routeReading!!.count).isEqualTo(40)
        assertThat(result.routeReading!!.minimum).isEqualTo(22.0)
        assertThat(result.routeReading!!.peak).isEqualTo(26.0)
        assertThat(result.wifiReading).isNotNull()
        assertThat(result.wifiReading!!.count).isEqualTo(5)
        assertThat(progressEvents.any { it.stage == QuickCheckStage.WIFI }).isTrue()
        assertThat(progressEvents.any { it.stage == QuickCheckStage.ROUTE }).isTrue()
        assertThat(progressEvents.map { it.ratio }).isInOrder()
    }

    @Test
    fun cancelsTransportAt20sMonotonicLimitIncludingRegionalPrepAndKeepsAcceptedProgress() = runTest {
        var observedClosureMillis = -1L
        var transportCancelled = false
        val collector = ProbeCollector { _, plan, onProgress ->
            observedClosureMillis = plan.closureMillis
            try {
                repeat(30) { seq ->
                    delay(400L)
                    val sample = ProbeSample(seq, 30.0 + seq, ProbeOutcome.RECEIVED, seq)
                    onProgress(ProbeProgress.Sent(seq, plan.count))
                    onProgress(ProbeProgress.Received(sample))
                }
                ProbeCollection(emptyList(), null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                transportCancelled = true
                throw e
            }
        }
        val orchestrator = QuickCheckOrchestrator(
            probes = collector,
            local = null,
            nanoTime = { testScheduler.currentTime * 1_000_000L }
        )

        val result = orchestrator.run(
            env = CheckEnvironment.NONE,
            startedAtNanos = testScheduler.currentTime * 1_000_000L,
            prepareRegional = {
                delay(10_000L) // metade do orçamento de 20 s gasto no preparo regional
                ctx
            }
        )

        // Sobram 10.000 ms para o transporte; a 400 ms por amostra, ~24-25 respostas válidas chegam antes do corte.
        assertThat(observedClosureMillis).isEqualTo(CheckReading.DURATION_MILLIS - 10_000L)
        assertThat(transportCancelled).isTrue()
        assertThat(result.timedOut).isTrue()
        assertThat(result.validRouteResponseCount).isAtLeast(20)
        assertThat(result.routeReading).isNotNull()
        assertThat(testScheduler.currentTime).isEqualTo(CheckReading.DURATION_MILLIS)
    }

    @Test
    fun timeoutWithInsufficientAcceptedSamplesIsInconclusive() = runTest {
        val collector = ProbeCollector { _, plan, onProgress ->
            repeat(30) { seq ->
                delay(500L)
                val sample = ProbeSample(seq, 25.0, ProbeOutcome.RECEIVED, seq)
                onProgress(ProbeProgress.Sent(seq, plan.count))
                onProgress(ProbeProgress.Received(sample))
            }
            ProbeCollection(emptyList(), null)
        }
        val orchestrator = QuickCheckOrchestrator(
            probes = collector,
            local = null,
            nanoTime = { testScheduler.currentTime * 1_000_000L }
        )

        val result = orchestrator.run(
            env = CheckEnvironment.NONE,
            startedAtNanos = testScheduler.currentTime * 1_000_000L,
            prepareRegional = {
                delay(15_000L) // sobram 5 s -> no máximo ~9-10 respostas (< 20)
                ctx
            }
        )

        assertThat(result.timedOut).isTrue()
        assertThat(result.validRouteResponseCount).isLessThan(20)
        assertThat(result.routeReading).isNull()
        assertThat(testScheduler.currentTime).isEqualTo(CheckReading.DURATION_MILLIS)
    }

    @Test
    fun regionalPrepExceeding20sReturnsInconclusiveWithoutProbingRoute() = runTest {
        var probeCalled = false
        val collector = ProbeCollector { _, _, _ ->
            probeCalled = true
            ProbeCollection(emptyList(), null)
        }
        val orchestrator = QuickCheckOrchestrator(
            probes = collector,
            local = null,
            nanoTime = { testScheduler.currentTime * 1_000_000L }
        )

        val result = orchestrator.run(
            env = CheckEnvironment.NONE,
            startedAtNanos = testScheduler.currentTime * 1_000_000L,
            prepareRegional = {
                delay(25_000L)
                ctx
            }
        )

        assertThat(probeCalled).isFalse()
        assertThat(result.timedOut).isTrue()
        assertThat(result.context).isNull()
        assertThat(result.routeReading).isNull()
        assertThat(testScheduler.currentTime).isEqualTo(CheckReading.DURATION_MILLIS)
    }

    @Test
    fun wifiWithFewerThanThreeValidLocalResponsesProducesNullWifiReading() = runTest {
        val it = listOf(4.0, null, 5.0, null, null).iterator()
        val local = LocalDiagnostics(gateway = GatewayProber { _, _ -> if (it.hasNext()) it.next() else null })
        val collector = ProbeCollector { _, plan, _ ->
            ProbeCollection(List(plan.count) { ProbeSample(it, 20.0, ProbeOutcome.RECEIVED, it) }, null)
        }
        val orchestrator = QuickCheckOrchestrator(
            probes = collector,
            local = local,
            nanoTime = { testScheduler.currentTime * 1_000_000L }
        )

        val result = orchestrator.run(
            env = CheckEnvironment(isWiFi = true, gatewayAddress = "192.168.0.1"),
            startedAtNanos = testScheduler.currentTime * 1_000_000L,
            prepareRegional = { ctx }
        )

        assertThat(result.wifiReading).isNull()
        assertThat(result.routeReading).isNotNull()
    }

    @Test
    fun outerCancellationPropagatesAndCancelsTransport() = runTest {
        val started = CompletableDeferred<Unit>()
        val transportCancelled = CompletableDeferred<Boolean>()
        val collector = ProbeCollector { _, _, _ ->
            started.complete(Unit)
            try {
                delay(60_000L)
                ProbeCollection(emptyList(), null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                transportCancelled.complete(true)
                throw e
            }
        }
        val orchestrator = QuickCheckOrchestrator(
            probes = collector,
            local = null,
            nanoTime = { testScheduler.currentTime * 1_000_000L }
        )

        val job = async {
            orchestrator.run(
                env = CheckEnvironment.NONE,
                startedAtNanos = testScheduler.currentTime * 1_000_000L,
                prepareRegional = { ctx }
            )
        }
        started.await()
        job.cancelAndJoin()
        assertThat(job.isCancelled).isTrue()
        assertThat(transportCancelled.await()).isTrue()
    }
}
