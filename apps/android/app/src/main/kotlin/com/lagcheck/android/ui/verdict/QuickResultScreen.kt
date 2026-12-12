package com.lagcheck.android.ui.verdict

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.components.LagCheckRouteMap
import com.lagcheck.android.ui.components.RouteMapSupport
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.components.map.RouteMapController
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.rules.CheckReadingResult
import kotlin.math.roundToInt

/**
 * Resultado da leitura rápida de 20 s (Decisão 168).
 * Sem nota, sem recomendação para Ranked, sem histórico e sem anúncio.
 */
@Composable
fun QuickResultScreen(
    game: CatalogGame,
    routeRegionId: String?,
    regionLabel: String,
    routeReading: CheckReadingResult?,
    wifiReading: CheckReadingResult?,
    isWiFi: Boolean,
    onStartCompleteCheck: () -> Unit,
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.sm))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = tr("Voltar"),
                    tint = LagCheckColors.TextPrimary
                )
            }

            Spacer(modifier = Modifier.width(LagCheckSpacing.space2))

            Text(
                text = listOf(game.name, effectiveRegion).filter { it.isNotBlank() }.joinToString(" · "),
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

        if (routeReading == null) {
            Text(
                text = tr("NÃO FOI POSSÍVEL MEDIR"),
                style = LagCheckTypography.VerdictHero.copy(fontSize = 38.sp, lineHeight = 40.sp),
                color = LagCheckColors.Inconclusive
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

            Text(
                text = tr("Poucas respostas para medir o ping."),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 17.sp, lineHeight = 24.sp),
                color = LagCheckColors.TextPrimary
            )

        } else {
            val typicalMs = routeReading.typical.roundToInt()
            val peakMs = routeReading.peak.roundToInt()

            Text(
                text = tr("LEITURA RÁPIDA").uppercase(AppLocale.javaLocale),
                style = LagCheckTypography.VerdictHero.copy(fontSize = 40.sp, lineHeight = 42.sp),
                color = LagCheckColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

            Text(
                text = trf("Leitura em repouso até %s.", effectiveRegion),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 17.sp, lineHeight = 24.sp),
                color = LagCheckColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space7))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
            ) {
                QuickMetricColumn(
                    value = typicalMs.toString(),
                    unit = "ms",
                    label = tr("PING TÍPICO"),
                    modifier = Modifier.weight(1f)
                )
                QuickMetricColumn(
                    value = peakMs.toString(),
                    unit = "ms",
                    label = tr("MAIOR PING"),
                    modifier = Modifier.weight(1f)
                )
            }

        }

        if (isWiFi) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LagCheckRadius.md))
                    .background(LagCheckColors.Surface)
                    .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3_5),
                verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
            ) {
                Text(
                    text = "Wi-Fi",
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextMuted
                )
                if (wifiReading != null) {
                    val wifiMin = wifiReading.minimum.roundToInt()
                    val wifiPeak = wifiReading.peak.roundToInt()
                    Text(
                        text = trf("Faixa observada: %d–%d ms", wifiMin, wifiPeak),
                        style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                        color = LagCheckColors.TextPrimary
                    )
                } else {
                    Text(
                        text = tr("Sem respostas locais suficientes"),
                        style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                        color = LagCheckColors.TextPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LagCheckRadius.md))
                .background(LagCheckColors.Surface)
                .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3_5),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
        ) {
            Text(
                text = tr("A rede ocupada não foi testada. Faça o Completo para avaliar a ranked."),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
        ) {
            PrimaryButton(
                text = tr("Fazer teste completo"),
                onClick = onStartCompleteCheck,
                height = 56.dp
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.md))
                    .background(LagCheckColors.Surface)
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr("Voltar"),
                    style = LagCheckTypography.CtaPrimary,
                    color = LagCheckColors.TextPrimary
                )
            }
        }

        if (RouteMapSupport.canDraw(routeRegionId)) {
            val regionId = routeRegionId!!
            val resultMap = remember(regionId) { RouteMapController() }
            LaunchedEffect(resultMap, routeReading?.typical) {
                RouteMapSupport.ensureUser(resultMap)
                resultMap.selectRegion(regionId, routeReading?.typical)
            }
            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
            LagCheckRouteMap(
                controller = resultMap,
                regionName = { effectiveRegion },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
            )
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space8))
    }
}

@Composable
private fun QuickMetricColumn(
    value: String,
    unit: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = value,
                style = LagCheckTypography.MetricHero,
                color = LagCheckColors.TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = unit,
                style = LagCheckTypography.MonoData.copy(fontSize = 15.sp, lineHeight = 18.sp),
                color = LagCheckColors.TextSecondary,
                maxLines = 1,
                modifier = Modifier.padding(bottom = 5.dp)
            )
        }
        Text(
            text = label,
            style = LagCheckTypography.MonoKicker.copy(fontSize = 11.sp),
            color = LagCheckColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
