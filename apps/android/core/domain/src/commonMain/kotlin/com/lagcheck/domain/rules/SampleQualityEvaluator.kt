package com.lagcheck.domain.rules

import com.lagcheck.domain.model.InconclusiveReason
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample

data class SampleQualityAssessment(
    val shouldAbort: Boolean,
    val abortReason: InconclusiveReason?,
    val consecutiveTimeouts: Int,
    val earlyLossPercentage: Double,
    val ruleVersion: String = SampleQualityEvaluator.RULE_VERSION
)

/**
 * Watchdog determinístico (sample-quality-v3, Decisão 184). Evita fazer o jogador esperar a janela inteira por uma conexão morta.
 */
object SampleQualityEvaluator {
    const val RULE_VERSION = "sample-quality-v3"

    fun assess(samples: List<ProbeSample>): SampleQualityAssessment {
        if (samples.isEmpty()) return SampleQualityAssessment(false, null, 0, 0.0)
        val sorted = samples.sortedBy { it.sequence }

        var trailing = 0
        for (sample in sorted.asReversed()) {
            if (sample.outcome == ProbeOutcome.TIMEOUT ||
                sample.outcome == ProbeOutcome.TRANSPORT_ERROR ||
                sample.outcome == ProbeOutcome.INVALID_RESPONSE
            ) trailing += 1 else break
        }
        val nonReceived = sorted.count { it.outcome != ProbeOutcome.RECEIVED }
        val loss = nonReceived.toDouble() / sorted.size * 100.0

        // Contagens equivalentes em tempo às de 500 ms: 6 envios a 350 ms duram o mesmo que 4.
        val abort = (sorted.size <= 9 && trailing >= 6) ||
            (sorted.size in 9..14 && loss >= 70.0) ||
            trailing >= 9
        return SampleQualityAssessment(
            shouldAbort = abort,
            abortReason = if (abort) InconclusiveReason.POOR_SAMPLE_QUALITY else null,
            consecutiveTimeouts = trailing,
            earlyLossPercentage = loss
        )
    }
}
