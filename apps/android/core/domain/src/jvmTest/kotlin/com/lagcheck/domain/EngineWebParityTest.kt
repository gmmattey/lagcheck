package com.lagcheck.domain

import com.lagcheck.engine.LagCheckEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** O que o site pede ao motor para escolher a região e desistir de conexão morta como o app (`regional-selection-1` e `sample-quality-v3`). */
class EngineWebParityTest {
    private fun samples(vararg rtt: Int) = rtt.mapIndexed { i, ms -> """{"sequence":$i,"outcome":"RECEIVED","rttMs":$ms}""" }
        .joinToString(",", "[", "]")

    @Test
    fun picksTheNearestRegionThatAnsweredEnough() {
        val request = """{"candidates":["us-east-1","sa-east-1","eu-west-1"],"samples":{
            "us-east-1":${samples(130, 132, 131)},"sa-east-1":${samples(20, 22, 21)},"eu-west-1":${samples(5)}}}"""
        assertEquals("sa-east-1", LagCheckEngine.selectRegion(request))
        assertEquals("", LagCheckEngine.selectRegion("""{"candidates":["sa-east-1"],"samples":{}}"""))
    }

    @Test
    fun givesUpOnADeadConnectionLikeTheApp() {
        val lost = (0 until 6).joinToString(",", "[", "]") { """{"sequence":$it,"outcome":"TIMEOUT"}""" }
        assertTrue(LagCheckEngine.shouldAbortSampling(lost))
        assertFalse(LagCheckEngine.shouldAbortSampling(samples(20, 21, 22, 23, 24, 25)))
    }
}
