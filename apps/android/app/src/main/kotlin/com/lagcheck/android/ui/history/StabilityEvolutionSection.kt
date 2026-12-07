package com.lagcheck.android.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.rowDivider
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.NetworkFinding
import com.lagcheck.domain.rules.StabilitySummaryEvaluator
import com.lagcheck.domain.rules.StabilitySummaryEvaluator.MetricTone
import com.lagcheck.domain.rules.StabilitySummaryEvaluator.Point
import com.lagcheck.domain.rules.StabilitySummaryEvaluator.RingMetric
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Cartão único do último teste quando há menos de 3 medições comparáveis (Decisão 167).
 */
@Composable
internal fun SingleTestHeroCard(
    item: CheckHistoryItem,
    regionName: (String) -> String,
    onOpenDetails: (CheckHistoryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(LagCheckRadius.md)
    val inconclusive = isInconclusiveItem(item)
    val verdictColor = historyVerdictColor(item.verdict)
    val verdictTitle = historyVerdictHeadline(item.verdict)
    val restSeries = remember(item) { extractRestLatencySeries(item) }
    val provenSpike = remember(item) { hasProvenLatencySpike(item) }
    val explanation = buildSingleTestExplanation(item = item, inconclusive = inconclusive, provenSpike = provenSpike, regionName = regionName)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 4.dp, shape = cardShape)
            .clip(cardShape)
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space4_5)
    ) {
        Text(
            text = localizedGameTitle(item.gameId, item.gameName),
            style = LagCheckTypography.BodySemibold,
            color = LagCheckColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))

        Text(
            text = verdictTitle,
            style = LagCheckTypography.VerdictHero.copy(
                fontSize = 28.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.6).sp
            ),
            color = verdictColor
        )

        if (explanation != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
            Text(
                text = explanation,
                style = LagCheckTypography.BodyMedium,
                color = LagCheckColors.TextPrimary.copy(alpha = 0.9f)
            )
        }

        if (inconclusive && item.validResponseCount != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
            Text(
                text = if (item.validResponseCount == 0) {
                    tr("0 respostas válidas")
                } else {
                    trf("%d respostas válidas", item.validResponseCount)
                },
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.TextSecondary
            )
        }

        if (restSeries.size >= 2) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space4))
            Text(
                text = tr("PING DURANTE ESTE TESTE"),
                style = LagCheckTypography.MonoKicker,
                color = LagCheckColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
            AmberRestLatencyChart(
                series = restSeries,
                showPeakHighlight = provenSpike,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
            )
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Começo"),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextSecondary
                )
                Text(
                    text = tr("Fim"),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(LagCheckRadius.sm))
                .clickable { onOpenDetails(item) }
                .padding(vertical = LagCheckSpacing.space2),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Ver detalhes"),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 15.sp),
                color = LagCheckColors.AccentPrimaryLight
            )
            HistoryChevronRight(color = LagCheckColors.TextSecondary)
        }
    }
}

@Composable
private fun AmberRestLatencyChart(
    series: List<Double>,
    showPeakHighlight: Boolean,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val chartDescription = tr("Gráfico de ping durante o teste")
    val labelStyle = LagCheckTypography.MonoSmall.copy(
        color = LagCheckColors.SemanticCaution,
        fontSize = 11.sp
    )
    val guideColor = LagCheckColors.BorderHairline
    val lineColor = LagCheckColors.SemanticCaution

    Canvas(
        modifier = modifier.semantics { contentDescription = chartDescription }
    ) {
        if (series.size < 2 || size.width <= 16f || size.height <= 16f) return@Canvas

        val padX = 8.dp.toPx()
        val padTop = if (showPeakHighlight) 16.dp.toPx() else 8.dp.toPx()
        val padBottom = 6.dp.toPx()
        val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
        val usableH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f)
        for (fraction in floatArrayOf(0f, 0.5f, 1f)) {
            val yLine = padTop + usableH * fraction
            drawLine(
                color = guideColor,
                start = Offset(padX, yLine),
                end = Offset(size.width - padX, yLine),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect
            )
        }

        val minVal = series.minOrNull() ?: 0.0
        val maxVal = series.maxOrNull() ?: 0.0
        val span = maxOf(maxVal - minVal, 10.0)
        val baseline = maxOf(0.0, minVal - span * 0.15)
        val top = maxVal + span * 0.12
        val effectiveSpan = maxOf(top - baseline, 1.0)

        val points = ArrayList<Offset>(series.size)
        var peakIndex = 0
        var peakValue = Double.NEGATIVE_INFINITY
        series.forEachIndexed { index, value ->
            val x = padX + usableW * (index.toFloat() / (series.size - 1).toFloat())
            val normY = ((value - baseline) / effectiveSpan).toFloat().coerceIn(0f, 1f)
            val y = padTop + usableH * (1f - normY)
            points.add(Offset(x, y))
            if (value >= peakValue) {
                peakValue = value
                peakIndex = index
            }
        }

        val linePath = Path()
        val fillPath = Path()
        points.forEachIndexed { index, pt ->
            if (index == 0) {
                linePath.moveTo(pt.x, pt.y)
                fillPath.moveTo(pt.x, padTop + usableH)
                fillPath.lineTo(pt.x, pt.y)
            } else {
                linePath.lineTo(pt.x, pt.y)
                fillPath.lineTo(pt.x, pt.y)
            }
        }
        fillPath.lineTo(points.last().x, padTop + usableH)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.25f),
                    Color.Transparent
                ),
                startY = padTop,
                endY = padTop + usableH
            )
        )

        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        if (showPeakHighlight) {
            val peakPoint = points[peakIndex]
            drawCircle(
                color = lineColor,
                radius = 3.5.dp.toPx(),
                center = peakPoint
            )
            val peakLabel = trf("%d ms", peakValue.roundToInt())
            val measured = textMeasurer.measure(peakLabel, style = labelStyle)
            val labelX = (peakPoint.x - measured.size.width - 8.dp.toPx())
                .coerceIn(padX, (size.width - measured.size.width - padX).coerceAtLeast(padX))
            val labelY = (peakPoint.y - measured.size.height / 2f)
                .coerceIn(0f, (size.height - measured.size.height).coerceAtLeast(0f))
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(labelX, labelY)
            )
        }
    }
}

/**
 * Barra de progresso de 3 segmentos para destravar a evolução (Decisão 167).
 */
@Composable
internal fun EvolutionProgressSection(
    comparableCount: Int,
    missingComparableCount: Int,
    networkType: String?,
    regionId: String?,
    regionName: (String) -> String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
        ) {
            for (index in 0 until StabilitySummaryEvaluator.MINIMUM_COMPARABLE_CHECKS) {
                val filled = index < comparableCount
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(LagCheckRadius.pill))
                        .background(if (filled) LagCheckColors.AccentPrimary else LagCheckColors.Panel)
                )
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

        val missingSentence = if (missingComparableCount == 1) {
            tr("Falta 1 teste para ver a evolução.")
        } else {
            trf("Faltam %d testes para ver a evolução.", missingComparableCount)
        }
        val netLabel = networkDisplayLabel(networkType)
        val regLabel = regionId?.takeIf { it.isNotBlank() }?.let(regionName)?.takeIf { it.isNotBlank() }
        val contextSentence = when {
            netLabel != null && regLabel != null -> trf("Use %s e mantenha a região %s.", netLabel, regLabel)
            netLabel != null -> trf("Mantenha a rede %s.", netLabel)
            regLabel != null -> trf("Mantenha a região %s.", regLabel)
            else -> null
        }

        Text(
            text = listOfNotNull(missingSentence, contextSentence).joinToString(" "),
            style = LagCheckTypography.BodyMedium,
            color = LagCheckColors.TextSecondary
        )
    }
}

/**
 * Cartão de evolução aberto no topo quando há 3+ medições comparáveis (Decisão 167).
 */
@Composable
internal fun EvolutionReadyCard(
    summary: StabilitySummaryEvaluator.Result,
    prioritizedGameName: String?,
    entries: List<CheckHistoryItem>,
    onSelectCheck: (CheckHistoryItem) -> Unit,
    onOpenCompare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(LagCheckRadius.md)
    val scopeTitle = prioritizedGameName?.let { localizedGameTitle(gameId = "", gameName = it) } ?: tr("Conexão Geral")
    val eyebrow = "${scopeTitle.uppercase(AppLocale.javaLocale)} · ${tr("PING POR TESTE (MS)")}"

    val statusPhrase = tr("sem alerta")
    val statusColor = if (summary.headlineKey == "stability.headline.stable") LagCheckColors.Good else LagCheckColors.TextPrimary

    val latestItem = remember(summary.latest, entries) {
        summary.latest?.let { findHistoryItemForPoint(it, entries) }
    }
    val deltaDescription = remember(summary, latestItem, AppLocale.language) {
        buildEvolutionSummarySentence(summary, latestItem)
    }

    val a11ySummary = buildString {
        append(trf("%d de %d testes", summary.readyCount, summary.totalComparableCount))
        append(" ")
        append(statusPhrase)
        deltaDescription?.let {
            append(". ")
            append(it)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 4.dp, shape = cardShape)
            .clip(cardShape)
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space4_5)
            .semantics(mergeDescendants = false) { contentDescription = a11ySummary }
    ) {
        Text(
            text = eyebrow,
            style = LagCheckTypography.MonoKicker,
            color = LagCheckColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

        Text(
            text = trf("%d de %d testes", summary.readyCount, summary.totalComparableCount),
            style = LagCheckTypography.VerdictHero.copy(
                fontSize = 26.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.5).sp
            ),
            color = LagCheckColors.TextPrimary
        )
        Text(
            text = statusPhrase,
            style = LagCheckTypography.VerdictHero.copy(
                fontSize = 26.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.5).sp
            ),
            color = statusColor
        )

        if (deltaDescription != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
            Text(
                text = deltaDescription,
                style = LagCheckTypography.BodyMedium,
                color = LagCheckColors.TextSecondary
            )
        }

        if (summary.points.isNotEmpty()) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space4))
            StabilityPurpleTrendChart(
                points = summary.points,
                onTapPoint = { pt ->
                    findHistoryItemForPoint(pt, entries)?.let(onSelectCheck)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
            )
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatAxisDate(summary.points.first().capturedAtEpochMs),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextSecondary
                )
                Text(
                    text = formatAxisEndDate(summary.points.last().capturedAtEpochMs),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextSecondary
                )
            }
        }

        if (summary.inconclusiveCount > 0) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
            Text(
                text = if (summary.inconclusiveCount == 1) {
                    tr("1 inconclusivo")
                } else {
                    trf("%d inconclusivos", summary.inconclusiveCount)
                },
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.TextTertiary
            )
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(LagCheckRadius.sm))
                .clickable { onOpenCompare() }
                .padding(vertical = LagCheckSpacing.space2),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Comparar testes"),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 15.sp),
                color = LagCheckColors.AccentPrimaryLight
            )
            HistoryChevronRight(color = LagCheckColors.TextSecondary)
        }
    }
}

@Composable
private fun StabilityPurpleTrendChart(
    points: List<Point>,
    onTapPoint: (Point) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val hitRadiusPx = with(density) { 28.dp.toPx() }
    val chartDescription = tr("Gráfico de ping por teste")
    val guideColor = LagCheckColors.BorderHairline
    val lineColor = LagCheckColors.AccentPrimaryLight
    val areaColor = LagCheckColors.AccentPrimary
    val labelStyle = LagCheckTypography.MonoSmall.copy(
        color = LagCheckColors.TextSecondary,
        fontSize = 11.sp
    )
    val lastLabelStyle = LagCheckTypography.MonoSmall.copy(
        color = LagCheckColors.TextPrimary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold
    )
    val coords = remember(points) { mutableListOf<Offset>() }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = chartDescription }
            .pointerInput(points) {
                detectTapGestures { tap ->
                    if (coords.isEmpty()) return@detectTapGestures
                    var bestIdx = -1
                    var bestDist = Float.MAX_VALUE
                    coords.forEachIndexed { idx, pos ->
                        val d = hypot(tap.x - pos.x, tap.y - pos.y)
                        if (d <= hitRadiusPx && d < bestDist) {
                            bestDist = d
                            bestIdx = idx
                        }
                    }
                    if (bestIdx >= 0) {
                        onTapPoint(points[bestIdx])
                    }
                }
            }
    ) {
        coords.clear()
        if (points.isEmpty() || size.width <= 16f || size.height <= 16f) return@Canvas

        val padX = 14.dp.toPx()
        val padTop = 22.dp.toPx()
        val padBottom = 10.dp.toPx()
        val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
        val usableH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f)
        for (fraction in floatArrayOf(0f, 0.5f, 1f)) {
            val yLine = padTop + usableH * fraction
            drawLine(
                color = guideColor,
                start = Offset(padX, yLine),
                end = Offset(size.width - padX, yLine),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect
            )
        }

        val minPing = points.minOf { it.pingMs }
        val maxPing = points.maxOf { it.pingMs }
        val span = maxOf(maxPing - minPing, 10.0)
        val baseline = maxOf(0.0, minPing - span * 0.15)
        val top = maxPing + span * 0.15
        val effectiveSpan = maxOf(top - baseline, 1.0)

        points.forEachIndexed { index, pt ->
            val x = if (points.size == 1) {
                padX + usableW / 2f
            } else {
                padX + usableW * (index.toFloat() / (points.size - 1).toFloat())
            }
            val normY = ((pt.pingMs - baseline) / effectiveSpan).toFloat().coerceIn(0f, 1f)
            val y = padTop + usableH * (1f - normY)
            coords.add(Offset(x, y))
        }

        // Área preenchida e linha somente para trechos contíguos compatíveis (connectToPrevious)
        val bottomY = padTop + usableH
        var segmentStart = 0
        while (segmentStart < points.size) {
            var segmentEnd = segmentStart
            while (segmentEnd + 1 < points.size && points[segmentEnd + 1].connectToPrevious) {
                segmentEnd++
            }
            if (segmentEnd > segmentStart) {
                val segLine = Path()
                val segArea = Path()
                for (i in segmentStart..segmentEnd) {
                    val pos = coords[i]
                    if (i == segmentStart) {
                        segLine.moveTo(pos.x, pos.y)
                        segArea.moveTo(pos.x, bottomY)
                        segArea.lineTo(pos.x, pos.y)
                    } else {
                        segLine.lineTo(pos.x, pos.y)
                        segArea.lineTo(pos.x, pos.y)
                    }
                }
                segArea.lineTo(coords[segmentEnd].x, bottomY)
                segArea.close()

                drawPath(
                    path = segArea,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            areaColor.copy(alpha = 0.28f),
                            Color.Transparent
                        ),
                        startY = padTop,
                        endY = bottomY
                    )
                )
                drawPath(
                    path = segLine,
                    color = lineColor,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            segmentStart = segmentEnd + 1
        }

        // Rótulos numéricos sem colisão: exibe todos até 10 pontos; acima disso, os extremos e espaçados.
        val labelIndices = selectVisibleLabelIndices(points)

        points.forEachIndexed { index, pt ->
            val center = coords[index]
            val isLast = index == points.lastIndex
            val dotRadius = if (isLast) 4.2.dp.toPx() else 3.2.dp.toPx()
            if (isLast) {
                drawCircle(
                    color = areaColor.copy(alpha = 0.35f),
                    radius = dotRadius + 4.dp.toPx(),
                    center = center
                )
            }
            drawCircle(
                color = lineColor,
                radius = dotRadius,
                center = center
            )

            if (index in labelIndices) {
                val text = pt.pingMs.roundToInt().toString()
                val measured = textMeasurer.measure(
                    text = text,
                    style = if (isLast) lastLabelStyle else labelStyle
                )
                val labelX = (center.x - measured.size.width / 2f)
                    .coerceIn(0f, (size.width - measured.size.width).coerceAtLeast(0f))
                val labelY = (center.y - dotRadius - measured.size.height - 4.dp.toPx())
                    .coerceAtLeast(0f)
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(labelX, labelY)
                )
            }
        }
    }
}

private fun selectVisibleLabelIndices(points: List<Point>): Set<Int> {
    if (points.size <= 10) return points.indices.toSet()
    val indices = mutableSetOf(0, points.lastIndex)
    var minIdx = 0
    var maxIdx = 0
    points.forEachIndexed { idx, pt ->
        if (pt.pingMs < points[minIdx].pingMs) minIdx = idx
        if (pt.pingMs > points[maxIdx].pingMs) maxIdx = idx
    }
    indices.add(minIdx)
    indices.add(maxIdx)
    val step = (points.size / 6).coerceAtLeast(2)
    for (i in 0 until points.size step step) {
        indices.add(i)
    }
    return indices
}

/**
 * Sheet de comparação entre medições comparáveis do período (Decisão 167).
 * Permite trocar quais testes comparar, consultar métricas e abrir os detalhes sem iniciar teste.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompareTestsBottomSheet(
    summary: StabilitySummaryEvaluator.Result,
    entries: List<CheckHistoryItem>,
    contextLabel: String?,
    onDismiss: () -> Unit,
    onSelectCheck: (CheckHistoryItem) -> Unit
) {
    val comparableItems = remember(summary.points, entries) {
        summary.points.asReversed().mapNotNull { pt ->
            findHistoryItemForPoint(pt, entries)?.let { pt to it }
        }
    }
    var leftIndex by remember(comparableItems) { mutableIntStateOf(0) }
    var rightIndex by remember(comparableItems) { mutableIntStateOf(if (comparableItems.size > 1) 1 else 0) }
    var pickingLeft by remember { mutableStateOf(false) }
    var pickingRight by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LagCheckColors.Surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = LagCheckSpacing.space2_5, bottom = LagCheckSpacing.space3)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.sm))
                    .background(LagCheckColors.Border)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LagCheckSpacing.space6)
                .padding(bottom = LagCheckSpacing.space8)
        ) {
            Text(
                text = tr("COMPARAR TESTES"),
                style = LagCheckTypography.SectionHeader,
                color = LagCheckColors.TextPrimary
            )

            if (!contextLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
                Text(
                    text = contextLabel,
                    style = LagCheckTypography.Subtext,
                    color = LagCheckColors.TextSecondary
                )
            }

            if (comparableItems.size >= 2) {
                val leftPair = comparableItems.getOrNull(leftIndex) ?: comparableItems.first()
                val rightPair = comparableItems.getOrNull(rightIndex) ?: comparableItems[1]

                Spacer(modifier = Modifier.height(LagCheckSpacing.space4))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                ) {
                    CompareSlotSelector(
                        tag = tr("Último"),
                        item = leftPair.second,
                        options = comparableItems.map { it.second },
                        selectedIndex = leftIndex,
                        expanded = pickingLeft,
                        onExpandedChange = { pickingLeft = it },
                        onSelectIndex = { idx ->
                            leftIndex = idx
                            pickingLeft = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                    CompareSlotSelector(
                        tag = tr("Anterior"),
                        item = rightPair.second,
                        options = comparableItems.map { it.second },
                        selectedIndex = rightIndex,
                        expanded = pickingRight,
                        onExpandedChange = { pickingRight = it },
                        onSelectIndex = { idx ->
                            rightIndex = idx
                            pickingRight = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(LagCheckRadius.md))
                        .background(LagCheckColors.Panel)
                        .padding(horizontal = LagCheckSpacing.space4)
                ) {
                    CompareMetricRow(
                        label = tr("Ping"),
                        leftValue = formatOptionalMs(leftPair.second.pingMs),
                        rightValue = formatOptionalMs(rightPair.second.pingMs),
                        deltaValue = formatSignedPingDelta(leftPair.second.pingMs, rightPair.second.pingMs),
                        showDivider = true
                    )
                    CompareMetricRow(
                        label = tr("Oscilação (Jitter)"),
                        leftValue = formatOptionalMs(leftPair.second.jitterMs),
                        rightValue = formatOptionalMs(rightPair.second.jitterMs),
                        deltaValue = null,
                        showDivider = true
                    )
                    CompareMetricRow(
                        label = tr("Perda"),
                        leftValue = formatOptionalPercent(leftPair.second.packetLossPercentage),
                        rightValue = formatOptionalPercent(rightPair.second.packetLossPercentage),
                        deltaValue = null,
                        showDivider = true
                    )
                    CompareMetricRow(
                        label = tr("Pior pico"),
                        leftValue = formatOptionalMs(leftPair.second.worstSpikeMs),
                        rightValue = formatOptionalMs(rightPair.second.worstSpikeMs),
                        deltaValue = null,
                        showDivider = true
                    )
                    CompareMetricRow(
                        label = tr("Veredito"),
                        leftValue = shortVerdictLabel(leftPair.second.verdict),
                        rightValue = shortVerdictLabel(rightPair.second.verdict),
                        deltaValue = null,
                        showDivider = false
                    )
                }

                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                ) {
                    CompareDetailsButton(
                        label = tr("Ver detalhes"),
                        sublabel = leftPair.second.formattedDate,
                        onClick = {
                            onDismiss()
                            onSelectCheck(leftPair.second)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    CompareDetailsButton(
                        label = tr("Ver detalhes"),
                        sublabel = rightPair.second.formattedDate,
                        onClick = {
                            onDismiss()
                            onSelectCheck(rightPair.second)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            summary.rings?.let { rings ->
                Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
                Text(
                    text = tr("Resumo do período"),
                    style = LagCheckTypography.MonoKicker,
                    color = LagCheckColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
                StabilityRingsRow(rings = rings)
            }
        }
    }
}

@Composable
private fun CompareSlotSelector(
    tag: String,
    item: CheckHistoryItem,
    options: List<CheckHistoryItem>,
    selectedIndex: Int,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(LagCheckRadius.md)
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .background(LagCheckColors.Panel)
                .clickable { onExpandedChange(!expanded) }
                .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space2_5)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tag,
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.AccentPrimaryLight
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = LagCheckColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
            Text(
                text = item.formattedDate,
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            containerColor = LagCheckColors.Panel
        ) {
            options.forEachIndexed { index, candidate ->
                val ping = candidate.pingMs?.roundToInt()?.let { "$it ms" } ?: "—"
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "${candidate.formattedDate} · $ping",
                            style = LagCheckTypography.Subtext,
                            color = if (index == selectedIndex) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextPrimary
                        )
                    },
                    onClick = { onSelectIndex(index) }
                )
            }
        }
    }
}

@Composable
private fun CompareMetricRow(
    label: String,
    leftValue: String,
    rightValue: String,
    deltaValue: String?,
    showDivider: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (showDivider) Modifier.rowDivider() else Modifier)
            .padding(vertical = LagCheckSpacing.space3)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary,
                modifier = Modifier.weight(1.2f)
            )
            Text(
                text = leftValue,
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.TextPrimary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = rightValue,
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.TextSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
        if (deltaValue != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
            Text(
                text = "${tr("Variação")}: $deltaValue",
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.AccentPrimaryLight
            )
        }
    }
}

@Composable
private fun CompareDetailsButton(
    label: String,
    sublabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Panel)
            .clickable { onClick() }
            .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
            color = LagCheckColors.AccentPrimaryLight,
            maxLines = 1
        )
        Text(
            text = sublabel,
            style = LagCheckTypography.MonoSmall.copy(fontSize = 10.sp),
            color = LagCheckColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StabilityRingsRow(rings: StabilitySummaryEvaluator.Rings) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val useTwoByTwo = maxWidth < 240.dp || density.fontScale > 1.25f
        val ringSize = if (maxWidth < 285.dp) 50.dp else 54.dp

        val items = listOf(
            Triple(tr("PING MÉD"), rings.ping, "ms"),
            Triple(tr("JITTER"), rings.jitter, "ms"),
            Triple(tr("PERDA"), rings.loss, "%"),
            Triple(tr("SOB CARGA"), rings.load, "ms")
        )

        if (useTwoByTwo) {
            Column(verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RingGaugeItem(items[0].first, items[0].second, items[0].third, isSignedLoad = false, modifier = Modifier.weight(1f), ringSize = ringSize)
                    RingGaugeItem(items[1].first, items[1].second, items[1].third, isSignedLoad = false, modifier = Modifier.weight(1f), ringSize = ringSize)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    RingGaugeItem(items[2].first, items[2].second, items[2].third, isSignedLoad = false, modifier = Modifier.weight(1f), ringSize = ringSize)
                    RingGaugeItem(items[3].first, items[3].second, items[3].third, isSignedLoad = true, modifier = Modifier.weight(1f), ringSize = ringSize)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { idx, (label, metric, unit) ->
                    RingGaugeItem(
                        label = label,
                        metric = metric,
                        unit = unit,
                        isSignedLoad = idx == 3,
                        modifier = Modifier.weight(1f),
                        ringSize = ringSize
                    )
                }
            }
        }
    }
}

@Composable
private fun RingGaugeItem(
    label: String,
    metric: RingMetric,
    unit: String,
    isSignedLoad: Boolean,
    modifier: Modifier = Modifier,
    ringSize: Dp = 54.dp
) {
    val toneColor = metricToneColor(metric.tone)
    val valueText = when (val v = metric.value) {
        null -> "—"
        else -> {
            val rounded = if (abs(v - v.roundToInt()) < 0.05) {
                v.roundToInt().toString()
            } else {
                String.format(AppLocale.javaLocale, "%.1f", v)
            }
            if (isSignedLoad && v >= 0.0) "+$rounded" else rounded
        }
    }

    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 3.5.dp.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(size.width - strokePx, size.height - strokePx)

                if (metric.tone != MetricTone.UNKNOWN && metric.fillRatio > 0.0) {
                    drawCircle(
                        color = toneColor.copy(alpha = 0.08f),
                        radius = (size.minDimension - strokePx * 2f) / 2f
                    )
                }

                drawArc(
                    color = Color.White.copy(alpha = 0.14f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx)
                )

                if (metric.tone != MetricTone.UNKNOWN && metric.fillRatio > 0.0) {
                    val sweep = (metric.fillRatio.coerceIn(0.14, 1.0) * 360.0).toFloat()
                    drawArc(
                        color = toneColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = valueText,
                    style = LagCheckTypography.MonoData.copy(fontSize = 14.sp, lineHeight = 15.sp),
                    color = if (metric.value == null) LagCheckColors.TextTertiary else LagCheckColors.TextPrimary,
                    maxLines = 1
                )
                if (metric.value != null) {
                    Text(
                        text = unit,
                        style = LagCheckTypography.MonoSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                        color = LagCheckColors.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))

        Text(
            text = label,
            style = LagCheckTypography.MonoKicker.copy(fontSize = 10.sp, lineHeight = 12.sp),
            color = LagCheckColors.TextTertiary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun HistoryChevronRight(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.35f, h * 0.22f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.35f, h * 0.78f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

internal fun localizedGameTitle(gameId: String, gameName: String): String =
    if (isGenericDisplayGame(gameId, gameName) && gameName.equals("Conexão Geral", ignoreCase = true)) {
        tr("Conexão Geral")
    } else {
        gameName
    }

internal fun networkDisplayLabel(networkType: String?): String? {
    val norm = networkType?.trim()?.uppercase() ?: return null
    return when {
        norm == "WIFI" || norm == "WI-FI" || norm == "WI_FI" || norm == "WLAN" -> tr("Wi-Fi")
        norm == "CELLULAR" || norm == "5G" || norm == "4G" || norm == "3G" || norm == "LTE" ||
            norm == "MOBILE" || norm == "MOBILE_DATA" || norm == "MOBILE DATA" || norm == "DADOS MÓVEIS" -> tr("Dados móveis")
        norm == "ETHERNET" || norm == "LAN" || norm == "CABLE" || norm == "CABO" || norm == "WIRED" -> tr("Ethernet")
        norm == "OTHER" -> tr("Outro")
        else -> null
    }
}

internal fun platformDisplayLabel(platform: String?): String? {
    val clean = platform?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (clean.equals("Mobile", ignoreCase = true)) tr("Mobile") else clean
}

internal fun historyVerdictColor(verdict: GameReadinessVerdict): Color = when (verdict) {
    GameReadinessVerdict.READY -> LagCheckColors.Good
    GameReadinessVerdict.CAUTION -> LagCheckColors.SemanticCaution
    GameReadinessVerdict.NOT_READY -> LagCheckColors.CoralWarning
    GameReadinessVerdict.INCONCLUSIVE -> LagCheckColors.Inconclusive
}

internal fun historyVerdictHeadline(verdict: GameReadinessVerdict): String = when (verdict) {
    GameReadinessVerdict.READY -> tr("PRONTO PARA RANKED")
    GameReadinessVerdict.CAUTION -> tr("CONDIÇÕES INSTÁVEIS")
    GameReadinessVerdict.NOT_READY -> tr("EU EVITARIA RANKED AGORA")
    GameReadinessVerdict.INCONCLUSIVE -> tr("— INCONCLUSIVO")
}

internal fun shortVerdictLabel(verdict: GameReadinessVerdict): String = when (verdict) {
    GameReadinessVerdict.READY -> tr("Pronto para Ranked")
    GameReadinessVerdict.CAUTION -> tr("Condições Instáveis")
    GameReadinessVerdict.NOT_READY -> tr("Eu Evitaria Ranked Agora")
    GameReadinessVerdict.INCONCLUSIVE -> tr("Inconclusivo")
}

private fun buildSingleTestExplanation(
    item: CheckHistoryItem,
    inconclusive: Boolean,
    provenSpike: Boolean,
    regionName: (String) -> String
): String? {
    if (inconclusive) {
        val region = item.regionId?.takeIf { it.isNotBlank() }?.let(regionName)?.takeIf { it.isNotBlank() }
        return if (region != null && item.validResponseCount == 0) {
            trf("A rota até %s não respondeu. Sem nota desta vez.", region)
        } else {
            tr("Não recebemos respostas suficientes para avaliar sua rota com segurança.")
        }
    }

    val typical = (item.idleP50 ?: item.pingMs)?.takeIf { it.isFinite() }?.roundToInt()
    val peak = item.worstSpikeMs?.takeIf { it.isFinite() }?.roundToInt()
    if (provenSpike && typical != null && peak != null && peak > typical) {
        return trf("Seu ping típico foi de %d ms, mas chegou a %d ms. Alguns comandos podem demorar a responder.", typical, peak)
    }

    val loss = item.packetLossPercentage?.takeIf { it.isFinite() }
    if (item.verdict == GameReadinessVerdict.NOT_READY && loss != null && loss > 0.05) {
        return trf("Perda de pacotes: %s%%", formatLossPercentNumber(loss))
    }

    val hasLoadFinding = item.findings.any {
        it.kind == NetworkFinding.Kind.LOAD_DEGRADATION && it.severity != NetworkFinding.Severity.POSITIVE
    }
    if (hasLoadFinding && item.loadP50 != null && item.idleP50 != null) {
        val loadDelta = (item.loadP50 - item.idleP50).roundToInt()
        if (loadDelta > 0) {
            return trf("Com a rede ocupada, o ping subiu %d ms. Pause os downloads e teste de novo.", loadDelta)
        }
    }

    return when {
        typical != null && peak != null -> trf("Ping típico de %d ms. A resposta mais lenta chegou a %d ms.", typical, peak)
        typical != null -> trf("Ping típico de %d ms.", typical)
        else -> null
    }
}

private fun buildEvolutionSummarySentence(
    summary: StabilitySummaryEvaluator.Result,
    latestItem: CheckHistoryItem?
): String? {
    val pts = summary.points
    val trendPart = if (pts.size >= 2) {
        val firstPing = pts.first().pingMs.roundToInt()
        val lastPing = pts.last().pingMs.roundToInt()
        if (firstPing == lastPing) trf("O primeiro e o último teste deram %d ms.", firstPing)
        else trf("O ping típico passou de %d para %d ms.", firstPing, lastPing)
    } else null

    val spikePart = latestItem?.takeIf { it.verdict == GameReadinessVerdict.CAUTION && hasProvenLatencySpike(it) }
        ?.worstSpikeMs?.let { trf("No último teste, chegou a %d ms.", it.roundToInt()) }

    return listOfNotNull(trendPart, spikePart).joinToString(" ").takeIf { it.isNotBlank() }
}

private fun formatLossPercentNumber(value: Double): String =
    if (value <= 0.05) "0" else String.format(AppLocale.javaLocale, "%.1f", value)

private fun formatOptionalMs(value: Double?): String =
    value?.takeIf { it.isFinite() }?.let { trf("%d ms", it.roundToInt()) } ?: "—"

private fun formatOptionalPercent(value: Double?): String {
    val v = value?.takeIf { it.isFinite() } ?: return "—"
    return if (v <= 0.05) "0%" else String.format(AppLocale.javaLocale, "%.1f%%", v)
}

private fun formatSignedPingDelta(latest: Double?, previous: Double?): String? {
    val a = latest?.takeIf { it.isFinite() }?.roundToInt() ?: return null
    val b = previous?.takeIf { it.isFinite() }?.roundToInt() ?: return null
    val diff = a - b
    return when {
        diff > 0 -> "+$diff ms"
        diff < 0 -> "$diff ms"
        else -> "0 ms"
    }
}

private fun formatAxisDate(timestampMs: Long): String {
    val pattern = android.text.format.DateFormat.getBestDateTimePattern(AppLocale.javaLocale, "dMMM")
    return SimpleDateFormat(pattern, AppLocale.javaLocale).format(Date(timestampMs))
}

private fun formatAxisEndDate(timestampMs: Long): String =
    if (isSameCalendarDay(timestampMs, System.currentTimeMillis())) tr("Hoje") else formatAxisDate(timestampMs)

private fun isSameCalendarDay(aMs: Long, bMs: Long): Boolean {
    val calA = Calendar.getInstance().apply { timeInMillis = aMs }
    val calB = Calendar.getInstance().apply { timeInMillis = bMs }
    return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
        calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

private fun metricToneColor(tone: MetricTone): Color = when (tone) {
    MetricTone.OK -> LagCheckColors.Good
    MetricTone.WARN -> LagCheckColors.SemanticCaution
    MetricTone.BAD -> LagCheckColors.CoralWarning
    MetricTone.UNKNOWN -> LagCheckColors.Inconclusive
}
