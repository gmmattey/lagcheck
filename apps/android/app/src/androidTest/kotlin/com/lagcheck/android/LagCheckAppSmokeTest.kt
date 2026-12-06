package com.lagcheck.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

/**
 * Smoke tests instrumentados das jornadas principais (sem medição UDP externa).
 */
class LagCheckAppSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesHomeAndNavigatesAcrossAllFourTabs() {
        composeRule.onNodeWithText("Início").assertIsDisplayed()
        composeRule.onNodeWithText("Jogos").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("JOGOS").assertIsDisplayed()

        composeRule.onNodeWithText("Histórico").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("HISTÓRICO").assertIsDisplayed()

        composeRule.onNodeWithText("Ajustes").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("AJUSTES").assertIsDisplayed()

        composeRule.onNodeWithText("Início").performClick()
        composeRule.onNodeWithText("TESTAR AGORA").assertIsDisplayed()
    }

    @Test
    fun searchesAndSelectsGameFromGamesTab() {
        composeRule.onNodeWithText("Jogos").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("Fortnite")
        val result = composeRule.onNodeWithContentDescription("Fazer Check de Fortnite")
        result.assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Testar agora", ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").assertIsDisplayed().performClick()
        result.assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").assertDoesNotExist()
    }

    @Test
    fun homeShowsCompactFavoritesAndPopularesAboveFold() {
        composeRule.onNodeWithText("ACESSO RÁPIDO").assertIsDisplayed()
        composeRule.onNodeWithText("Adicionar jogo").assertIsDisplayed()
        composeRule.onNodeWithText("POPULARES").assertIsDisplayed()
    }

    @Test
    fun generalCheckFromHomeStartsAndCancelsCleanly() {
        composeRule.onNodeWithText("TESTAR AGORA").assertIsDisplayed().performClick()
        // A tela de medição/pré-leitura possui animação contínua; não usar waitForIdle().
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithText("Início").assertIsDisplayed()
    }

    @Test
    fun generalCheckFromGamesTabEmptySearchStartsAndCancelsCleanly() {
        composeRule.onNodeWithText("Jogos").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("zzzzznonexistent")
        val general = composeRule.onNodeWithText("Fazer Check Geral", ignoreCase = true)
        composeRule.waitUntil(timeoutMillis = 15_000) { general.isDisplayed() }
        general.assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithText("Início").assertIsDisplayed()
    }
}
