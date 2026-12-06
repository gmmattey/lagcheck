package com.lagcheck.android.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.data.StabilityHistoryAdapter
import com.lagcheck.android.ui.components.CollapsibleScreenTopBar
import com.lagcheck.core.designsystem.components.rowDivider
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.GameReadinessEvaluation
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.OfficialGameCatalog
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf

/**
 * 06 · Histórico.
 * Paridade 1:1 estrita com o protótipo de alta fidelidade Open Design (Screen 06 · Histórico).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    catalogGames: List<com.lagcheck.domain.model.CatalogGame>,
    historyItems: List<CheckHistoryItem>,
    onBack: () -> Unit,
    onSelectCheck: (CheckHistoryItem) -> Unit,
    onClearHistory: () -> Unit,
    onGoToHome: () -> Unit,
    onHistoryFilterChanged: (filterType: String, filterValue: String) -> Unit = { _, _ -> },
    onHistoryGroupToggled: (gameId: String, isExpanded: Boolean) -> Unit = { _, _ -> },
    routeRegionName: (String) -> String = { it },
    showNativeAd: Boolean = false,
    modifier: Modifier = Modifier
) {
    val nativeAd = if (showNativeAd) com.lagcheck.android.ads.rememberNativeAd(com.lagcheck.session.ads.AdPlacement.HISTORY) else null
    val context = LocalContext.current
    var showConfirmDeleteSheet by remember { mutableStateOf(false) }
    var selectedRitualWindow by remember { mutableStateOf(14) }
    var selectedGameId by remember { mutableStateOf<String?>(null) }
    var selectedNetworkFilter by remember { mutableStateOf<String?>(null) }
    var expandedFilter by remember { mutableStateOf<HistoryFilter?>(null) }

    // Agrupamento por jogo idêntico ao protótipo
    val groupedByGame = remember(historyItems) {
        historyItems.groupBy { it.gameId }
    }

    val effectiveSelectedGameId = remember(selectedGameId, groupedByGame) {
        selectedGameId?.takeIf { groupedByGame.containsKey(it) }
    }
    val selectedGameTitle = remember(effectiveSelectedGameId, groupedByGame) {
        effectiveSelectedGameId?.let { id -> groupedByGame[id]?.firstOrNull()?.gameName ?: id }
    }
    val stabilityResult = remember(historyItems, selectedRitualWindow, effectiveSelectedGameId, selectedNetworkFilter) {
        StabilityHistoryAdapter.evaluate(
            entries = historyItems,
            windowDays = selectedRitualWindow,
            gameIdFilter = effectiveSelectedGameId,
            networkFilter = selectedNetworkFilter
        )
    }
    val visibleGroups = remember(groupedByGame, effectiveSelectedGameId) {
        if (effectiveSelectedGameId == null) groupedByGame
        else groupedByGame.filterKeys { it == effectiveSelectedGameId }
    }

    val listState = rememberLazyListState()
    val isHeaderCollapsed by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            CollapsibleScreenTopBar(
                title = tr("Histórico"),
                isCollapsed = isHeaderCollapsed,
                onBack = null,
                trailingAction = if (historyItems.isNotEmpty()) {
                    {
                        Text(
                            text = tr("Limpar"),
                            fontSize = 13.sp,
                            color = LagCheckColors.TextMuted,
                            modifier = Modifier
                                .clickable { showConfirmDeleteSheet = true }
                                .padding(horizontal = LagCheckSpacing.space2, vertical = LagCheckSpacing.space1_5)
                        )
                    }
                } else null
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = LagCheckSpacing.space6)
            ) {
                // Estado Vazio idêntico ao protótipo
                if (historyItems.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(475.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(55.dp)
                                .clip(CircleShape)
                                .background(LagCheckColors.Surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "—",
                                fontSize = 22.sp,
                                color = LagCheckColors.TextMuted
                            )
                        }

                        Spacer(modifier = Modifier.height(LagCheckSpacing.space3))

                        Text(
                            text = tr("Nenhum check ainda"),
                            style = LagCheckTypography.PageTitle.copy(fontSize = 25.sp),
                            color = LagCheckColors.TextPrimary
                        )

                        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

                        Text(
                            text = tr("Faça seu primeiro teste na Home"),
                            style = LagCheckTypography.BodyMedium,
                            color = LagCheckColors.TextMuted,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(LagCheckRadius.lg))
                                .background(LagCheckColors.Surface)
                                .clickable { onGoToHome() }
                                .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3)
                        ) {
                            Text(
                                text = tr("Ir para a Home"),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = LagCheckColors.TextPrimary
                            )
                        }
                    }
                }
                if (nativeAd != null) {
                    item(key = "native_ad_empty") {
                        com.lagcheck.android.ads.NativeAdSlot(
                            nativeAd,
                            Modifier.padding(bottom = LagCheckSpacing.space4)
                        )
                    }
                }
            } else {
                // 3. Filtros em uma única linha: cada menu preserva a mesma seleção já aplicada.
                item(key = "history_filters") {
                    val scopeOptions = buildList {
                        add(null to tr("Visão geral"))
                        groupedByGame.forEach { (id, checks) ->
                            add(id to (checks.firstOrNull()?.gameName ?: id))
                        }
                    }
                    val networkOptions = buildList {
                        add(null to tr("Todas as redes"))
                        stabilityResult.availableNetworks.forEach { network ->
                            add(network to (networkDisplayLabel(network) ?: network))
                        }
                    }

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                    ) {
                        if (groupedByGame.size > 1) {
                            HistoryFilterDropdown(
                                label = scopeOptions.first { it.first == effectiveSelectedGameId }.second,
                                options = scopeOptions,
                                selectedKey = effectiveSelectedGameId,
                                expanded = expandedFilter == HistoryFilter.SCOPE,
                                onExpandedChange = { expandedFilter = if (it) HistoryFilter.SCOPE else null },
                                onSelected = {
                                    selectedGameId = it
                                    selectedNetworkFilter = null
                                    expandedFilter = null
                                    onHistoryFilterChanged("scope", it ?: "all_games")
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val windowOptions = listOf(7, 14, 30).map { days ->
                            days.toString() to trf("%d dias", days)
                        }
                        HistoryFilterDropdown(
                            label = windowOptions.first { it.first == selectedRitualWindow.toString() }.second,
                            options = windowOptions,
                            selectedKey = selectedRitualWindow.toString(),
                            expanded = expandedFilter == HistoryFilter.WINDOW,
                            onExpandedChange = { expandedFilter = if (it) HistoryFilter.WINDOW else null },
                            onSelected = { key ->
                                key?.toIntOrNull()?.let {
                                    selectedRitualWindow = it
                                    onHistoryFilterChanged("period_days", it.toString())
                                }
                                expandedFilter = null
                            },
                            modifier = Modifier.weight(1f)
                        )

                        if (effectiveSelectedGameId == null && stabilityResult.availableNetworks.size > 1) {
                            HistoryFilterDropdown(
                                label = networkOptions.first { it.first == selectedNetworkFilter }.second,
                                options = networkOptions,
                                selectedKey = selectedNetworkFilter,
                                expanded = expandedFilter == HistoryFilter.NETWORK,
                                onExpandedChange = { expandedFilter = if (it) HistoryFilter.NETWORK else null },
                                onSelected = {
                                    selectedNetworkFilter = it
                                    expandedFilter = null
                                    onHistoryFilterChanged("network", it ?: "all_networks")
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 4. Bloco único de estabilidade (gráfico de ping + 4 anéis)
                if (stabilityResult.points.isNotEmpty() || stabilityResult.inconclusiveCount > 0) {
                    item(key = "stability_evolution") {
                        Spacer(modifier = Modifier.height(LagCheckSpacing.space3_5))
                        StabilityEvolutionBlock(
                            summary = stabilityResult,
                            selectedGameTitle = selectedGameTitle,
                            regionName = routeRegionName
                        )
                    }
                }

                if (nativeAd != null) {
                    item(key = "native_ad") {
                        com.lagcheck.android.ads.NativeAdSlot(
                            nativeAd,
                            Modifier.padding(top = LagCheckSpacing.space4, bottom = LagCheckSpacing.space1_5)
                        )
                    }
                }

                // 5. Seções por jogo direto sobre superfície limpa (sem card dentro de card)
                visibleGroups.forEach { (gameId, checks) ->
                    val catalogGame = catalogGames.firstOrNull { it.id == gameId }
                        ?: (OfficialGameCatalog.games + OfficialGameCatalog.pendingExpansion).firstOrNull { it.id == gameId }
                        ?: com.lagcheck.domain.model.CatalogGame(gameId, checks.first().gameName, "Online", drawableResName = "")

                    item(key = "group_$gameId") {
                        var isExpanded by remember { mutableStateOf(false) }
                        val latestCheck = checks.maxByOrNull { it.timestamp }
                        val groupShape = RoundedCornerShape(LagCheckRadius.md)
                        Column(
                            modifier = Modifier
                                .padding(top = LagCheckSpacing.space3)
                                .fillMaxWidth()
                                .shadow(elevation = 4.dp, shape = groupShape)
                                .clip(groupShape)
                                .background(LagCheckColors.Surface)
                                .padding(start = LagCheckSpacing.space4_5, end = LagCheckSpacing.space4_5, top = LagCheckSpacing.space1_5, bottom = LagCheckSpacing.space1)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        isExpanded = !isExpanded
                                        onHistoryGroupToggled(gameId, isExpanded)
                                    }
                                    .padding(top = LagCheckSpacing.space3, bottom = LagCheckSpacing.space2_5),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(LagCheckRadius.sm))
                                        .background(LagCheckColors.Panel)
                                ) {
                                    com.lagcheck.android.ui.components.RemoteGameArtwork(catalogGame, Modifier.fillMaxSize())
                                }
                                Spacer(modifier = Modifier.width(LagCheckSpacing.space3))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = catalogGame.name,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = LagCheckColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                                    ) {
                                        HistoryNetworkGlyph(latestCheck)
                                        Text(
                                            text = if (checks.size == 1) tr("1 check") else trf("%d checks", checks.size),
                                            fontSize = 12.sp,
                                            color = LagCheckColors.TextMuted
                                        )
                                    }
                                }
                                latestCheck?.let { check ->
                                    HistoryVerdictIndicator(check)
                                }
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = LagCheckColors.TextMuted,
                                    modifier = Modifier
                                        .padding(start = LagCheckSpacing.space1)
                                        .size(20.dp)
                                        .rotate(if (isExpanded) 180f else 0f)
                                )
                            }
                            if (isExpanded) {
                                checks.forEachIndexed { index, item ->
                                    HistoryRowItem(item = item, showDivider = index < checks.lastIndex, onClick = { onSelectCheck(item) })
                                }
                            }
                        }
                    }
                }

                // Nota de rodapé
                item {
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space7))
                    Text(
                        text = tr("Histórico salvo neste dispositivo · até 100 checks"),
                        style = LagCheckTypography.MonoSmall,
                        color = LagCheckColors.TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space10))
                }
            }
            }
        }

        // Sheet de Confirmação para Apagar Todo o Histórico
        if (showConfirmDeleteSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

            ModalBottomSheet(
                onDismissRequest = { showConfirmDeleteSheet = false },
                sheetState = sheetState,
                containerColor = LagCheckColors.Surface,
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
                        .padding(bottom = LagCheckSpacing.space8)
                ) {
                    Text(
                        text = tr("Apagar todo o histórico?"),
                        style = LagCheckTypography.SectionHeader.copy(fontSize = 24.sp),
                        color = LagCheckColors.TextPrimary
                    )

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

                    Text(
                        text = tr("Esta ação não pode ser desfeita."),
                        style = LagCheckTypography.BodyMedium,
                        color = LagCheckColors.TextMuted
                    )

                    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                    ) {
                        // Cancelar
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(LagCheckRadius.lg))
                                .background(LagCheckColors.Panel)
                                .clickable { showConfirmDeleteSheet = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("Cancelar"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LagCheckColors.TextPrimary
                            )
                        }

                        // Apagar (Coral Solar destrutivo)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(LagCheckRadius.lg))
                                .background(LagCheckColors.CoralWarning)
                                .clickable {
                                    showConfirmDeleteSheet = false
                                    onClearHistory()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tr("Apagar"),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class HistoryNetworkKind { WIFI, CELLULAR, UNKNOWN }

private fun CheckHistoryItem?.historyNetworkKind(): HistoryNetworkKind {
    val network = this?.observedNetwork?.takeUnless { it.isBlank() } ?: this?.connectionType
    return when (network?.trim()?.uppercase(java.util.Locale.ROOT)) {
        "WIFI", "WI-FI", "WI_FI" -> HistoryNetworkKind.WIFI
        "CELLULAR", "CELL", "MOBILE", "MOBILE_DATA", "MOBILE DATA", "DADOS MÓVEIS" -> HistoryNetworkKind.CELLULAR
        else -> HistoryNetworkKind.UNKNOWN
    }
}

@Composable
private fun HistoryNetworkGlyph(latestCheck: CheckHistoryItem?) {
    val networkKind = latestCheck.historyNetworkKind()
    Canvas(modifier = Modifier.size(16.dp)) {
        scale(scale = size.minDimension / 24f, pivot = Offset.Zero) {
            val color = LagCheckColors.TextMuted
            val stroke = Stroke(width = 1.7f, cap = StrokeCap.Round)
            when (networkKind) {
                HistoryNetworkKind.WIFI -> {
                    drawArc(color, 222f, 96f, false, Offset(2f, 2f), Size(20f, 20f), style = stroke)
                    drawArc(color, 222f, 96f, false, Offset(6f, 6f), Size(12f, 12f), style = stroke)
                    drawCircle(color, radius = 1.35f, center = Offset(12f, 17.5f))
                }
                HistoryNetworkKind.CELLULAR -> {
                    drawRoundRect(color, Offset(3f, 15f), Size(3f, 6f), CornerRadius(0.8f))
                    drawRoundRect(color, Offset(8f, 11f), Size(3f, 10f), CornerRadius(0.8f))
                    drawRoundRect(color, Offset(13f, 7f), Size(3f, 14f), CornerRadius(0.8f))
                    drawRoundRect(color, Offset(18f, 3f), Size(3f, 18f), CornerRadius(0.8f))
                }
                HistoryNetworkKind.UNKNOWN -> {
                    drawCircle(color, radius = 9f, center = Offset(12f, 12f), style = stroke)
                    drawLine(color, Offset(3f, 12f), Offset(21f, 12f), stroke.width, StrokeCap.Round)
                    drawArc(color, 90f, 180f, false, Offset(7f, 3f), Size(10f, 18f), style = stroke)
                    drawArc(color, 270f, 180f, false, Offset(7f, 3f), Size(10f, 18f), style = stroke)
                }
            }
        }
    }
}

private enum class HistoryFilter {
    SCOPE,
    WINDOW,
    NETWORK
}

@Composable
private fun HistoryFilterDropdown(
    label: String,
    options: List<Pair<String?, String>>,
    selectedKey: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelected: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(LagCheckRadius.sm)

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .shadow(elevation = if (expanded) 4.dp else 1.dp, shape = shape)
                .clip(shape)
                .background(if (expanded) LagCheckColors.Panel else LagCheckColors.Surface)
                .clickable { onExpandedChange(!expanded) }
                .padding(horizontal = LagCheckSpacing.space3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1_5)
        ) {
            Text(
                text = label,
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = LagCheckColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            shape = shape,
            containerColor = LagCheckColors.Panel
        ) {
            options.forEach { (key, optionLabel) ->
                val selected = key == selectedKey
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = optionLabel,
                                style = LagCheckTypography.MonoSmall,
                                color = if (selected) LagCheckColors.TextPrimary else LagCheckColors.TextMuted,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = LagCheckColors.AccentPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    onClick = { onSelected(key) }
                )
            }
        }
    }
}

@Composable
private fun HistoryRowItem(
    item: CheckHistoryItem,
    showDivider: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (showDivider) Modifier.rowDivider() else Modifier)
            .clickable { onClick() }
            .padding(vertical = LagCheckSpacing.space3)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HistoryVerdictIndicator(item)
            Text(text = item.formattedDate, fontSize = 12.sp, color = LagCheckColors.TextMuted)
        }
        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
        Text(text = item.metricsString, style = LagCheckTypography.MonoSmall, color = LagCheckColors.TextMuted)
    }
}

@Composable
private fun HistoryVerdictIndicator(item: CheckHistoryItem) {
    val verdictColor = when (item.verdict) {
        GameReadinessVerdict.READY -> LagCheckColors.Good
        GameReadinessVerdict.CAUTION -> LagCheckColors.SemanticCaution
        GameReadinessVerdict.NOT_READY -> LagCheckColors.CoralWarning
        GameReadinessVerdict.INCONCLUSIVE -> LagCheckColors.TextMuted
    }
    val verdictText = when (item.verdict) {
        GameReadinessVerdict.READY -> tr("Pronto para Ranked")
        GameReadinessVerdict.CAUTION -> tr("Condições Instáveis")
        GameReadinessVerdict.NOT_READY -> tr("Eu Evitaria Ranked Agora")
        GameReadinessVerdict.INCONCLUSIVE -> tr("— INCONCLUSIVO")
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        if (item.verdict != GameReadinessVerdict.INCONCLUSIVE) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(verdictColor))
        }
        Text(
            text = verdictText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = verdictColor
        )
    }
}
