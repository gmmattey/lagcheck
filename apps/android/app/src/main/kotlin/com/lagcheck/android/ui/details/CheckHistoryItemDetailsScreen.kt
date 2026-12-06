package com.lagcheck.android.ui.details

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
                        text = if (validResponses == 0) {
                            trf("A rota até %s não respondeu. Sem nota desta vez.", effectiveRegion)
                        } else {
                            trf("A rota até %s quase não respondeu. Sem nota desta vez.", effectiveRegion)
                        },
                        style = LagCheckTypography.BodySemibold,
                        color = LagCheckColors.TextPrimary
                    )
                    if (validResponses != null) {
                        Text(
                            text = if (validResponses == 0) tr("0 respostas válidas") else trf("%d respostas válidas", validResponses),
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
                    text = listOf(item.gameName, item.platform, regionName, dateFormatted).filter { it.isNotBlank() }.joinToString(" · "),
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
                    label = if (item.idleP50 != null) tr("Repouso · ping típico") else tr("Ping típico"),
                    value = if (hasValidData) formatMs(item.idleP50 ?: item.pingMs) else "—",
                    isLast = false
                )
                if (hasValidData) {
                    item.idleP95?.let { HistoryDetailRow(tr("Repouso · 95% das respostas até"), formatMs(it), false) }
                    item.idleP99?.let { HistoryDetailRow(tr("Repouso · 99% das respostas até"), formatMs(it), false) }
                    item.loadP50?.let { HistoryDetailRow(tr("Carga · ping típico"), formatMs(it), false) }
                    item.loadP95?.let { HistoryDetailRow(tr("Carga · 95% das respostas até"), formatMs(it), false) }
                    item.loadP99?.let { HistoryDetailRow(tr("Carga · 99% das respostas até"), formatMs(it), false) }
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
                        label = tr("Picos em repouso"),
                        value = if (hasValidData) "$count" else "—",
                        isLast = false
                    )
                }
                val showScore = hasValidData
                HistoryDetailRow(
                    label = tr("Maior pico"),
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
    val points = series
    val rawMax = maxOf(points.maxOrNull() ?: 0.0, worstSpike ?: 0.0) * 1.15
    val topMs = (((rawMax + 9.0) / 10.0).toInt() * 10).coerceAtLeast(20)
    val midMs = topMs / 2
    val maxVal = topMs.toDouble()

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space2)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(end = LagCheckSpacing.space2),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = "$topMs ms",
                style = LagCheckTypography.MonoSmall.copy(fontSize = 10.sp),
                color = LagCheckColors.TextMuted
            )
            Text(
                text = "$midMs ms",
                style = LagCheckTypography.MonoSmall.copy(fontSize = 10.sp),
                color = LagCheckColors.TextMuted
            )
            Text(
                text = "0 ms",
                style = LagCheckTypography.MonoSmall.copy(fontSize = 10.sp),
                color = LagCheckColors.TextMuted
            )
        }

        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            val width = size.width
            val height = size.height
            val padY = 6.dp.toPx()
            val chartH = (height - padY * 2f).coerceAtLeast(1f)

            val gridColor = LagCheckColors.BorderHairline
            drawLine(gridColor, Offset(0f, padY), Offset(width, padY), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, padY + chartH * 0.50f), Offset(width, padY + chartH * 0.50f), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, padY + chartH), Offset(width, padY + chartH), strokeWidth = 1f)

            val path = Path()
            val fillPath = Path()

            val stepX = width / (points.size - 1).coerceAtLeast(1)

            var spikeX = 0f
            var spikeY = 0f
            var maxP = -1.0

            points.forEachIndexed { index, value ->
                val x = index * stepX
                val fraction = (value / maxVal).toFloat().coerceIn(0f, 1f)
                val y = padY + chartH * (1f - fraction)

                if (index == 0) {
                    path.moveTo(x, y)
                    fillPath.moveTo(x, padY + chartH)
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

            fillPath.lineTo(width, padY + chartH)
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
