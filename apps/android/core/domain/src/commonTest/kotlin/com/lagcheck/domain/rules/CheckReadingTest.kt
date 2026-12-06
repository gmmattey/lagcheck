package com.lagcheck.domain.rules

import com.lagcheck.engine.LagCheckEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CheckReadingTest {
    @Test fun routeRequiresTwentyAcceptedResponses() {
        val short = List(19) { 12.0 }
        assertNull(CheckReading.evaluate(short + listOf(Double.NaN, -1.0, Double.POSITIVE_INFINITY)))
        assertEquals(CheckReadingResult(12.0, 12.0, 505.0, 20), CheckReading.evaluate(short + 505.0))
        assertEquals(20.0, LagCheckEngine.readingDurationSeconds())
    }

    @Test fun localRangeIsIndependentOfTheRoute() {
        assertNull(CheckReading.evaluate(listOf(2.0, 3.0), local = true))
        assertEquals(CheckReadingResult(4.5, 1.0, 9.0, 4),
            CheckReading.evaluate(listOf(6.0, 3.0, 9.0, 1.0), local = true))
        assertEquals("null", LagCheckEngine.checkReading("[1,2,3]", false))
        assertEquals("null", LagCheckEngine.checkReading("invalid", true))
    }
}
