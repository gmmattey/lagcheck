package com.lagcheck.android.ui.check

import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.aspectRatio
import com.lagcheck.core.designsystem.components.map.RouteMapController
import com.lagcheck.android.ui.components.LagCheckRouteMap
import com.lagcheck.android.ui.components.RouteMapSupport
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.rules.CheckReadingResult
import com.lagcheck.android.ui.CancelReason
import com.lagcheck.android.ui.Screen
import com.lagcheck.android.ui.WifiStageStatus
import com.lagcheck.android.ui.headline
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.session.CheckMode
import kotlin.math.roundToInt

/**
 * 03 · Medição ao Vivo (Trilha Viva de Medição).
 * Paridade 1:1 com o protótipo de alta fidelidade Open Design (Screen 03 · Medição ao vivo).
 * Inclui modal de consentimento de dados móveis (até 50 MB).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckCockpitScreen(
    game: CatalogGame,
    platform: String,
    connectionType: String,
    progressRatio: Float,
    currentPingMs: Double?,
    isPhaseRest: Boolean,
    isWiFi: Boolean,
    isCancelled: Boolean = false,
    cancelReason: CancelReason? = null,
    destinationName: String = "",
    routeRegionId: String? = null,
    routeMap: RouteMapController? = null,
    routeRegionName: (String) -> String = { it },
    restBaseline: Screen.RestBaselineSummary? = null,
    mode: CheckMode = CheckMode.COMPLETE,
    wifiStageStatus: WifiStageStatus = WifiStageStatus.NOT_WIFI,
    wifiReading: CheckReadingResult? = null,
    showMobileDataConsent: Boolean = false,
    limitedWiFi: Boolean = false,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onConfirmMobileData: () -> Unit,
    regionOptions: List<com.lagcheck.android.ui.MainViewModel.RegionCandidate> = emptyList(),
    onChangeRegion: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showRegions by remember { mutableStateOf(false) }
    if (showRegions && !isCancelled) {
        com.lagcheck.android.ui.components.RegionSheet(
            title = tr("Escolha o servidor"), options = regionOptions, selectedId = routeRegionId,
            onSelect = { showRegions = false; onChangeRegion(it) }, onDismiss = { showRegions = false }
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        if (!isCancelled && !showMobileDataConsent) {
            MeasurementLayout(
                game.name, connectionType, mode, routeMap, routeRegionName, onCancel,
                destination = destinationName, regionId = routeRegionId,
                underLoad = !isPhaseRest, ping = if (isPhaseRest) currentPingMs else restBaseline?.p50Ms,
                progress = progressRatio, wifiStatus = wifiStageStatus, wifiReading = wifiReading,
                onChangeRegion = if (regionOptions.isEmpty()) null else ({ showRegions = true })
            )
        } else if (isCancelled) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = LagCheckSpacing.space6)
            ) {
                // Topo: "Cancelar" (esquerda) + Nome do Jogo (direita em mono)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(LagCheckRadius.sm))
                            .clickable { onCancel() }
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .padding(horizontal = LagCheckSpacing.space2),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Cancelar"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = LagCheckColors.TextPrimary
                        )
                    }

                    Text(
                        text = game.name,
                        style = LagCheckTypography.MonoData,
                        color = LagCheckColors.TextMuted
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                // Estado de Conexão Alterada / Cancelada (checkAlert no protótipo)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = tr(cancelReason.headline()),
                        style = LagCheckTypography.SectionHeader.copy(fontSize = 28.sp),
                        color = LagCheckColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
                    val cancelDetail = when (cancelReason) {
                        null, CancelReason.NETWORK_CHANGED -> tr("Sua conexão mudou durante a medição. O resultado parcial foi descartado.")
                        CancelReason.BACKGROUND -> tr("O app saiu da tela durante a medição. O resultado parcial foi descartado.")
                        CancelReason.POOR_QUALITY -> tr("Não chegaram respostas suficientes para concluir a medição com segurança.")
                        CancelReason.UNAVAILABLE -> tr("Não foi possível concluir a medição nesta rota agora.")
                    }
                    Text(
                        text = cancelDetail,
                        style = LagCheckTypography.BodyMedium,
                        color = LagCheckColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = LagCheckSpacing.space8)
                    )
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .border(1.dp, LagCheckColors.Border, RoundedCornerShape(percent = 50))
                            .clickable { onRetry() }
                            .height(48.dp)
                            .padding(horizontal = LagCheckSpacing.space5),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Tentar novamente"),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = LagCheckColors.TextPrimary
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        // Sheet de Consentimento para Uso de Dados Móveis (1:1 com protótipo)
        if (showMobileDataConsent) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
            ModalBottomSheet(
                onDismissRequest = onCancel,
                sheetState = sheetState,
                containerColor = LagCheckColors.Background,
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = LagCheckSpacing.space2_5, bottom = LagCheckSpacing.space4_5)
                            .size(width = 35.dp, height = 4.dp)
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
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(LagCheckColors.AccentPrimarySubtle),
                        contentAlignment = Alignment.Center
                    ) {
                        CellularAntennaIcon()
                    }

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

                    Text(
                        text = if (limitedWiFi) tr("Este Wi-Fi está limitado") else tr("Uso de dados móveis"),
                        style = LagCheckTypography.SectionHeader.copy(fontSize = 24.sp),
                        color = LagCheckColors.TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
                    Text(
                        text = if (limitedWiFi) tr("O sistema trata este Wi-Fi como rede com franquia: roteado do celular ou economia de dados.") else tr("O teste usa dados móveis para avaliar sua conexão sob carga."),
                        style = LagCheckTypography.BodyMedium,
                        color = LagCheckColors.TextMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
                    Text(
                        text = if (limitedWiFi) tr("O teste usa até 50 MB.") else tr("O teste usa até 50 MB de dados móveis."),
                        style = LagCheckTypography.Subtext,
                        color = LagCheckColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space8))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(LagCheckColors.AccentPrimary)
                                .clickable { onConfirmMobileData() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (limitedWiFi) tr("Continuar") else tr("Continuar com dados móveis"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(LagCheckColors.Surface)
                                .clickable { onCancel() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("Cancelar"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LagCheckColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeasurementStep(label: String, done: Boolean, active: Boolean, note: String? = null, unavailable: Boolean = false) {
    val state = when {
        unavailable -> tr("Não foi possível avaliar")
        done -> tr("Concluído")
        active -> tr("Em andamento")
        else -> tr("A seguir")
    }
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { stateDescription = state },
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
    ) {
        Text(
            text = when { done -> "✓"; unavailable -> "–"; active -> "◉"; else -> "○" },
            modifier = Modifier.width(LagCheckSpacing.space5).clearAndSetSemantics { },
            color = when { done -> LagCheckColors.Good; active -> LagCheckColors.AccentPrimaryLight; else -> LagCheckColors.TextSecondary },
            style = LagCheckTypography.BodySemibold
        )
        Column(verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)) {
            Text(label, style = LagCheckTypography.BodySemibold, color = LagCheckColors.TextPrimary)
            if (note != null) Text(note, style = LagCheckTypography.Subtext, color = LagCheckColors.TextSecondary)
        }
    }
}

@Composable
internal fun MeasurementLayout(
    gameName: String,
    connection: String,
    mode: CheckMode,
    routeMap: RouteMapController?,
    regionName: (String) -> String,
    onCancel: () -> Unit,
    locating: Boolean = false,
    destination: String = "",
    regionId: String? = null,
    underLoad: Boolean = false,
    ping: Double? = null,
    progress: Float = 0f,
    wifiStatus: WifiStageStatus = WifiStageStatus.NOT_WIFI,
    wifiReading: CheckReadingResult? = null,
    onChangeRegion: (() -> Unit)? = null
) {
    val quick = mode == CheckMode.QUICK
    val accent = LagCheckColors.AccentPrimaryLight
    val title = when {
        locating -> tr("Buscando a melhor rota")
        quick -> tr("Medindo o ping")
        underLoad -> tr("2 de 2 · Rede ocupada")
        else -> tr("1 de 2 · Rede em repouso")
    }
    val region = destination.ifBlank { regionId?.let(regionName).orEmpty() }
    val wifi = connection.contains("Wi-Fi", ignoreCase = true)
    Column(Modifier.fillMaxSize().background(LagCheckColors.Background).padding(horizontal = LagCheckSpacing.space6)) {
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical = LagCheckSpacing.space3),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text((if (quick) tr("Rápido") else tr("Completo")).uppercase(), style = LagCheckTypography.MonoKicker, color = accent)
                Text(if (quick) "20 s" else tr("Até 35 s + preparo"), style = LagCheckTypography.Subtext, color = LagCheckColors.TextSecondary)
            }
            Text(title.uppercase(), style = LagCheckTypography.PageTitle, color = LagCheckColors.TextPrimary)
            Text(listOf(gameName, if (wifi) "Wi-Fi" else tr("Dados móveis"), region).filter { it.isNotBlank() }.joinToString(" · "),
                style = LagCheckTypography.BodyMedium, color = LagCheckColors.TextSecondary)
            if (routeMap != null && (locating || RouteMapSupport.canDraw(regionId))) {
                LagCheckRouteMap(controller = routeMap, regionName = regionName, framed = false, modifier = Modifier.fillMaxWidth().aspectRatio(1.95f))
            }
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(vertical = LagCheckSpacing.space4),
                verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
            ) {
                Text((if (underLoad) tr("Ping típico em repouso") else tr("Ping até agora")).uppercase(),
                    style = LagCheckTypography.MonoKicker, color = LagCheckColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2), verticalAlignment = Alignment.Bottom) {
                    Text(ping?.roundToInt()?.toString() ?: "—", style = LagCheckTypography.MetricHero, color = LagCheckColors.TextPrimary)
                    if (ping != null) Text("ms", modifier = Modifier.padding(bottom = LagCheckSpacing.space1), style = LagCheckTypography.BodySemibold, color = LagCheckColors.TextSecondary)
                }
                Box(Modifier.fillMaxWidth().height(LagCheckSpacing.space1).clip(RoundedCornerShape(50)).background(LagCheckColors.Border)) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(LagCheckSpacing.space1).background(accent))
                }
                Text(when {
                    locating -> tr("Comparando as rotas disponíveis.")
                    underLoad -> tr("Verificando se o ping sobe com a rede em uso.")
                    else -> tr("Aguardando mais respostas da rota.")
                }, style = LagCheckTypography.Subtext, color = LagCheckColors.TextSecondary)
            }
            if (wifi) {
                val unavailable = wifiStatus == WifiStageStatus.COMPLETED && wifiReading == null
                val note = when {
                    wifiReading != null -> trf("Tempo de resposta local · %d a %d ms", wifiReading.minimum.roundToInt(), wifiReading.peak.roundToInt())
                    unavailable -> tr("Não foi possível avaliar")
                    locating -> tr("A seguir")
                    else -> tr("Medindo…")
                }
                MeasurementStep("Wi-Fi", wifiReading != null, !locating && wifiReading == null, note, unavailable)
            }
            MeasurementStep(if (locating || region.isBlank()) tr("Região de referência") else trf("Rota até %s", region), !locating, locating)
            MeasurementStep(tr("Rede em repouso"), underLoad, !locating && !underLoad)
            if (!quick) MeasurementStep(tr("Rede ocupada"), false, underLoad)
        }
        if (onChangeRegion != null) {
            androidx.compose.material3.TextButton(onClick = onChangeRegion, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                Text(tr("Trocar região"), style = LagCheckTypography.BodySemibold, color = accent)
            }
        }
        androidx.compose.material3.TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
            Text(tr("Cancelar"), style = LagCheckTypography.BodySemibold, color = accent)
        }
    }
}

@Composable
private fun CellularAntennaIcon() {
    val tint = LagCheckColors.AccentPrimary
    Canvas(modifier = Modifier.size(40.dp)) {
        val unit = size.width / 40f
        val stroke = 2.5.dp.toPx()
        val center = Offset(20f * unit, 18f * unit)
        drawCircle(tint, radius = 3f * unit, center = center)
        drawLine(tint, Offset(20f * unit, 23f * unit), Offset(20f * unit, 35f * unit), stroke, cap = StrokeCap.Round)
        for (side in listOf(-1f, 1f)) {
            for ((inner, outer, bulge) in listOf(Triple(15f, 11f, 2f), Triple(10f, 6f, 5f))) {
                val path = Path().apply {
                    moveTo((20f + side * (20f - inner)) * unit, outer * unit)
                    quadraticTo((20f + side * (20f - inner + bulge)) * unit, 18f * unit, (20f + side * (20f - inner)) * unit, (36f - outer) * unit)
                }
                drawPath(path, tint, style = Stroke(width = stroke, cap = StrokeCap.Round))
            }
        }
    }
}
