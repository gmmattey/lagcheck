package com.lagcheck.android.widget

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.OfficialGameCatalog
import com.lagcheck.domain.presentation.ReadinessLanguage
import org.junit.Test

class WidgetPresentationTest {

    @Test
    fun `generic gaming maps to Teste Geral across all languages`() {
        assertThat(
            WidgetPresentation.displayGameTitle(OfficialGameCatalog.genericGaming.id, "Conexão Geral", ReadinessLanguage.PT_BR)
        ).isEqualTo("TESTE GERAL")
        assertThat(
            WidgetPresentation.displayGameTitle(OfficialGameCatalog.genericGaming.id, "Conexão Geral", ReadinessLanguage.EN)
        ).isEqualTo("GENERAL TEST")
        assertThat(
            WidgetPresentation.displayGameTitle(OfficialGameCatalog.genericGaming.id, "Conexão Geral", ReadinessLanguage.ES)
        ).isEqualTo("TEST GENERAL")
        assertThat(
            WidgetPresentation.displayGameTitle("valorant", "VALORANT", ReadinessLanguage.PT_BR)
        ).isEqualTo("VALORANT")
    }

    @Test
    fun `estimated platform labels distinguish mobile from console and pc`() {
        assertThat(WidgetPresentation.estimatedPlatformShortLabel("Mobile")).isNull()
        assertThat(WidgetPresentation.estimatedPlatformLongLabel("Mobile")).isEqualTo("Android")
        assertThat(WidgetPresentation.estimatedPlatformShortLabel("PlayStation")).isEqualTo("PS (est.)")
        assertThat(WidgetPresentation.estimatedPlatformLongLabel("PlayStation")).isEqualTo("PlayStation (est.)")
        assertThat(WidgetPresentation.estimatedPlatformShortLabel("Xbox")).isEqualTo("Xbox (est.)")
        assertThat(WidgetPresentation.estimatedPlatformShortLabel("PC")).isEqualTo("PC (est.)")
        assertThat(WidgetPresentation.estimatedPlatformShortLabel("Nintendo")).isEqualTo("Switch (est.)")
    }

    @Test
    fun `jitter and packet loss format dash when absent and real values when present`() {
        assertThat(WidgetPresentation.formattedJitter(null)).isEqualTo("—")
        assertThat(WidgetPresentation.formattedJitter(Double.NaN)).isEqualTo("—")
        assertThat(WidgetPresentation.formattedJitter(2.4)).isEqualTo("2ms")
        assertThat(WidgetPresentation.formattedPacketLoss(null, ReadinessLanguage.PT_BR)).isEqualTo("—")
        assertThat(WidgetPresentation.formattedPacketLoss(0.0, ReadinessLanguage.PT_BR)).isEqualTo("0%")
        assertThat(WidgetPresentation.formattedPacketLoss(1.5, ReadinessLanguage.PT_BR)).isEqualTo("1,5%")
        assertThat(WidgetPresentation.formattedPacketLoss(1.5, ReadinessLanguage.EN)).isEqualTo("1.5%")
    }

    @Test
    fun `launch uri is unique per game platform and timestamp`() {
        val stateA = WidgetSnapshotState(
            gameId = "valorant",
            gameName = "VALORANT",
            platform = "PC",
            declaredExternalLink = null,
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.READY.name,
            pingMs = 24.0,
            capturedAt = 1_700_000_000_000L
        )
        val stateB = stateA.copy(capturedAt = 1_700_000_060_000L)
        assertThat(WidgetPresentation.launchUriString(null)).isEqualTo("lagcheck://widget-launch/empty")
        assertThat(WidgetPresentation.launchUriString(stateA)).isNotEqualTo(WidgetPresentation.launchUriString(stateB))
    }
}
