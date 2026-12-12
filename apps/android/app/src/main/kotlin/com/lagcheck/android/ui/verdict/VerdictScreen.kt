package com.lagcheck.android.ui.verdict

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.lagcheck.android.data.RouteReportPdfExporter
import com.lagcheck.android.share.PreparedShareCard
import com.lagcheck.android.share.PreparedShareCardSnapshot
import com.lagcheck.android.share.ShareMediaScene
import com.lagcheck.android.share.ShareNetworkBar
import com.lagcheck.android.share.openCardChooser
import com.lagcheck.android.data.GameCover
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.components.LagCheckRouteMap
import com.lagcheck.android.ui.components.RouteMapSupport
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.components.PdfDocumentIcon
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.components.VerdictIndicatorBadge
import com.lagcheck.core.designsystem.components.map.RouteMapController
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.GameReadinessEvaluation
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.NetworkFinding
import com.lagcheck.domain.presentation.RouteReport
import com.lagcheck.domain.rules.BufferbloatGrade
import com.lagcheck.domain.rules.CheckReadingResult
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 04 · Veredito (Revisão visual Premium Gaming 5/12/2026).
 * Paridade 1:1 com CheckCompletoResultView.swift do iOS:
 * - Veredito protagonista sem kicker redundante
 * - Linha observada curta com a região real de referência
 * - 3 métricas grandes lado a lado (PING, JITTER, PERDA) em Chakra Petch 40sp
 * - Até 2 achados curtos com ponto de cor (carga e perda)
 * - Bloco curto do limite da medição
 * - Ações: TESTAR DE NOVO, Mandar pro squad (sheet com card + redes + PDF), Ver detalhes
 * - Mapa da rota abaixo das ações e anúncio nativo no final (somente resultado válido)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerdictScreen(
    game: CatalogGame,
    evaluation: GameReadinessEvaluation,
    platform: String = "Mobile",
    /** Região medida (id do catálogo). Sem ela, o resultado não desenha mapa. */
    routeRegionId: String? = null,
    validResponseCount: Int? = null,
    totalResponseCount: Int? = null,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
    onClose: () -> Unit,
    showNativeAd: Boolean = false,
    savedGamerNick: String = "",
    onSaveGamerNick: (String) -> Unit = {},
    lastDuelResolution: Pair<com.lagcheck.domain.model.HostDuelPayload, com.lagcheck.domain.model.HostDuelPayload>? = null,
    onViewDuelVersus: (() -> Unit)? = null,
    onShareChannel: (String) -> Unit = {},
    wifiReading: CheckReadingResult? = null,
    isWiFiConnection: Boolean = evaluation.connectionType.contains("Wi-Fi", ignoreCase = true),
    modifier: Modifier = Modifier
) {
    val nativeAd = if (showNativeAd) com.lagcheck.android.ads.rememberNativeAd(com.lagcheck.session.ads.AdPlacement.RESULT) else null
    val context = LocalContext.current
    var showShareSheet by remember { mutableStateOf(false) }

    val isGeneric = com.lagcheck.session.PlatformLabels.isGenericGameId(game.id)
    val shareScene = remember(evaluation, game, AppLocale.language) {
        ShareMediaScene.from(
            gameName = game.name,
            artDrawableName = if (isGeneric) "" else game.drawableResName,
            evaluation = evaluation,
            locale = AppLocale.javaLocale,
            artworkUrl = GameCover.url(game),
            artworkRevision = if (isGeneric) "" else game.artworkRevision
        )
    }
    val shareSnapshot = remember(shareScene, evaluation.timestamp, AppLocale.language) {
        shareScene?.let { PreparedShareCardSnapshot.from(it, AppLocale.language.name, evaluation.timestamp.toString()) }
    }
    var preparedLinkCard by remember(shareSnapshot) { mutableStateOf<File?>(null) }
    var sharePreparationFailed by remember(shareSnapshot) { mutableStateOf(false) }
    var sharePreparationAttempt by remember(shareSnapshot) { mutableStateOf(0) }
    var previewBitmap by remember(preparedLinkCard) { mutableStateOf<android.graphics.Bitmap?>(null) }

    val shareStateLabel = when {
        sharePreparationFailed -> tr("Falha ao preparar o card")
        preparedLinkCard != null -> tr("Card pronto para compartilhar")
        else -> tr("Preparando card")
    }
    val retryLabel = tr("Preparar card novamente")

    LaunchedEffect(shareSnapshot, sharePreparationAttempt) {
        preparedLinkCard = null
        sharePreparationFailed = false
        val snapshot = shareSnapshot ?: return@LaunchedEffect
        withFrameNanos { }
        preparedLinkCard = runCatching { withContext(Dispatchers.Default) { PreparedShareCard.prepare(context, snapshot) } }
            .onFailure { sharePreparationFailed = true }.getOrNull()
    }
    LaunchedEffect(preparedLinkCard) {
        previewBitmap = preparedLinkCard?.takeIf { it.isFile }?.let { file ->
            withContext(Dispatchers.Default) { android.graphics.BitmapFactory.decodeFile(file.path) }
        }
        if (preparedLinkCard != null && previewBitmap == null) sharePreparationFailed = true
    }

    val verdictColor = when (evaluation.verdict) {
        GameReadinessVerdict.READY -> LagCheckColors.Good
        GameReadinessVerdict.CAUTION -> LagCheckColors.SemanticCaution
        GameReadinessVerdict.NOT_READY -> LagCheckColors.CoralWarning
        GameReadinessVerdict.INCONCLUSIVE -> LagCheckColors.Inconclusive
    }

    val regionLabel = evaluation.regionLabel
    val effectiveRegion = regionLabel.ifBlank { tr("Região de referência") }

    // null quando nenhuma fonte trouxe a contagem: nunca vira 0 ou 30 inventado na tela.
    val resolvedValid: Int? = validResponseCount ?: evaluation.metrics?.rest?.validResponseCount
    val resolvedTotal: Int? = totalResponseCount?.takeIf { it > 0 }
        ?: evaluation.metrics?.rest?.let { m ->
            (m.validResponseCount + m.timeoutCount + m.invalidResponseCount).takeIf { it > 0 }
        }

    fun formatMsInt(value: Double?): String = value?.roundToInt()?.toString() ?: "—"

    fun formatLossLocale(value: Double?): String {
        if (value == null) return "—"
        if (value <= 0.05) return "0"
        return String.format(AppLocale.javaLocale, "%.1f", value)
    }

    fun exportPDF() {
        onShareChannel("pdf")
        val stamp = AppLocale.dateTime(evaluation.timestamp)
        val document = RouteReport.build(evaluation, game.name, trf("Gerado em %s", stamp), AppLocale.language)
        val fileName = "lagcheck-${game.id}-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(java.util.Date(evaluation.timestamp))}"
        val file = RouteReportPdfExporter.export(context, document, fileName)
        if (file == null) {
            Toast.makeText(context, tr("Não deu para gerar o relatório."), Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, trf("Relatório LagCheck - %s", game.name))
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, tr("Exportar Relatório")))
    }

    if (showShareSheet && shareScene != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showShareSheet = false },
            sheetState = sheetState,
            containerColor = LagCheckColors.Background,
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
                    .padding(horizontal = LagCheckSpacing.space6)
                    .padding(bottom = LagCheckSpacing.space8),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space5)
            ) {
                Text(
                    text = tr("Mandar pro squad"),
                    style = LagCheckTypography.SectionHeader,
                    color = LagCheckColors.TextPrimary
                )

                val previewLabel = when {
                    sharePreparationFailed -> "$shareStateLabel. $retryLabel"
                    previewBitmap != null -> "${tr("Compartilhar resultado")}: ${evaluation.headline}, ${game.name}, $effectiveRegion. $shareStateLabel"
                    else -> shareStateLabel
                }
                val previewShape = RoundedCornerShape(LagCheckRadius.sm)
                Box(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .aspectRatio(1200f / 630f)
                        .shadow(elevation = 8.dp, shape = previewShape)
                        .clip(previewShape)
                        .background(LagCheckColors.Surface)
                        .semantics { contentDescription = previewLabel }
                        .then(
                            when {
                                previewBitmap != null && preparedLinkCard != null -> Modifier.clickable(
                                    onClickLabel = tr("Abrir opções de compartilhamento")
                                ) { openCardChooser(context, preparedLinkCard!!, game.name) }
                                sharePreparationFailed -> Modifier.clickable(
                                    onClickLabel = retryLabel
                                ) { sharePreparationAttempt += 1 }
                                else -> Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    previewBitmap?.let {
                        Image(
                            it.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (sharePreparationFailed) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(shareStateLabel, style = LagCheckTypography.BodyMedium, color = LagCheckColors.TextSecondary)
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
                            Text(retryLabel, style = LagCheckTypography.Subtext, color = LagCheckColors.TextSecondary)
                        }
                    }
                }

                ShareNetworkBar(
                    scene = shareScene,
                    preparedLinkCard = preparedLinkCard,
                    onShare = onShareChannel,
                    modifier = Modifier.widthIn(max = 360.dp)
                )

                val pdfShape = RoundedCornerShape(LagCheckRadius.md)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(pdfShape)
                        .background(LagCheckColors.Surface)
                        .clickable {
                            showShareSheet = false
                            exportPDF()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                    ) {
                        PdfDocumentIcon(size = 16.dp, color = LagCheckColors.TextSecondary)
                        Text(
                            text = tr("Exportar Relatório"),
                            style = LagCheckTypography.BodySemibold,
                            color = LagCheckColors.TextSecondary
                        )
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
            .padding(horizontal = LagCheckSpacing.space6)
            .verticalScroll(rememberScrollState())
    ) {
        // 1. Top bar: Voltar e Contexto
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
                text = listOf(game.name, platform, regionLabel).filter { it.isNotBlank() }.joinToString(" · "),
                style = LagCheckTypography.MonoData,
                color = LagCheckColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }

        if (evaluation.verdict == GameReadinessVerdict.INCONCLUSIVE) {
            // --- INCONCLUSIVO HONESTO ---
            Spacer(modifier = Modifier.height(LagCheckSpacing.space7))

            Text(
                text = tr("— INCONCLUSIVO"),
                style = LagCheckTypography.VerdictHero.copy(fontSize = 42.sp, lineHeight = 44.sp),
                color = LagCheckColors.Inconclusive
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space3_5))

            val inconclusiveMessage = if (resolvedValid == 0) {
                trf("A rota até %s não respondeu. Sem nota desta vez.", effectiveRegion)
            } else {
                trf("A rota até %s quase não respondeu. Sem nota desta vez.", effectiveRegion)
            }
            Text(
                text = inconclusiveMessage,
                style = LagCheckTypography.BodySemibold.copy(fontSize = 17.sp, lineHeight = 24.sp),
                color = LagCheckColors.TextPrimary
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))

            Spacer(modifier = Modifier.height(LagCheckSpacing.space7))

            HeroMetricsRow(
                pingValue = "—",
                jitterValue = "—",
                lossValue = "—"
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

            when {
                resolvedValid != null && resolvedTotal != null -> {
                    Text(
                        text = trf("%d de %d respostas", resolvedValid, resolvedTotal),
                        style = LagCheckTypography.MonoData,
                        color = LagCheckColors.TextSecondary
                    )
                }
                resolvedValid == 0 -> {
                    Text(
                        text = tr("0 respostas válidas"),
                        style = LagCheckTypography.MonoData,
                        color = LagCheckColors.TextSecondary
                    )
                }
                resolvedValid != null -> {
                    Text(
                        text = trf("%d respostas válidas", resolvedValid),
                        style = LagCheckTypography.MonoData,
                        color = LagCheckColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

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

            Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

            PrimaryButton(
                text = tr("TESTAR DE NOVO"),
                onClick = onRetry,
                height = 56.dp
            )

            Spacer(modifier = Modifier.height(LagCheckSpacing.space8))
            return
        }

        // --- RESULTADO VÁLIDO (NOVA ORDEM) ---
        Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

        // 1. Veredito protagonista (sem kicker "RESULTADO DO CHECK")
        VerdictIndicatorBadge(
            verdict = evaluation.verdict,
            size = 18.dp
        )
        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
        Text(
            text = evaluation.headline.removePrefix("● ").removePrefix("▲ ").removePrefix("— ").uppercase(AppLocale.javaLocale),
            style = LagCheckTypography.VerdictHero.copy(fontSize = 44.sp, lineHeight = 46.sp),
            color = verdictColor
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

        // 3. Linha observada curta com a região real
        val observedText = when (evaluation.verdict) {
            GameReadinessVerdict.READY -> trf("Rota estável até %s.", effectiveRegion)
            GameReadinessVerdict.CAUTION -> {
                val typical = evaluation.pingMs?.takeIf { it.isFinite() }?.roundToInt()
                val peak = evaluation.worstSpikeMs?.takeIf { it.isFinite() }?.roundToInt()
                val spikes = evaluation.findings.any {
                    it.kind == NetworkFinding.Kind.LATENCY_SPIKES && it.severity == NetworkFinding.Severity.WARNING
                }
                when {
                    evaluation.isUnderLoadAffected -> trf("Ping subiu sob carga até %s.", effectiveRegion)
                    spikes && typical != null && peak != null && peak > typical ->
                        trf("Seu ping típico foi de %d ms, mas chegou a %d ms. Alguns comandos podem demorar a responder.", typical, peak)
                    else -> trf("A rota até %s oscilou no teste.", effectiveRegion)
                }
            }
            GameReadinessVerdict.NOT_READY -> if ((evaluation.packetLossPercentage ?: 0.0) > 0.05) {
                trf("Houve perda de pacotes na rota até %s.", effectiveRegion)
            } else {
                trf("A rota até %s teve atraso ou picos altos.", effectiveRegion)
            }
            GameReadinessVerdict.INCONCLUSIVE -> trf("A rota até %s quase não respondeu. Sem nota desta vez.", effectiveRegion)
        }
        Text(
            text = observedText,
            style = LagCheckTypography.BodySemibold.copy(fontSize = 17.sp, lineHeight = 24.sp),
            color = LagCheckColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space7))

        val loadDelta = evaluation.metrics?.loadImpact?.increaseMilliseconds
            ?.takeIf { evaluation.isUnderLoadAffected && it.isFinite() }
            ?.roundToInt()?.takeIf { it > 0 }
        if (loadDelta != null) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
            Text(
                text = trf("Com a rede ocupada, o ping subiu %d ms. Pause os downloads e teste de novo.", loadDelta),
                style = LagCheckTypography.BodyMedium,
                color = LagCheckColors.TextSecondary
            )
        }

        // 4. Três métricas grandes lado a lado: PING, JITTER, PERDA (40sp Chakra Petch)
        HeroMetricsRow(
            pingValue = formatMsInt(evaluation.pingMs),
            jitterValue = formatMsInt(evaluation.jitterMs),
            lossValue = formatLossLocale(evaluation.packetLossPercentage)
        )

        // 5. Até dois achados curtos com ponto de cor (substitui SOB CARGA: A+ e O QUE MAIS PESOU)
        val shortFindings = buildList<Pair<String, Color>> {
            evaluation.metrics?.loadImpact?.takeIf { loadDelta == null }?.let { impact ->
                // Queda de latência sob carga é ruído de medição: mostra +0, nunca valor negativo.
                val delta = impact.increaseMilliseconds.roundToInt().coerceAtLeast(0)
                val signed = "+$delta"
                val dotColor = when (impact.bufferbloatGrade) {
                    BufferbloatGrade.A_PLUS, BufferbloatGrade.A, BufferbloatGrade.B -> LagCheckColors.Good
                    BufferbloatGrade.C -> LagCheckColors.SemanticCaution
                    BufferbloatGrade.D, BufferbloatGrade.F -> LagCheckColors.CoralWarning
                }
                add(trf("Rede ocupada: %s ms", signed) to dotColor)
            }
            evaluation.packetLossPercentage?.let { loss ->
                if (loss <= 0.05) {
                    add(tr("Sem perda de pacotes") to LagCheckColors.Good)
                } else {
                    val dotColor = if (evaluation.verdict == GameReadinessVerdict.NOT_READY || loss >= 2.0) {
                        LagCheckColors.CoralWarning
                    } else {
                        LagCheckColors.SemanticCaution
                    }
                    add(trf("Perda de pacotes: %s%%", formatLossLocale(loss)) to dotColor)
                }
            }
            if (size < 2) {
                evaluation.findings
                    .filter { it.kind != NetworkFinding.Kind.LOAD_DEGRADATION && it.kind != NetworkFinding.Kind.PACKET_LOSS }
                    .forEach { finding ->
                        if (size < 2) {
                            val color = when (finding.severity) {
                                NetworkFinding.Severity.POSITIVE -> LagCheckColors.Good
                                NetworkFinding.Severity.WARNING -> LagCheckColors.SemanticCaution
                                NetworkFinding.Severity.NEGATIVE -> LagCheckColors.CoralWarning
                                NetworkFinding.Severity.NEUTRAL -> LagCheckColors.TextMuted
                            }
                            add(finding.label to color)
                        }
                    }
            }
        }.take(2)

        if (shortFindings.isNotEmpty()) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
            Column(verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5)) {
                shortFindings.forEach { (text, dotColor) ->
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
            }
        }

        Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

        // 6. Bloco curto do limite da medição
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LagCheckRadius.md))
                .background(LagCheckColors.Surface)
                .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3_5),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
        ) {
            Text(
                text = if (evaluation.regionIsGameScope) trf("Região do jogo (estimativa) · %s", effectiveRegion)
                else trf("Rota de referência · %s", effectiveRegion),
                style = LagCheckTypography.BodySemibold.copy(fontSize = 13.sp),
                color = LagCheckColors.TextPrimary
            )
            Text(
                text = tr("Mede o caminho do seu celular até a região. Não é o servidor da partida."),
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
        }

        if (isWiFiConnection) {
            Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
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

        Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

        // 7, 8, 9. Ações Principais (Ordem: Testar de novo, Ver detalhes, Mandar pro squad)
        val secondaryShape = RoundedCornerShape(LagCheckRadius.md)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
        ) {
            // 7. CTA primário roxo
            PrimaryButton(
                text = tr("TESTAR DE NOVO"),
                onClick = onRetry,
                height = 56.dp
            )

            // 8. Ver detalhes
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(secondaryShape)
                    .background(LagCheckColors.Surface)
                    .clickable { onDetails() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr("Ver detalhes"),
                    style = LagCheckTypography.CtaPrimary,
                    color = LagCheckColors.TextPrimary
                )
            }

            // 9. Botão secundário: Mandar pro squad (abre sheet com card + redes)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(secondaryShape)
                    .background(LagCheckColors.Surface)
                    .clickable { showShareSheet = true },
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        tint = LagCheckColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = tr("Mandar pro squad"),
                        style = LagCheckTypography.CtaPrimary,
                        color = LagCheckColors.TextPrimary
                    )
                }
            }

            if (lastDuelResolution != null && onViewDuelVersus != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(secondaryShape)
                        .background(LagCheckColors.Surface)
                        .clickable { onViewDuelVersus() },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                    ) {
                        DuelActionTrophyIcon(color = LagCheckColors.TextPrimary)
                        Text(
                            text = tr("Ver Confronto do Duelo"),
                            style = LagCheckTypography.CtaPrimary,
                            color = LagCheckColors.TextPrimary
                        )
                    }
                }
            }
        }

        // 9b. Mapa da rota medida abaixo de "Ver detalhes"
        if (RouteMapSupport.canDraw(routeRegionId)) {
            val regionId = routeRegionId!!
            val resultMap = remember(regionId) { RouteMapController() }
            LaunchedEffect(resultMap, evaluation.pingMs) {
                RouteMapSupport.ensureUser(resultMap)
                resultMap.selectRegion(regionId, evaluation.pingMs)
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

        // 10. Anúncio nativo (somente resultado válido, depois das ações)
        if (nativeAd != null) {
            com.lagcheck.android.ads.NativeAdSlot(
                nativeAd,
                Modifier.padding(top = LagCheckSpacing.space6)
            )
        }
        Spacer(modifier = Modifier.height(LagCheckSpacing.space8))
    }
}

@Composable
private fun HeroMetricsRow(
    pingValue: String,
    jitterValue: String,
    lossValue: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
    ) {
        HeroMetricColumn(
            value = pingValue,
            unit = "ms",
            label = tr("PING"),
            modifier = Modifier.weight(1f)
        )
        HeroMetricColumn(
            value = jitterValue,
            unit = "ms",
            label = tr("JITTER"),
            modifier = Modifier.weight(1f)
        )
        HeroMetricColumn(
            value = lossValue,
            unit = "%",
            label = tr("PERDA"),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun HeroMetricColumn(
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
private fun DuelActionTrophyIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.26f, h * 0.16f),
            size = Size(w * 0.48f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = stroke
        )
        drawLine(color, Offset(w * 0.5f, h * 0.58f), Offset(w * 0.5f, h * 0.8f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.32f, h * 0.82f), Offset(w * 0.68f, h * 0.82f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
    }
}
