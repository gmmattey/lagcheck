package com.lagcheck.android.ui.details

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.components.CollapsibleScreenTopBar
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.domain.model.GameReadinessVerdict
import kotlin.math.roundToInt

@Composable
fun CheckHistoryItemDetailsScreen(
    item: CheckHistoryItem,
    regionName: String = "",
    onRetry: (() -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormatted = AppLocale.dayAndClock(item.timestamp)
    val scrollState = rememberScrollState()
    val isHeaderCollapsed by remember { derivedStateOf { scrollState.value > 24 } }
    val isInconclusive = item.verdict == GameReadinessVerdict.INCONCLUSIVE
    // null quando a medição não guardou a contagem: nunca vira 0 na tela.
    val validResponses: Int? = item.validResponseCount
    val hasValidData = !isInconclusive && (validResponses == null || validResponses > 0)
    val effectiveRegion = regionName.ifBlank { tr("Região de referência") }

    fun formatMs(value: Double?): String = value?.let { "${it.roundToInt()} ms" } ?: "—"
    fun formatPercent(value: Double?): String {
        if (value == null) return "—"
        if (value <= 0.05) return "0%"
        return String.format(AppLocale.javaLocale, "%.1f%%", value)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        CollapsibleScreenTopBar(
            title = tr("Detalhes"),
            isCollapsed = isHeaderCollapsed,
            onBack = onClose
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = LagCheckSpacing.space6)
                .verticalScroll(scrollState)
        ) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

            if (isInconclusive) {
                // Abrir um inconclusivo pelo Histórico mostra primeiro manchete + ação, tabela técnica só abaixo.
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(LagCheckRadius.md))
                        .background(LagCheckColors.Surface)
                        .padding(LagCheckSpacing.space4_5),
                    verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                ) {
                    Text(
                        text = tr("— INCONCLUSIVO"),
                        style = LagCheckTypography.VerdictHero.copy(fontSize = 36.sp, lineHeight = 38.sp),
                        color = LagCheckColors.Inconclusive
                    )
                    Text(
                        text = trf("A rota até %s quase não respondeu. Sem nota desta vez.", effectiveRegion),
                        style = LagCheckTypography.BodySemibold,
                        color = LagCheckColors.TextPrimary
                    )
                    if (validResponses != null) {
                        Text(
                            text = trf("%d de %d respostas", validResponses, 30),
                            style = LagCheckTypography.MonoData,
                            color = LagCheckColors.TextSecondary
                        )
                    }
                    Text(
                        text = tr("Isso não diz nada sobre o servidor do jogo."),
                        style = LagCheckTypography.Subtext,
                        color = LagCheckColors.TextSecondary
                    )
                    if (onRetry != null) {
                        Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
                        PrimaryButton(
                            text = tr("TESTAR DE NOVO"),
                            onClick = onRetry,
                            height = 52.dp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
            }

            // Contexto disponível de modo compacto
            Column(verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)) {
                Text(
                    text = listOf(item.gameName, "Mobile", regionName, dateFormatted).filter { it.isNotBlank() }.joinToString(" · "),
                    style = LagCheckTypography.Subtext,
                    color = LagCheckColors.TextMuted
                )
                item.declaredExternalLink?.let { link ->
                    val linkLabel = if (link == "ETHERNET") tr("Cabo") else "Wi-Fi"
                    Text(
                        text = "$linkLabel (${tr("Informação declarada, nunca medida")})",
                        style = LagCheckTypography.Subtext,
                        color = LagCheckColors.TextMuted.copy(alpha = 0.7f)
                    )
                }
            }

            // Gráfico só aparece quando existe traçado real
            if (hasValidData && item.latencySeries.size >= 2) {
                Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
                HistoryLatencyChart(
                    series = item.latencySeries,
                    worstSpike = item.worstSpikeMs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(118.dp)
                )
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

            // Tabela técnica em um bloco único sem contorno
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(LagCheckRadius.md))
                    .background(LagCheckColors.Surface)
            ) {
                HistoryDetailRow(
                    label = if (item.idleP50 != null) tr("Ping P50 (Repouso)") else tr("Latência P50"),
                    value = if (hasValidData) formatMs(item.idleP50 ?: item.pingMs) else "—",
                    isLast = false
                )
                if (hasValidData) {
                    item.idleP95?.let { HistoryDetailRow(tr("Ping P95 (Repouso)"), formatMs(it), false) }
                    item.idleP99?.let { HistoryDetailRow(tr("Ping P99 (Repouso)"), formatMs(it), false) }
                    item.loadP50?.let { HistoryDetailRow(tr("Ping P50 (Carga)"), formatMs(it), false) }
                    item.loadP95?.let { HistoryDetailRow(tr("Ping P95 (Carga)"), formatMs(it), false) }
                    item.loadP99?.let { HistoryDetailRow(tr("Ping P99 (Carga)"), formatMs(it), false) }
                }
                HistoryDetailRow(
                    label = tr("Oscilação (Jitter)"),
                    value = if (hasValidData) formatMs(item.jitterMs) else "—",
                    isLast = false
                )
                HistoryDetailRow(
                    label = tr("Perda de Pacotes"),
                    value = if (hasValidData) formatPercent(item.packetLossPercentage) else "—",
                    isLast = false
                )
                item.idleSpikeCount?.let { count ->
                    HistoryDetailRow(
                        label = tr("Spikes (Repouso)"),
                        value = if (hasValidData) "$count" else "—",
                        isLast = false
                    )
                }
                val showScore = hasValidData
                HistoryDetailRow(
                    label = tr("Pior spike"),
                    value = if (hasValidData) formatMs(item.worstSpikeMs) else "—",
                    isLast = !showScore
                )
                if (showScore) {
                    HistoryDetailRow(
                        label = tr("SCORE"),
                        value = "${item.score}",
                        isLast = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space9))
        }
    }
}

@Composable
private fun HistoryDetailRow(
    label: String,
    value: String,
    isLast: Boolean
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3_5),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = LagCheckTypography.BodyMedium.copy(fontSize = 15.sp),
                color = LagCheckColors.TextSecondary
            )
            Text(
                text = value,
                fontFamily = LagCheckTypography.ChakraPetch,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                fontSize = 15.sp,
                color = if (value == "—") LagCheckColors.TextMuted else LagCheckColors.TextPrimary
            )
        }
        if (!isLast) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(LagCheckColors.BorderHairline)
            )
        }
    }
}

@Composable
private fun HistoryLatencyChart(
    series: List<Double>,
    worstSpike: Double?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface),
        contentAlignment = Alignment.Center
    ) {
        val points = series
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            val gridColor = LagCheckColors.BorderHairline
            drawLine(gridColor, Offset(0f, height * 0.25f), Offset(width, height * 0.25f), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, height * 0.50f), Offset(width, height * 0.50f), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, height * 0.75f), Offset(width, height * 0.75f), strokeWidth = 1f)

            val minVal = 15.0
            val maxVal = ((worstSpike ?: 50.0).coerceAtLeast(60.0)) * 1.15
            val range = maxVal - minVal

            val path = Path()
            val fillPath = Path()

            val stepX = width / (points.size - 1).coerceAtLeast(1)

            var spikeX = 0f
            var spikeY = 0f
            var maxP = 0.0

            points.forEachIndexed { index, value ->
                val x = index * stepX
                val normalizedY = 1f - ((value - minVal) / range).toFloat().coerceIn(0.05f, 0.95f)
                val y = normalizedY * height

                if (index == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, height)
                    fillPath.lineTo(x, y)
                } else {
                    path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }

                if (value >= maxP) {
                    maxP = value
                    spikeX = x
                    spikeY = y
                }
            }

            fillPath.lineTo(width, height)
            fillPath.close()

            drawPath(
                path = fillPath,
                color = LagCheckColors.Good.copy(alpha = 0.1f)
            )

            drawPath(
                path = path,
                color = LagCheckColors.Good,
                style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            if (spikeX > 0f) {
                drawCircle(
                    color = LagCheckColors.CoralWarning,
                    radius = 4.5f,
                    center = Offset(spikeX, spikeY)
                )
            }
        }
    }
}
