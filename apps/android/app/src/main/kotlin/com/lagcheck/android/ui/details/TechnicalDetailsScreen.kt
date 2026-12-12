package com.lagcheck.android.ui.details

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.ui.components.CollapsibleScreenTopBar
import com.lagcheck.core.designsystem.components.VerdictIndicatorBadge
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.GameReadinessEvaluation
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.NetworkFinding
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.rules.CheckReadingResult
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import kotlin.math.roundToInt

/**
 * 05 · Detalhes Técnicos.
 * Paridade 1:1 estrita com a tela 05 · Detalhes técnicos do protótipo Open Design.
 */
@Composable
fun TechnicalDetailsScreen(
    game: CatalogGame,
    evaluation: GameReadinessEvaluation,
    platform: String = "Mobile",
    onClose: () -> Unit,
    wifiReading: CheckReadingResult? = null,
    modifier: Modifier = Modifier
) {
    val verdictSymbol = when (evaluation.verdict) {
        GameReadinessVerdict.READY -> "●"
        GameReadinessVerdict.CAUTION, GameReadinessVerdict.NOT_READY -> "▲"
        GameReadinessVerdict.INCONCLUSIVE -> "—"
    }

    val verdictColor = when (evaluation.verdict) {
        GameReadinessVerdict.READY -> LagCheckColors.Good
        GameReadinessVerdict.CAUTION, GameReadinessVerdict.NOT_READY -> LagCheckColors.CoralWarning
        GameReadinessVerdict.INCONCLUSIVE -> LagCheckColors.TextMuted
    }

    val verdictName = when (evaluation.verdict) {
        GameReadinessVerdict.READY -> tr("Pronto para Ranked")
        GameReadinessVerdict.CAUTION -> tr("Condições Instáveis")
        GameReadinessVerdict.NOT_READY -> tr("Eu Evitaria Ranked Agora")
        GameReadinessVerdict.INCONCLUSIVE -> tr("— INCONCLUSIVO")
    }

    val dateFormatted = com.lagcheck.android.ui.AppLocale.dayAndClock(evaluation.timestamp)
    val scrollState = rememberScrollState()
    val isHeaderCollapsed by remember { derivedStateOf { scrollState.value > 24 } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        CollapsibleScreenTopBar(
            title = tr("Detalhes Técnicos"),
            isCollapsed = isHeaderCollapsed,
            onBack = null,
            trailingAction = {
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(LagCheckRadius.sm))
                        .clickable { onClose() }
                        .padding(horizontal = LagCheckSpacing.space2),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Fechar"),
                        fontSize = 14.sp,
                        color = LagCheckColors.TextSecondary
                    )
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = LagCheckSpacing.space6)
                .verticalScroll(scrollState)
        ) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

        // 2. Card Compacto de Resumo do Veredito
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LagCheckRadius.md))
                .background(LagCheckColors.Surface)
                .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space3)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                ) {
                    if (evaluation.verdict != GameReadinessVerdict.INCONCLUSIVE) {
                        VerdictIndicatorBadge(verdict = evaluation.verdict, size = 12.dp)
                    }
                    Text(
                        text = verdictName.uppercase(),
                        style = LagCheckTypography.StatusCopy,
                        fontWeight = FontWeight.Bold,
                        color = verdictColor
                    )
                }
                Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))
                Text(
                    text = "${game.name} · $platform · $dateFormatted",
                    style = LagCheckTypography.Subtext,
                    color = LagCheckColors.TextMuted
                )
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

        // 3. Seção Score + Grid de Métricas (2x2)
        val isInconclusive = evaluation.verdict == GameReadinessVerdict.INCONCLUSIVE
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("SCORE"),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextMuted
                )
                Text(
                    text = if (isInconclusive) "—" else "${evaluation.score}",
                    style = LagCheckTypography.ScoreNumber,
                    color = if (isInconclusive) LagCheckColors.TextMuted else LagCheckColors.TextPrimary
                )
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

            // Grid 2x2: P50, Jitter, Perda e P99 quando a fase de repouso foi avaliada.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
            ) {
                MetricBox(
                    label = tr("Ping típico"),
                    value = if (isInconclusive) "—" else (evaluation.metrics?.rest?.p50Milliseconds ?: evaluation.pingMs)
                        ?.let { "${it.roundToInt()} ms" } ?: "—",
                    modifier = Modifier.weight(1f)
                )
                MetricBox(
                    label = "Jitter",
                    value = if (isInconclusive) "—" else evaluation.jitterMs?.let { "${it.roundToInt()} ms" } ?: "—",
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
            ) {
                MetricBox(
                    label = tr("Perda"),
                    value = if (isInconclusive) "—" else evaluation.packetLossPercentage?.let {
                        if (it <= 0.05) "0%" else String.format(AppLocale.javaLocale, "%.1f%%", it)
                    } ?: "—",
                    modifier = Modifier.weight(1f)
                )
                val p99Rest = evaluation.metrics?.rest?.p99Milliseconds
                MetricBox(
                    label = if (p99Rest != null) tr("99% das respostas até") else tr("Maior pico"),
                    value = if (isInconclusive) "—" else (p99Rest ?: evaluation.worstSpikeMs)
                        ?.let { "${it.roundToInt()} ms" } ?: "—",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        val metrics = evaluation.metrics
        val p50Rest = metrics?.rest?.p50Milliseconds
        val p95Rest = metrics?.rest?.p95Milliseconds
        val p50Load = metrics?.load?.p50Milliseconds
        val p95Load = metrics?.load?.p95Milliseconds
        val p99Load = metrics?.load?.p99Milliseconds
        val hasPercentileTrace = p50Rest != null && p95Rest != null && p50Load != null && p95Load != null && p99Load != null
        val hasSeriesTrace = evaluation.latencySeries.size >= 2

        // 4. Gráfico de Latência durante o Check — escondido quando não há traçado
        if (!isInconclusive && (hasPercentileTrace || hasSeriesTrace)) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

            Column {
                Text(
                    text = tr("LATÊNCIA DURANTE O CHECK"),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextMuted
                )
                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

                if (hasPercentileTrace) {
                    val hasSpike = (metrics?.rest?.spikeCount ?: 0) > 0 || (metrics?.load?.spikeCount ?: 0) > 0

                    PercentileChartView(
                        p50Rest = p50Rest!!,
                        p95Rest = p95Rest!!,
                        p50Load = p50Load!!,
                        p95Load = p95Load!!,
                        p99Load = p99Load!!,
                        hasSpike = hasSpike,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(118.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = LagCheckSpacing.space2, bottom = LagCheckSpacing.space2_5),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = tr("Repouso"), style = LagCheckTypography.MonoSmall, color = LagCheckColors.TextMuted)
                        Text(text = tr("Sob carga"), style = LagCheckTypography.MonoSmall, color = LagCheckColors.TextMuted)
                    }
                } else {
                    LatencyChart(
                        series = evaluation.latencySeries,
                        worstSpike = evaluation.worstSpikeMs,
                        loadStartIndex = evaluation.loadStartIndex,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(118.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = LagCheckSpacing.space2, bottom = LagCheckSpacing.space2_5),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = tr("Repouso"), style = LagCheckTypography.MonoSmall, color = LagCheckColors.TextMuted)
                        if (evaluation.loadStartIndex != null) {
                            Text(text = tr("Sob carga"), style = LagCheckTypography.MonoSmall, color = LagCheckColors.TextMuted)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

        // 5. Origem da Evidência (Wi-Fi e roteador vs Rota externa)
        Column {
            Text(
                text = tr("O QUE FOI TESTADO"),
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.TextMuted
            )
            Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

            val wifi = evaluation.radioTelemetry?.wifiDetails
            val isWiFiConn = evaluation.connectionType.contains("Wi-Fi", ignoreCase = true) || wifi != null
            val bandPrefix = when (wifi?.band) {
                RadioTelemetrySnapshot.WifiBand.BAND_2_4_GHZ -> "Wi-Fi 2.4 GHz"
                RadioTelemetrySnapshot.WifiBand.BAND_5_GHZ -> "Wi-Fi 5 GHz"
                RadioTelemetrySnapshot.WifiBand.BAND_6_GHZ -> "Wi-Fi 6 GHz"
                else -> "Wi-Fi"
            }
            val localStatus = when {
                wifiReading != null -> trf("%d–%d ms", wifiReading.minimum.roundToInt(), wifiReading.peak.roundToInt())
                isWiFiConn -> tr("Sem respostas locais")
                else -> tr("Não testado nesta medição")
            }

            val localStatusColor = when {
                wifiReading != null -> LagCheckColors.TextPrimary
                else -> LagCheckColors.TextMuted
            }

            val localDetail = when {
                wifiReading != null -> {
                    val variationMs = (wifiReading.peak - wifiReading.minimum).coerceAtLeast(0.0).roundToInt()
                    "$bandPrefix · " + trf("Variação de %d ms em %d consultas locais, separada da rota.", variationMs, wifiReading.count)
                }
                isWiFiConn -> "$bandPrefix · " + tr("Sem faixa local observada nesta sessão.")
                else -> tr("Não foi possível avaliar o Wi-Fi.")
            }

            EvidenceRow(
                title = "Wi-Fi",
                status = localStatus,
                statusColor = localStatusColor,
                detail = localDetail
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

            EvidenceRow(
                title = tr("Rota externa"),
                status = when {
                    isInconclusive -> tr("Sem amostra suficiente")
                    evaluation.loadStartIndex == null -> tr("Carga não medida")
                    evaluation.isUnderLoadAffected -> tr("Atenção")
                    else -> tr("Estável")
                },
                statusColor = when {
                    isInconclusive || evaluation.loadStartIndex == null -> LagCheckColors.TextMuted
                    evaluation.isUnderLoadAffected -> LagCheckColors.CoralWarning
                    else -> LagCheckColors.Good
                },
                // Decisão 50: sem rota resolvida, não se inventa uma cidade específica.
                detail = trf(
                    if (evaluation.regionIsGameScope) "Região do jogo (estimativa) · %s" else "Rota regional de referência · %s",
                    evaluation.regionLabel.ifEmpty { tr("Automática") }
                )
            )
        }

        if (evaluation.findings.isNotEmpty()) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

            // 6. O que apareceu (Checklist de Achados)
            Column {
                Text(
                    text = tr("O que apareceu").uppercase(),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextMuted
                )
                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(LagCheckRadius.md))
                        .background(LagCheckColors.Surface)
                        .padding(horizontal = LagCheckSpacing.space4)
                ) {
                    Column {
                        evaluation.findings.forEachIndexed { index, finding ->
                            FindingItem(finding = finding, isLast = index == evaluation.findings.lastIndex)
                        }
                    }
                }
            }
        }

        // Recomendações Android já vinculadas a achados medidos; não descartar conteúdo útil.
        if (evaluation.recommendations.isNotEmpty()) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
            Column {
                Text(
                    text = tr("O QUE FAZER"),
                    style = LagCheckTypography.MonoSmall,
                    color = LagCheckColors.TextMuted
                )
                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
                evaluation.recommendations.forEach { rec ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = LagCheckSpacing.space2_5)
                            .clip(RoundedCornerShape(LagCheckRadius.md))
                            .background(LagCheckColors.Surface)
                            .padding(LagCheckSpacing.space3)
                    ) {
                        Text(text = rec.title, style = LagCheckTypography.BodyMedium, fontWeight = FontWeight.Bold, color = LagCheckColors.TextPrimary)
                        Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
                        Text(text = rec.instruction, style = LagCheckTypography.Subtext, color = LagCheckColors.TextMuted)
                        Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))
                        Text(text = rec.badge, style = LagCheckTypography.Subtext, color = LagCheckColors.TextSecondary)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space9))
        }
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(LagCheckRadius.lg))
            .background(LagCheckColors.Surface)
            .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space2_5)
    ) {
        Column {
            Text(text = label, style = LagCheckTypography.MonoSmall, color = LagCheckColors.TextMuted)
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
            Text(
                text = value,
                fontFamily = com.lagcheck.core.designsystem.theme.LagCheckTypography.ChakraPetch,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = LagCheckColors.TextPrimary
            )
        }
    }
}

@Composable
private fun EvidenceRow(
    title: String,
    status: String,
    statusColor: Color,
    detail: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .padding(LagCheckSpacing.space3)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = title, style = LagCheckTypography.BodyMedium, fontWeight = FontWeight.Bold, color = LagCheckColors.TextPrimary)
                Spacer(modifier = Modifier.width(LagCheckSpacing.space2))
                Text(text = status, style = LagCheckTypography.Subtext, color = statusColor)
            }
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))
            Text(text = detail, style = LagCheckTypography.Subtext, color = LagCheckColors.TextMuted)
        }
    }
}

@Composable
private fun FindingItem(finding: NetworkFinding, isLast: Boolean) {
    val dotColor = when (finding.severity) {
        NetworkFinding.Severity.POSITIVE -> LagCheckColors.Good
        NetworkFinding.Severity.WARNING, NetworkFinding.Severity.NEGATIVE -> LagCheckColors.CoralWarning
        NetworkFinding.Severity.NEUTRAL -> LagCheckColors.TextMuted
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = LagCheckSpacing.space2_5),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = LagCheckSpacing.space1)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(LagCheckSpacing.space2))
            Column {
                Text(text = finding.label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = LagCheckColors.TextPrimary)
                finding.detail?.let {
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
                    Text(text = it, fontSize = 12.sp, color = LagCheckColors.TextMuted)
                }
            }
        }

        if (!isLast) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(LagCheckColors.Border)
                    .align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun LatencyChart(
    series: List<Double>,
    worstSpike: Double?,
    loadStartIndex: Int?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface),
        contentAlignment = Alignment.Center
    ) {
        if (series.size < 2) {
            Text(
                text = tr("Sem amostras suficientes para traçado da rota"),
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.TextMuted
            )
        } else {
            val points = series
            val rawMax = maxOf(points.maxOrNull() ?: 0.0, worstSpike ?: 0.0) * 1.15
            val topMs = (((rawMax + 9.0) / 10.0).toInt() * 10).coerceAtLeast(20)
            val midMs = topMs / 2
            val maxVal = topMs.toDouble()

            Row(
                modifier = Modifier
                    .fillMaxSize()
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

                    // 1. Trecho sob carga tintado: começa onde a carga de fato começou (e só existe se foi medida)
                    if (loadStartIndex != null && loadStartIndex in 1 until points.size) {
                        val startX = width * loadStartIndex / (points.size - 1).coerceAtLeast(1)
                        drawRect(
                            color = LagCheckColors.Panel.copy(alpha = 0.2f),
                            topLeft = Offset(startX, padY),
                            size = Size(width - startX, chartH)
                        )
                    }

                    // 2. Linhas de grade alinhadas à escala
                    val gridColor = LagCheckColors.Border
                    drawLine(gridColor, Offset(0f, padY), Offset(width, padY), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, padY + chartH * 0.50f), Offset(width, padY + chartH * 0.50f), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, padY + chartH), Offset(width, padY + chartH), strokeWidth = 1f)

                    // 3. Traçado da Linha de Latência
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
    }
}

@Composable
private fun PercentileChartView(
    p50Rest: Double,
    p95Rest: Double,
    p50Load: Double,
    p95Load: Double,
    p99Load: Double,
    hasSpike: Boolean,
    modifier: Modifier = Modifier
) {
    val rawMax = maxOf(p99Load, p95Rest, p95Load, p50Load, p50Rest) * 1.15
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
            val w = size.width
            val h = size.height
            val padY = 6.dp.toPx()
            val chartH = (h - padY * 2f).coerceAtLeast(1f)

            fun yOf(ms: Double): Float = padY + chartH * (1f - (ms / maxVal).toFloat().coerceIn(0f, 1f))

            val yRestP50 = yOf(p50Rest)
            val yRestP95 = yOf(p95Rest)
            val yLoadP50 = yOf(p50Load)
            val yLoadP95 = yOf(p95Load)
            val yLoadP99 = yOf(p99Load)

            // Metade sob carga mais escura
            drawRect(
                color = LagCheckColors.Panel.copy(alpha = 0.2f),
                topLeft = Offset(w * 0.5f, padY),
                size = Size(w * 0.5f, chartH)
            )

            // Linhas de grade alinhadas à escala
            val gridColor = LagCheckColors.Border
            drawLine(gridColor, Offset(0f, padY), Offset(w, padY), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, padY + chartH * 0.50f), Offset(w, padY + chartH * 0.50f), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, padY + chartH), Offset(w, padY + chartH), strokeWidth = 1f)

            // Curva de percentis calculada
            val path = Path()
            path.moveTo(0f, yRestP50)
            path.lineTo(w * 0.25f, yRestP50)
            path.lineTo(w * 0.45f, yRestP95)
            path.lineTo(w * 0.55f, yLoadP50)
            path.lineTo(w * 0.75f, yLoadP99)
            path.lineTo(w * 0.88f, yLoadP95)
            path.lineTo(w, yLoadP50)

            drawPath(
                path = path,
                color = LagCheckColors.Good,
                style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Spike dot real
            if (hasSpike) {
                drawCircle(
                    color = LagCheckColors.CoralWarning,
                    radius = 4.5f,
                    center = Offset(w * 0.75f, yLoadP99)
                )
            }
        }
    }
}
