package com.lagcheck.android.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnalyticsJourneyTest {
    private var now = 0L
    private var ids = 0
    private val journey = AnalyticsJourney(nowMillis = { now }, newId = { "id${ids++}" })

    private fun send(name: String, vararg parameters: Pair<String, Any>) =
        journey.enrich(FirebaseAnalyticsPayload(name, mapOf(*parameters)))

    @Test
    fun attemptTiesStartToResultAndAllowsOneOutcome() {
        val selected = send("game_selected")!!.parameters
        val started = send("lagcheck_started", "test_mode" to "quick")!!.parameters
        now = 4_000
        val completed = send("lagcheck_completed")!!.parameters
        val viewed = send("result_viewed")!!.parameters

        assertEquals(selected["journey_id"], viewed["journey_id"])
        assertNull(selected["attempt_id"])
        assertEquals(started["attempt_id"], completed["attempt_id"])
        assertEquals(started["attempt_id"], viewed["attempt_id"])
        assertEquals("quick", completed["test_mode"])
        assertEquals(4_000L, completed["duration_ms"])
        assertNull(send("lagcheck_cancelled"))
    }

    @Test
    fun idleGapOpensNewJourney() {
        val first = send("game_selected")!!.parameters["journey_id"]
        now = 31 * 60 * 1000L
        assertNotEquals(first, send("game_selected")!!.parameters["journey_id"])
    }
}
