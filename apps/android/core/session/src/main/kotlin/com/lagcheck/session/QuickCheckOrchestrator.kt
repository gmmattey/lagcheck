package com.lagcheck.session

import com.lagcheck.catalog.ResolvedMeasurementContext
import com.lagcheck.domain.rules.CheckReading
import com.lagcheck.domain.rules.CheckReadingResult
import com.lagcheck.network.transport.ProbePlan
import com.lagcheck.network.transport.ProbeProgress
import com.lagcheck.network.transport.UdpProbeTransport
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import kotlin.math.abs

/** Modo de medição escolhido para a sessão (Decisão 168). */
enum class CheckMode {
    COMPLETE,
    QUICK
}

enum class QuickCheckStage {
    REGIONAL,
    WIFI,
    ROUTE
}

data class QuickCheckProgress(
    val stage: QuickCheckStage,
    val ratio: Float,
    val latestPingMs: Double? = null,
    val regionId: String? = null,
    val wifiReading: CheckReadingResult? = null
)

data class QuickCheckResult(
    val context: ResolvedMeasurementContext?,
    val routeReading: CheckReadingResult?,
    val wifiReading: CheckReadingResult?,
    val validRouteResponseCount: Int,
    val timedOut: Boolean,
    val routeJitterMs: Double? = null,
    val plannedRouteCount: Int = 40,
    val wifiValidCount: Int = wifiReading?.count ?: 0,
    val wifiPlannedCount: Int = 0,
    val wifiJitterMs: Double? = null
)

/**
 * Leitura rápida de 20 segundos (Decisão 168):
 * - Orçamento monotônico único de `CheckReading.DURATION_MILLIS` (20 s) desde o início autorizado,
 *   incluindo preparo regional, leitura local de Wi-Fi e coleta UDP da rota.
 * - Apenas UDP real em repouso: nunca dispara carga HTTP, não emite nota, score ou veredito Ranked.
 * - No limite de 20 s cancela o transporte imediatamente e avalia apenas as respostas aceitas pelo progresso.
 */
class QuickCheckOrchestrator(
    private val probes: ProbeCollector,
    private val local: LocalDiagnostics? = null,
    private val nanoTime: () -> Long = System::nanoTime,
    private val budgetMillis: Long = CheckReading.DURATION_MILLIS,
    private val plannedRouteProbes: Int = 40,
    private val routeProbeTimeoutMillis: Long = 2_000L,
    private val wifiBudgetCapMillis: Long = 1_500L
) {
    constructor(transport: UdpProbeTransport, local: LocalDiagnostics? = null) : this(
        probes = { d, p, cb -> transport.collect(d, p, onProgress = cb) },
        local = local
    )

    suspend fun run(
        env: CheckEnvironment = CheckEnvironment.NONE,
        startedAtNanos: Long = nanoTime(),
        prepareRegional: suspend () -> ResolvedMeasurementContext?,
        onProgress: (QuickCheckProgress) -> Unit = {}
    ): QuickCheckResult {
        val deadlineNanos = startedAtNanos + budgetMillis * 1_000_000L
        fun remainingMillis(): Long = ((deadlineNanos - nanoTime()) / 1_000_000L).coerceAtLeast(0L)
        fun elapsedRatio(): Float =
            (((nanoTime() - startedAtNanos) / 1_000_000.0) / budgetMillis.coerceAtLeast(1L).toDouble())
                .toFloat()
                .coerceIn(0f, 1f)

        val remRegional = remainingMillis()
        if (remRegional <= 0L) {
            return QuickCheckResult(
                context = null,
                routeReading = null,
                wifiReading = null,
                validRouteResponseCount = 0,
                timedOut = true,
                plannedRouteCount = plannedRouteProbes
            )
        }

        val selectedContext = withTimeoutOrNull(remRegional) { prepareRegional() }
        if (selectedContext == null) {
            return QuickCheckResult(
                context = null,
                routeReading = null,
                wifiReading = null,
                validRouteResponseCount = 0,
                timedOut = remainingMillis() <= 0L,
                plannedRouteCount = plannedRouteProbes
            )
        }

        var wifiReading: CheckReadingResult? = null
        var wifiValidCount = 0
        var wifiPlannedCount = 0
        var wifiJitterMs: Double? = null
        if (env.isWiFi && local != null) {
            onProgress(
                QuickCheckProgress(
                    stage = QuickCheckStage.WIFI,
                    ratio = maxOf(0.04f, elapsedRatio()),
                    regionId = selectedContext.regionId
                )
            )
            val remWifi = remainingMillis()
            if (remWifi > 0L) {
                val capture = withTimeoutOrNull(minOf(remWifi, wifiBudgetCapMillis)) {
                    local.probeGatewayWithSamples(env)
                }
                if (capture != null) {
                    wifiValidCount = capture.telemetry.validSampleCount
                    wifiPlannedCount = capture.telemetry.plannedSampleCount
                    wifiReading = capture.samplesMs.let { CheckReading.evaluate(it, local = true) }
                    wifiJitterMs = if (wifiReading != null) capture.telemetry.gatewayJitterMs else null
                }
            }
        }

        var lastRatio = maxOf(0.08f, elapsedRatio())
        onProgress(
            QuickCheckProgress(
                stage = QuickCheckStage.ROUTE,
                ratio = lastRatio,
                regionId = selectedContext.regionId,
                wifiReading = wifiReading
            )
        )

        val remRoute = remainingMillis()
        if (remRoute <= 0L) {
            return QuickCheckResult(
                context = selectedContext,
                routeReading = null,
                wifiReading = wifiReading,
                validRouteResponseCount = 0,
                timedOut = true,
                plannedRouteCount = plannedRouteProbes,
                wifiValidCount = wifiValidCount,
                wifiPlannedCount = wifiPlannedCount,
                wifiJitterMs = wifiJitterMs
            )
        }

        val plan = ProbePlan(
            count = plannedRouteProbes,
            intervalMillis = (remRoute / plannedRouteProbes).coerceAtLeast(1L),
            closureMillis = remRoute,
            probeTimeoutMillis = minOf(routeProbeTimeoutMillis, remRoute),
            abortOnPoorQuality = false,
            earlyExitWhenAllResolved = false
        )

        val acceptedRtts = Collections.synchronizedList(mutableListOf<Double>())
        val collection = withTimeoutOrNull(remRoute) {
            probes.collect(selectedContext.destination, plan) { event ->
                when (event) {
                    is ProbeProgress.Sent -> {
                        val probeRatio = 0.08f + 0.92f * (event.sequence + 1).toFloat() / plan.count.coerceAtLeast(1)
                        lastRatio = maxOf(lastRatio, maxOf(probeRatio, elapsedRatio())).coerceIn(0.08f, 1f)
                        onProgress(
                            QuickCheckProgress(
                                stage = QuickCheckStage.ROUTE,
                                ratio = lastRatio,
                                latestPingMs = null,
                                regionId = selectedContext.regionId,
                                wifiReading = wifiReading
                            )
                        )
                    }
                    is ProbeProgress.Received -> {
                        val rtt = event.sample.roundTripMilliseconds
                        if (event.sample.isValidResponse && rtt != null) {
                            acceptedRtts.add(rtt)
                            val probeRatio = 0.08f + 0.92f * (event.sample.sequence + 1).toFloat() / plan.count.coerceAtLeast(1)
                            lastRatio = maxOf(lastRatio, maxOf(probeRatio, elapsedRatio())).coerceIn(0.08f, 1f)
                            onProgress(
                                QuickCheckProgress(
                                    stage = QuickCheckStage.ROUTE,
                                    ratio = lastRatio,
                                    latestPingMs = rtt,
                                    regionId = selectedContext.regionId,
                                    wifiReading = wifiReading
                                )
                            )
                        }
                    }
                }
            }
        }

        val timedOut = collection == null
        val finalRtts = collection?.samples
            ?.filter { it.isValidResponse }
            ?.mapNotNull { it.roundTripMilliseconds }
            ?: synchronized(acceptedRtts) { acceptedRtts.toList() }

        val routeReading = CheckReading.evaluate(finalRtts, local = false)
        val routeJitterMs = if (routeReading != null && finalRtts.size >= 2) averageAdjacentDifference(finalRtts) else null
        return QuickCheckResult(
            context = selectedContext,
            routeReading = routeReading,
            wifiReading = wifiReading,
            validRouteResponseCount = finalRtts.size,
            timedOut = timedOut,
            routeJitterMs = routeJitterMs,
            plannedRouteCount = plannedRouteProbes,
            wifiValidCount = wifiValidCount,
            wifiPlannedCount = wifiPlannedCount,
            wifiJitterMs = wifiJitterMs
        )
    }

    private fun averageAdjacentDifference(values: List<Double>): Double {
        if (values.size <= 1) return 0.0
        var total = 0.0
        for (i in 1 until values.size) total += abs(values[i] - values[i - 1])
        return total / (values.size - 1)
    }
}
