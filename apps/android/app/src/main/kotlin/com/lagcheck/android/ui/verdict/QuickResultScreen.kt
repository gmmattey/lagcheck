package com.lagcheck.android.ui.verdict

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.rules.CheckReadingResult
import kotlin.math.roundToInt

/**
 * Resultado da leitura rápida de 20 s (Decisão 168), na mesma estrutura do Completo:
 * sem veredito, nota, cor de status, recomendação para ranked, histórico ou anúncio.
 */
@Composable
fun QuickResultScreen(
    game: CatalogGame,
    platform: String,
    routeRegionId: String?,
    regionLabel: String,
    regionIsGameScope: Boolean,
    routeReading: CheckReadingResult?,
    wifiReading: CheckReadingResult?,
    isWiFi: Boolean,
    onStartCompleteCheck: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveRegion = regionLabel.ifBlank { tr("Região de referência") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
            .padding(horizontal = LagCheckSpacing.space6)
            .verticalScroll(rememberScrollState())
    ) {
        ResultTopBar(
            context = listOf(game.name, platform, regionLabel).filter { it.isNotBlank() }.joinToString(" · "),
            onClose = onClose
        )

        Spacer(modifier = Modifier.height(if (routeReading == null) LagCheckSpacing.space7 else LagCheckSpacing.space6))

        Text(
            text = if (routeReading == null) tr("— SEM MEDIÇÃO") else tr("LEITURA RÁPIDA"),
            style = LagCheckTypography.VerdictHero.copy(fontSize = 42.sp, lineHeight = 44.sp),
            color = if (routeReading == null) LagCheckColors.Inconclusive else LagCheckColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

        Text(
            text = if (routeReading == null) tr("Poucas respostas para medir o ping.")
            else trf("Só uma olhada no ping até %s.", effectiveRegion),
            style = LagCheckTypography.BodySemibold.copy(fontSize = 17.sp, lineHeight = 24.sp),
            color = LagCheckColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space7))

        // Só ping típico e maior ping: o Rápido não mede jitter nem perda.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
        ) {
            QuickMetric(routeReading?.typical, tr("PING TÍPICO"), Modifier.weight(1f))
            QuickMetric(routeReading?.peak, tr("MAIOR PING"), Modifier.weight(1f))
        }

        if (routeReading != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
            ResultFindingRow(
                text = tr("Jitter, perda e rede ocupada: só no Completo."),
                dotColor = LagCheckColors.TextMuted
            )
            Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
            RouteLimitCard(regionIsGameScope, effectiveRegion)
        }

        if (isWiFi) {
            Spacer(modifier = Modifier.height(if (routeReading == null) LagCheckSpacing.space5 else LagCheckSpacing.space3))
            WifiReadingCard(wifiReading)
        }

        if (routeReading == null) {
            Spacer(modifier = Modifier.height(if (isWiFi) LagCheckSpacing.space3 else LagCheckSpacing.space5))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LagCheckRadius.md))
                    .background(LagCheckColors.Surface)
                    .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3_5)
            ) {
                Text(
                    text = tr("Isso não diz nada sobre o servidor do jogo."),
                    style = LagCheckTypography.Subtext,
                    color = LagCheckColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
        ) {
            PrimaryButton(
                text = tr("FAZER TESTE COMPLETO"),
                onClick = onStartCompleteCheck,
                height = 56.dp
            )
            ResultSecondaryButton(text = tr("Testar de novo"), onClick = onRetry)
        }

        if (routeReading != null) {
            ResultRouteMap(routeRegionId, effectiveRegion, routeReading.typical)
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space8))
    }
}

/** Ausência de leitura vira "—" (nunca 0), falada como "sem dado" no TalkBack. */
@Composable
private fun QuickMetric(milliseconds: Double?, label: String, modifier: Modifier) {
    val value = milliseconds?.roundToInt()?.toString()
    val spoken = "$label, ${value?.let { "$it ms" } ?: tr("sem dado")}"
    HeroMetricColumn(
        value = value ?: "—",
        unit = "ms",
        label = label,
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken }
    )
}
