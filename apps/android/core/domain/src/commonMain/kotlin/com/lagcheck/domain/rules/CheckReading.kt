package com.lagcheck.domain.rules

import com.lagcheck.domain.model.ProbeAcceptancePolicy
import kotlinx.serialization.Serializable

/** Decisão 168. Apenas respostas aceitas na janela. Sem previsão, score ou veredito. */
@Serializable
data class CheckReadingResult(
    val typical: Double, val minimum: Double, val peak: Double, val count: Int
)

object CheckReading {
    const val VERSION = "check-reading-v1"
    const val DURATION_MILLIS = 20_000L
    private const val MINIMUM_LOCAL_RESPONSES = 3

    fun evaluate(milliseconds: List<Double>, local: Boolean = false): CheckReadingResult? {
        val valid = milliseconds.filter { it.isFinite() && it >= 0.0 }
        val required = if (local) MINIMUM_LOCAL_RESPONSES else ProbeAcceptancePolicy.MINIMUM_VALID_RESPONSES
        if (valid.size < required) return null
        return CheckReadingResult(
            typical = QualityEvaluator.percentile(valid, 0.5),
            minimum = valid.min(), peak = valid.max(), count = valid.size
        )
    }
}
