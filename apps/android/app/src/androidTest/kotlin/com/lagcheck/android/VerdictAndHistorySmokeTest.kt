package com.lagcheck.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.ui.history.HistoryScreen
import com.lagcheck.android.ui.verdict.QuickResultScreen
import com.lagcheck.android.ui.verdict.VerdictScreen
import androidx.compose.material3.MaterialTheme
import com.lagcheck.domain.model.GameReadinessEvaluation
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.NetworkFinding
import com.lagcheck.domain.model.OfficialGameCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Smoke tests controlados para Veredito, estado inconclusivo/erro e Histórico.
 */
class VerdictAndHistorySmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersReadyVerdictAndTriggersActions() {
        var retried = false
        var openedDetails = false
        val evaluation = GameReadinessEvaluation(
            verdict = GameReadinessVerdict.READY,
            headline = "PRONTO PARA RANKED",
            subtitle = "Sua conexão está estável para jogar agora.",
            pingMs = 24.0,
            jitterMs = 2.0,
            packetLossPercentage = 0.0,
            worstSpikeMs = 31.0,
            isUnderLoadAffected = false,
            findings = emptyList(),
            platform = "Mobile",
            connectionType = "Wi-Fi",
            regionLabel = "São Paulo"
        )

        composeRule.setContent {
            MaterialTheme {
                VerdictScreen(
                    game = OfficialGameCatalog.genericGaming,
                    evaluation = evaluation,
                    routeRegionId = null,
                    onRetry = { retried = true },
                    onDetails = { openedDetails = true },
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithText("PRONTO PARA RANKED").assertIsDisplayed()
        composeRule.onNodeWithText("TESTAR DE NOVO").performClick()
        composeRule.onNodeWithText("Ver detalhes").performClick()
        assertTrue(retried)
        assertTrue(openedDetails)
    }

    @Test
    fun rendersInconclusiveVerdictSafely() {
        val evaluation = GameReadinessEvaluation(
            verdict = GameReadinessVerdict.INCONCLUSIVE,
            headline = "— INCONCLUSIVO",
            subtitle = "Não houve respostas suficientes para avaliar a conexão.",
            pingMs = null,
            jitterMs = null,
            packetLossPercentage = null,
            worstSpikeMs = null,
            isUnderLoadAffected = false,
            findings = emptyList(),
            platform = "Mobile",
            connectionType = "Wi-Fi"
        )

        composeRule.setContent {
            MaterialTheme {
                VerdictScreen(
                    game = OfficialGameCatalog.genericGaming,
                    evaluation = evaluation,
                    routeRegionId = null,
                    onRetry = {},
                    onDetails = {},
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithText("— INCONCLUSIVO").assertIsDisplayed()
        composeRule.onNodeWithText("TESTAR DE NOVO").assertIsDisplayed()
    }

    @Test
    fun quickResultWithoutReadingShowsDashesAndOffersRetryAndCompleteCheck() {
        var retried = false
        var complete = false
        composeRule.setContent {
            MaterialTheme {
                QuickResultScreen(
                    game = OfficialGameCatalog.genericGaming,
                    platform = "Mobile",
                    routeRegionId = "sa-east-1",
                    regionLabel = "São Paulo",
                    regionIsGameScope = false,
                    routeReading = null,
                    wifiReading = null,
                    isWiFi = false,
                    onStartCompleteCheck = { complete = true },
                    onRetry = { retried = true },
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithText("— SEM MEDIÇÃO").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("PING TÍPICO, sem dado").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("MAIOR PING, sem dado").assertIsDisplayed()
        composeRule.onNodeWithText("Testar de novo").performClick()
        composeRule.onNodeWithText("FAZER TESTE COMPLETO").performClick()
        composeRule.runOnIdle {
            assertTrue(retried)
            assertTrue(complete)
        }
    }

    @Test
    fun rendersSingleTestHeroWithoutDuplicationAndOpensDetails() {
        var selectedItem: CheckHistoryItem? = null
        val sample = historySample(
            id = "single-1",
            gameId = "fortnite",
            gameName = "Fortnite",
            timestamp = System.currentTimeMillis() - 60_000L,
            verdict = GameReadinessVerdict.CAUTION,
            pingMs = 16.0,
            worstSpikeMs = 82.0,
            idleSpikeCount = 2,
            validResponseCount = 12,
            latencySeries = List(12) { 16.0 } + List(12) { 40.0 },
            findings = listOf(
                NetworkFinding(
                    kind = NetworkFinding.Kind.LATENCY_SPIKES,
                    severity = NetworkFinding.Severity.WARNING,
                    label = "Picos intermitentes de latência"
                )
            )
        )

        composeRule.setContent {
            MaterialTheme {
                HistoryScreen(
                    catalogGames = listOf(com.lagcheck.domain.model.CatalogGame("fortnite", "Fortnite", "Online", drawableResName = "")),
                    historyItems = listOf(sample),
                    onBack = {},
                    onSelectCheck = { selectedItem = it },
                    onClearHistory = {},
                    onChooseGame = {},
                    routeRegionName = { if (it == "sa-east-1") "São Paulo" else it }
                )
            }
        }

        composeRule.onNodeWithText("HISTÓRICO").assertIsDisplayed()
        composeRule.onNodeWithText("CONDIÇÕES INSTÁVEIS").assertIsDisplayed()
        composeRule.onNodeWithText("PING DURANTE ESTE TESTE").assertIsDisplayed()
        composeRule.onNodeWithText("EVOLUÇÃO DA CONEXÃO").assertIsDisplayed()
        composeRule.onNodeWithText("ÚLTIMOS TESTES").assertDoesNotExist()
        composeRule.onNodeWithText("Ver detalhes").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(sample, selectedItem) }
    }

    @Test
    fun rendersInconclusiveHistoryWithoutFakeMetricsOrCurve() {
        var selectedItem: CheckHistoryItem? = null
        val inconclusive = historySample(
            id = "inc-1",
            gameId = "fortnite",
            gameName = "Fortnite",
            timestamp = System.currentTimeMillis() - 60_000L,
            verdict = GameReadinessVerdict.INCONCLUSIVE,
            pingMs = null,
            worstSpikeMs = null,
            validResponseCount = 2,
            latencySeries = listOf(88.0, 99.0)
        )

        composeRule.setContent {
            MaterialTheme {
                HistoryScreen(
                    catalogGames = emptyList(),
                    historyItems = listOf(inconclusive),
                    onBack = {},
                    onSelectCheck = { selectedItem = it },
                    onClearHistory = {},
                    onChooseGame = {}
                )
            }
        }

        composeRule.onNodeWithText("— INCONCLUSIVO").assertIsDisplayed()
        composeRule.onNodeWithText("PING DURANTE ESTE TESTE").assertDoesNotExist()
        composeRule.onNodeWithText("Ver detalhes").performClick()
        composeRule.runOnIdle { assertEquals(inconclusive, selectedItem) }
    }

    @Test
    fun rendersEvolutionFilterSeeAllAndMenuClearConfirmation() {
        var selectedItem: CheckHistoryItem? = null
        var cleared = false
        val now = System.currentTimeMillis()
        val items = listOf(
            historySample(id = "f4", gameId = "fortnite", gameName = "Fortnite", timestamp = now - 60_000L, pingMs = 16.0),
            historySample(id = "v1", gameId = "valorant", gameName = "Valorant", timestamp = now - 3_600_000L, pingMs = 24.0),
            historySample(id = "f3", gameId = "fortnite", gameName = "Fortnite", timestamp = now - 86_400_000L, pingMs = 20.0),
            historySample(id = "f2", gameId = "fortnite", gameName = "Fortnite", timestamp = now - 2 * 86_400_000L, pingMs = 25.0, verdict = GameReadinessVerdict.CAUTION),
            historySample(id = "f1", gameId = "fortnite", gameName = "Fortnite", timestamp = now - 3 * 86_400_000L, pingMs = 34.0)
        )

        composeRule.setContent {
            MaterialTheme {
                HistoryScreen(
                    catalogGames = emptyList(),
                    historyItems = items,
                    onBack = {},
                    onSelectCheck = { selectedItem = it },
                    onClearHistory = { cleared = true },
                    onChooseGame = {},
                    routeRegionName = { if (it == "sa-east-1") "São Paulo" else it }
                )
            }
        }

        composeRule.onNodeWithText("EVOLUÇÃO DA CONEXÃO").assertIsDisplayed()
        composeRule.onNodeWithText("14 dias").assertIsDisplayed()
        composeRule.onNodeWithText("3 de 4 testes").assertIsDisplayed()
        composeRule.onNodeWithText("sem alerta").assertIsDisplayed()
        composeRule.onNodeWithText("Comparar testes").assertIsDisplayed()
        composeRule.onNodeWithText("ÚLTIMOS TESTES").assertIsDisplayed()
        composeRule.onNodeWithText("Ver todos (5)").assertIsDisplayed().performClick()
        val list = composeRule.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Mostrar menos"))
        composeRule.onNodeWithText("Mostrar menos").assertIsDisplayed()
        list.performScrollToNode(hasText("Valorant"))

        // Tapping a row opens details without starting a check
        composeRule.onAllNodesWithText("Valorant").onFirst().performClick()
        composeRule.runOnIdle { assertEquals("v1", selectedItem?.id) }

        list.performScrollToNode(hasText("Filtrar"))
        composeRule.onNodeWithText("Filtrar").performClick()
        composeRule.onNodeWithText("Valorant (1)").performClick()
        composeRule.onNodeWithText("Comparar testes").assertDoesNotExist()
        list.performScrollToNode(hasText("Ver detalhes"))
        composeRule.onNodeWithText("Ver detalhes").assertIsDisplayed()

        // Clear via menu with confirmation
        composeRule.onNodeWithContentDescription("Opções do histórico").performClick()
        composeRule.onNodeWithText("Apagar histórico").performClick()
        composeRule.onNodeWithText("Apagar todo o histórico?").assertIsDisplayed()
        composeRule.onNodeWithText("Apagar").performClick()
        composeRule.runOnIdle { assertTrue(cleared) }
    }

    @Test
    fun emptyHistoryOpensGamePickerWithoutSelectingOrClearingATest() {
        var chosen = false
        composeRule.setContent {
            MaterialTheme {
                HistoryScreen(
                    catalogGames = emptyList(), historyItems = emptyList(), onBack = {},
                    onSelectCheck = { error("No test to select") },
                    onClearHistory = { error("Unexpected clear") },
                    onChooseGame = { chosen = true }
                )
            }
        }
        composeRule.onNodeWithText("Nenhum teste ainda").assertIsDisplayed()
        composeRule.onNodeWithText("Escolher jogo").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(chosen) }
    }

    private fun historySample(
        id: String,
        gameId: String,
        gameName: String,
        timestamp: Long,
        verdict: GameReadinessVerdict = GameReadinessVerdict.READY,
        pingMs: Double? = 22.0,
        worstSpikeMs: Double? = pingMs,
        idleSpikeCount: Int? = 0,
        validResponseCount: Int? = 30,
        latencySeries: List<Double> = emptyList(),
        findings: List<NetworkFinding> = emptyList()
    ) = CheckHistoryItem(
        id = id,
        gameId = gameId,
        gameName = gameName,
        platform = "Mobile",
        connectionType = "Wi-Fi",
        declaredExternalLink = null,
        profileRuleVersion = "readiness-v3.0",
        regionId = "sa-east-1",
        observedNetwork = "WIFI",
        validResponseCount = validResponseCount,
        timestamp = timestamp,
        verdict = verdict,
        score = if (verdict == GameReadinessVerdict.INCONCLUSIVE) 0 else 90,
        pingMs = pingMs,
        jitterMs = if (pingMs == null) null else 2.0,
        packetLossPercentage = if (pingMs == null) null else 0.0,
        worstSpikeMs = worstSpikeMs,
        primaryWeight = "Rota estável",
        suitableUses = emptyList(),
        latencySeries = latencySeries,
        findings = findings,
        idleP50 = pingMs,
        loadP50 = if (pingMs == null) null else pingMs + 4.0,
        idleSpikeCount = idleSpikeCount
    )
}
