package com.lagcheck.android.ui.verdict

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.ui.components.LagCheckRouteMap
import com.lagcheck.android.ui.components.RouteMapSupport
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.map.RouteMapController
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.domain.rules.CheckReadingResult
import kotlin.math.roundToInt

// Peças comuns aos resultados do Completo e do Rápido: os dois usam a mesma estrutura.

/** Voltar à esquerda e contexto (jogo · plataforma · região) à direita. */
@Composable
internal fun ResultTopBar(context: String, onClose: () -> Unit) {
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
            text = context,
            style = LagCheckTypography.MonoData,
            color = LagCheckColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Métrica grande; sem dado mostra "—" apagado e sem unidade. */
@Composable
internal fun HeroMetricColumn(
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
                color = if (value == "—") LagCheckColors.TextMuted else LagCheckColors.TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (value != "—") {
                Text(
                    text = unit,
                    style = LagCheckTypography.MonoData.copy(fontSize = 15.sp, lineHeight = 18.sp),
                    color = LagCheckColors.TextSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }
        }
        Text(
            text = label,
            style = LagCheckTypography.MonoKicker.copy(fontSize = 11.sp),
            color = LagCheckColors.TextMuted,
            maxLines = 1
        )
    }
}

@Composable
internal fun ResultFindingRow(text: String, dotColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = text,
            style = LagCheckTypography.BodyMedium.copy(fontSize = 16.sp),
            color = LagCheckColors.TextPrimary
        )
    }
}

/** Limite da medição: qual região e o que ela não representa. */
@Composable
internal fun RouteLimitCard(regionIsGameScope: Boolean, region: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3_5),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
    ) {
        Text(
            text = if (regionIsGameScope) trf("Região do jogo (estimativa) · %s", region)
            else trf("Rota de referência · %s", region),
            style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
            color = LagCheckColors.TextPrimary
        )
        Text(
            text = tr("Mede o caminho do seu celular até a região. Não é o servidor da partida."),
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextSecondary
        )
    }
}

/** Leitura local do Wi-Fi, separada do ping da rota. */
@Composable
internal fun WifiReadingCard(wifiReading: CheckReadingResult?) {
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
            val minMs = wifiReading.minimum.roundToInt()
            val peakMs = wifiReading.peak.roundToInt()
            val variationMs = (wifiReading.peak - wifiReading.minimum).coerceAtLeast(0.0).roundToInt()
            Text(
                text = trf("Faixa observada: %d–%d ms", minMs, peakMs),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                color = LagCheckColors.TextPrimary
            )
            Text(
                text = trf("Variação de %d ms em %d consultas locais, separada do ping da rota.", variationMs, wifiReading.count),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
        } else {
            Text(
                text = tr("Sem respostas locais suficientes"),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                color = LagCheckColors.TextPrimary
            )
            Text(
                text = tr("Não foi possível avaliar o Wi-Fi."),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
        }
    }
}

@Composable
internal fun ResultSecondaryButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = LagCheckTypography.CtaPrimary,
            color = LagCheckColors.TextPrimary
        )
    }
}

/** Mapa da rota medida, com o respiro acima; não ocupa espaço quando a região não tem ponto. */
@Composable
internal fun ResultRouteMap(routeRegionId: String?, regionName: String, pingMs: Double?) {
    if (routeRegionId == null || !RouteMapSupport.canDraw(routeRegionId)) return
    val resultMap = remember(routeRegionId) { RouteMapController() }
    LaunchedEffect(resultMap, pingMs) {
        RouteMapSupport.ensureUser(resultMap)
        resultMap.selectRegion(routeRegionId, pingMs)
    }
    Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
    LagCheckRouteMap(
        controller = resultMap,
        regionName = { regionName },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
    )
}
