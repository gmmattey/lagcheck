package com.lagcheck.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Decisão 160 (só Android e iOS): a ponte JSON `LagCheckEngine.classifyIgdbSignals`
 * é o que o cliente Swift usa para chegar no `AutomaticProfileClassifier v1` — o
 * cliente Kotlin (Android) chama o classificador direto e não passa por aqui.
 * Estes testes cobrem só o round-trip JSON, não a regra de classificação em si
 * (isso já tem corpus próprio em `AutomaticProfileClassifierTest`).
 */
class LagCheckEngineClassifyIgdbSignalsTest {

    @Test
    fun classifiesEligibleSignalsAndReturnsCandidateProfilesAsJson() {
        val requestJson = """
            {"genres": ["shooter", "tactical"], "themes": ["warfare"], "keywords": ["competitive"],
             "isBaseGame": true, "onlineMax": 10, "onlineCoop": true}
        """.trimIndent()

        val responseJson = LagCheckEngine.classifyIgdbSignals(requestJson)

        assertTrue(responseJson.contains("\"eligible\":true"))
        assertTrue(responseJson.contains("BATTLE_ROYALE_COMPETITIVE"))
    }

    @Test
    fun ineligibleSignalsReturnEmptyCandidateProfiles() {
        val requestJson = """{"isBaseGame": true}"""

        val responseJson = LagCheckEngine.classifyIgdbSignals(requestJson)

        assertTrue(responseJson.contains("\"eligible\":false"))
        assertTrue(responseJson.contains("\"candidateProfiles\":[]"))
    }

    @Test
    fun malformedJsonNeverThrowsAlwaysReturnsAnErrorPayload() {
        val responseJson = LagCheckEngine.classifyIgdbSignals("isso nao e json")
        assertTrue(responseJson.contains("\"error\""))
    }

    @Test
    fun ambiguousSignalsNeverExposeASingleWrongProfile() {
        // Minecraft-like: nenhum sinal competitivo/MOBA -> os três perfis, sem primaryProfile.
        val requestJson = """{"genres": ["simulator"], "isBaseGame": true, "onlineMax": 2}"""

        val responseJson = LagCheckEngine.classifyIgdbSignals(requestJson)

        assertTrue(responseJson.contains("\"eligible\":true"))
        assertEquals(3, Regex("BATTLE_ROYALE_COMPETITIVE|MOBILE_REALTIME|CASUAL_REALTIME").findAll(responseJson).count())
        assertTrue(responseJson.contains("\"primaryProfile\":null"))
    }
}
