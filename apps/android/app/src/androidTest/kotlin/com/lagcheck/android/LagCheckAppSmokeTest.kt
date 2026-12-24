package com.lagcheck.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.lagcheck.android.ui.onboarding.GamingOnboardingScreen
import com.lagcheck.domain.presentation.ReadinessLanguage
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Smoke tests instrumentados das jornadas principais (sem medição UDP externa).
 */
class LagCheckAppSmokeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun enterApp() {
        val skip = composeRule.onNodeWithTag("onboarding-skip")
        if (skip.isDisplayed()) skip.performClick()
    }

    @Test
    fun launchesHomeAndNavigatesAcrossAllFourTabs() {
        composeRule.onNodeWithText("Início").assertIsDisplayed()
        composeRule.onNodeWithText("Jogos").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("JOGOS").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Histórico").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("HISTÓRICO").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Voltar").performClick()

        composeRule.onNodeWithText("Raio-X").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("RAIO-X DA CONEXÃO").assertIsDisplayed()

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
        val general = composeRule.onNodeWithText("Fazer Teste Geral", ignoreCase = true)
        composeRule.waitUntil(timeoutMillis = 15_000) { general.isDisplayed() }
        general.assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithText("Início").assertIsDisplayed()
    }
}

class GamingWelcomeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun showsBothModesAndQuickAccessBeforeFinishing() {
        var dismissed = false
        rule.setContent { GamingOnboardingScreen(ReadinessLanguage.PT_BR) { dismissed = true } }
        rule.onNodeWithText("Pular").assertIsDisplayed()
        rule.onNodeWithTag("onboarding-next").performClick()
        rule.onNodeWithText("Rápido · 20 s").assertIsDisplayed()
        rule.onNodeWithText("Completo").assertIsDisplayed()
        rule.onNodeWithText("Pular").assertIsDisplayed()
        rule.onNodeWithTag("onboarding-next").performClick()
        rule.onNodeWithText("ACESSO RÁPIDO").assertIsDisplayed()
        rule.onNodeWithText("Pular").assertIsDisplayed()
        rule.onNodeWithTag("onboarding-back").performClick()
        rule.onNodeWithText("Completo").assertIsDisplayed()
        rule.onNodeWithTag("onboarding-next").performClick()
        rule.runOnIdle { check(!dismissed) }
        rule.onNodeWithTag("onboarding-understood").performClick()
        rule.runOnIdle { check(dismissed) }
    }

    @Test fun skipFromFirstPage() {
        var dismissed = false
        rule.setContent { GamingOnboardingScreen(ReadinessLanguage.EN) { dismissed = true } }
        rule.onNodeWithText("Skip").performClick()
        rule.runOnIdle { check(dismissed) }
    }

    @Test fun skipFromSecondPage() {
        var dismissed = false
        rule.setContent { GamingOnboardingScreen(ReadinessLanguage.ES) { dismissed = true } }
        rule.onNodeWithTag("onboarding-next").performClick()
        rule.onNodeWithText("Omitir").performClick()
        rule.runOnIdle { check(dismissed) }
    }
}
