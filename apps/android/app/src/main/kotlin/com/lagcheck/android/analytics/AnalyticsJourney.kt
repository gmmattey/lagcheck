package com.lagcheck.android.analytics

import java.util.UUID

/**
 * Correlaciona os eventos do início ao fim (Decisão 182), sem identificar ninguém: `journey_id`
 * vale para uma visita (renovado após 30 min sem eventos) e `attempt_id` para um teste. Os dois
 * são aleatórios e só existem em memória; o usuário continua sendo o id anônimo do Firebase.
 */
class AnalyticsJourney(
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString().replace("-", "").take(16) }
) {
    private class Attempt(val id: String, val mode: String?, val startedAt: Long) {
        var finished = false
        var viewed = false
        var requestedProtocol: Any? = null
    }

    private var journeyId = newId()
    private var lastEventAt: Long? = null
    private var check: Attempt? = null
    private var dx: Attempt? = null

    /** Devolve o evento com a correlação, ou `null` para desfecho ou resultado visto repetido. */
    @Synchronized
    fun enrich(payload: FirebaseAnalyticsPayload): FirebaseAnalyticsPayload? {
        val now = nowMillis()
        lastEventAt?.let {
            if (now - it > IDLE_LIMIT_MILLIS) {
                journeyId = newId()
                check = null
                dx = null
            }
        }
        lastEventAt = now

        val name = payload.name
        when (name) {
            "game_selected", "history_check_opened" -> check = null
            "lagcheck_started" -> check = Attempt(newId(), payload.parameters["test_mode"] as? String, now)
            "dx_check_started" -> dx = Attempt(newId(), null, now).also {
                it.requestedProtocol = payload.parameters["protocol"]
            }
        }

        val attempt = when {
            name.startsWith("dx_") -> dx
            name in CHECK_EVENTS -> check
            else -> null
        }
        val extra = mutableMapOf<String, Any>("journey_id" to journeyId)
        if (attempt != null) {
            extra["attempt_id"] = attempt.id
            attempt.mode?.let { extra["test_mode"] = it }
            if (name == "result_viewed") {
                if (attempt.viewed) return null
                attempt.viewed = true
            }
            if (name in TERMINAL_EVENTS) {
                if (attempt.finished) return null
                attempt.finished = true
                extra["duration_ms"] = (now - attempt.startedAt).coerceAtLeast(0)
                extra["outcome"] = outcomeOf(payload)
                attempt.requestedProtocol?.let { extra["requested_protocol"] = it }
            }
        }
        return payload.copy(parameters = payload.parameters + extra)
    }

    /** Desfecho comum aos dois funis; interrupção (segundo plano, troca de rede) não é cancelamento. */
    private fun outcomeOf(payload: FirebaseAnalyticsPayload): String = when (payload.name) {
        "lagcheck_completed" -> "valid"
        "lagcheck_inconclusive" ->
            if (payload.parameters["inconclusive_reason"] == "measurement_error") "failure" else "inconclusive"
        "lagcheck_cancelled" -> when (payload.parameters["cancellation_reason"]) {
            "user_cancelled" -> "cancelled"
            "error" -> "failure"
            else -> "interrupted"
        }
        else -> when (payload.parameters["outcome_status"]) {
            "completed" -> "valid"
            "cancelled" -> "cancelled"
            "no_response", "dns_failed" -> "failure"
            else -> "inconclusive"
        }
    }

    companion object {
        private const val IDLE_LIMIT_MILLIS = 30 * 60 * 1000L
        private val TERMINAL_EVENTS =
            setOf("lagcheck_completed", "lagcheck_inconclusive", "lagcheck_cancelled", "dx_check_completed")
        private val CHECK_EVENTS = setOf(
            "lagcheck_started", "lagcheck_completed", "lagcheck_inconclusive", "lagcheck_cancelled",
            "result_viewed", "details_viewed", "recommendations_viewed", "result_shared", "retest_started"
        )

        /** Uma jornada por processo, compartilhada com o receiver do lembrete. */
        val shared = AnalyticsJourney()
    }
}
