package com.lagcheck.domain.rules

import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import kotlinx.serialization.Serializable

/** Protocolo efetivamente medido pela leitura neutra de diagnóstico (Decisão 178). */
@Serializable
enum class DiagnosticsProtocol {
    UDP_GAMELIFT,
    UDP_STEAM_A2S,
    UDP_DNS_LOCAL,
    TCP_CONNECT
}

/** Estado conclusivo ou parcial da leitura neutra de diagnóstico, sem veredito de ranked. */
@Serializable
enum class DiagnosticsReadingStatus {
    COMPLETED,
    INSUFFICIENT_SAMPLES,
    NO_RESPONSE,
    UNOBSERVABLE
}

/** Resultado neutro de `diagnostics-reading-v1`: apenas métricas factuais, sem score nem veredito. */
@Serializable
data class DiagnosticsReadingResult(
    val ruleVersion: String,
    val protocol: DiagnosticsProtocol,
    val status: DiagnosticsReadingStatus,
    val plannedCount: Int,
    val validCount: Int,
    val failureCount: Int,
    val timeoutCount: Int,
    val transportErrorCount: Int,
    val invalidResponseCount: Int,
    val p50Ms: Double? = null,
    val p95Ms: Double? = null,
    val minMs: Double? = null,
    val maxMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercentage: Double? = null,
    val jitterFormula: String,
    val p95MinSamples: Int
)

/** Contrato `diagnostics-reading-v1` (Decisão 178): leitura neutra para servidor, minha rede e internet. */
object DiagnosticsReading {
    const val VERSION = "diagnostics-reading-v1"
    const val MINIMUM_VALID_SAMPLES = 3
    const val MINIMUM_JITTER_SAMPLES = 2
    const val MINIMUM_P95_SAMPLES = 10
    const val JITTER_FORMULA = "mean_adjacent_rtt_diff_ms"

    fun evaluate(protocol: DiagnosticsProtocol, samples: List<ProbeSample>): DiagnosticsReadingResult {
        val ordered = samples.sortedBy { it.sequence }
        val validRtts = ArrayList<Double>(ordered.size)
        var timeoutCount = 0
        var transportErrorCount = 0
        var invalidResponseCount = 0

        for (sample in ordered) {
            when (sample.outcome) {
                ProbeOutcome.RECEIVED -> {
                    val rtt = sample.roundTripMilliseconds
                    if (rtt != null && rtt.isFinite() && rtt >= 0.0) {
                        validRtts += if (rtt == 0.0) 0.0 else rtt
                    } else {
                        invalidResponseCount += 1
                    }
                }
                ProbeOutcome.TIMEOUT -> timeoutCount += 1
                ProbeOutcome.TRANSPORT_ERROR -> transportErrorCount += 1
                ProbeOutcome.INVALID_RESPONSE -> invalidResponseCount += 1
            }
        }

        val plannedCount = ordered.size
        val validCount = validRtts.size
        val failureCount = timeoutCount + transportErrorCount + invalidResponseCount

        val status = when {
            plannedCount == 0 -> DiagnosticsReadingStatus.UNOBSERVABLE
            validCount == 0 -> DiagnosticsReadingStatus.NO_RESPONSE
            validCount < MINIMUM_VALID_SAMPLES -> DiagnosticsReadingStatus.INSUFFICIENT_SAMPLES
            else -> DiagnosticsReadingStatus.COMPLETED
        }

        return DiagnosticsReadingResult(
            ruleVersion = VERSION,
            protocol = protocol,
            status = status,
            plannedCount = plannedCount,
            validCount = validCount,
            failureCount = failureCount,
            timeoutCount = timeoutCount,
            transportErrorCount = transportErrorCount,
            invalidResponseCount = invalidResponseCount,
            p50Ms = if (validCount >= 1) QualityEvaluator.percentile(validRtts, 0.50) else null,
            p95Ms = if (validCount >= MINIMUM_P95_SAMPLES) QualityEvaluator.percentile(validRtts, 0.95) else null,
            minMs = if (validCount >= 1) validRtts.min() else null,
            maxMs = if (validCount >= 1) validRtts.max() else null,
            jitterMs = if (validCount >= MINIMUM_JITTER_SAMPLES) QualityEvaluator.averageAdjacentDifference(validRtts) else null,
            packetLossPercentage = if (plannedCount > 0) failureCount.toDouble() / plannedCount * 100.0 else null,
            jitterFormula = JITTER_FORMULA,
            p95MinSamples = MINIMUM_P95_SAMPLES
        )
    }
}
