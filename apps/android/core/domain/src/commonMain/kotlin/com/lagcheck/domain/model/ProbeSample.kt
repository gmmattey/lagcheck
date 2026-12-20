package com.lagcheck.domain.model

enum class ProbeOutcome { RECEIVED, TIMEOUT, TRANSPORT_ERROR, INVALID_RESPONSE }

/**
 * Amostra já classificada pelo transporte. Port de `ProbeSample` (Swift).
 * `arrivalIndex` é a ordem de chegada; `sequence` é a ordem de envio (RFC 4737).
 */
data class ProbeSample(
    val sequence: Int,
    val roundTripMilliseconds: Double? = null,
    val outcome: ProbeOutcome,
    val arrivalIndex: Int? = null,
    /** Porta de origem na sondagem sob carga (Decisão 185). O jitter só compara envios da mesma porta. */
    val lane: Int = 0
) {
    val isValidResponse: Boolean
        get() = outcome == ProbeOutcome.RECEIVED && roundTripMilliseconds != null
}

object ProbeAcceptancePolicy {
    const val PLANNED_PROBE_COUNT = 60
    const val SEND_INTERVAL_MILLIS = 350L
    const val SEND_WINDOW_MILLIS = 21_000L
    const val TIMEOUT_MILLIS = 2_000L
    const val CLOSURE_MILLIS = 23_000L
    const val MINIMUM_VALID_RESPONSES = 20

    /** Sob carga (Decisão 185): portas em paralelo, cada uma no ritmo de [SEND_INTERVAL_MILLIS]. */
    const val LOAD_PORT_COUNT = 20

    /** Duração do download na fase de carga e teto de dados por teste (Decisão 186). */
    const val LOAD_WINDOW_MILLIS = 10_000L
    const val LOAD_WIFI_MAX_BYTES = 300L * 1024 * 1024
    const val LOAD_CELLULAR_MAX_BYTES = 50L * 1024 * 1024

    /** Se o download acabar antes, a fase de carga completa este número de envios. */
    const val LOAD_MINIMUM_PROBES = 30

    /** Classifica somente tempo. A correlação do payload pertence ao transporte. */
    fun outcome(sentAtSeconds: Double, receivedAtSeconds: Double): ProbeOutcome {
        val elapsed = receivedAtSeconds - sentAtSeconds
        return if (elapsed >= 0 && elapsed < TIMEOUT_MILLIS / 1000.0 && receivedAtSeconds <= CLOSURE_MILLIS / 1000.0)
            ProbeOutcome.RECEIVED else ProbeOutcome.TIMEOUT
    }
}

/**
 * Série reduzida para gráfico: a fase sob carga pode ter centenas de envios (Decisão 185) e, sem isso,
 * espremeria o repouso no desenho. Não use em cálculo de métrica.
 */
fun List<ProbeSample>.thinnedForDisplay(maximum: Int = ProbeAcceptancePolicy.PLANNED_PROBE_COUNT): List<ProbeSample> =
    if (size <= maximum) this else List(maximum) { this[(it.toLong() * size / maximum).toInt()] }
