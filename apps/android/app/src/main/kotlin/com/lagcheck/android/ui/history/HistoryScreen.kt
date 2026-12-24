package com.lagcheck.android.ui.history

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.GameReadinessVerdict
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 06 · Histórico (Decisão 167).
 * - < 3 medições comparáveis: último teste em destaque (veredito, explicação de pico comprovado,
 *   curva âmbar em repouso se disponível, Ver detalhes) e progresso até 3 comparáveis.
 * - 3+ medições comparáveis: evolução aberta no topo (período padrão 14 dias: 7/14/30),
 *   curva roxa ping por teste (toque abre detalhes), comparação e lista única cronológica filtrável.
 * - Limpeza via menu `•••` com confirmação; anúncio apenas no rodapé com histórico não vazio.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    catalogGames: List<CatalogGame>,
    historyItems: List<CheckHistoryItem>,
    onBack: () -> Unit,
    onSelectCheck: (CheckHistoryItem) -> Unit,
    onClearHistory: () -> Unit,
    onChooseGame: () -> Unit,
    onHistoryFilterChanged: (filterType: String, filterValue: String) -> Unit = { _, _ -> },
    onHistoryGroupToggled: (gameId: String, isExpanded: Boolean) -> Unit = { _, _ -> },
    routeRegionName: (String) -> String = { tr("Região de referência") },
    showNativeAd: Boolean = false,
    modifier: Modifier = Modifier
) {
    // Mantidos na assinatura por compatibilidade com MainActivity.kt (Decisão 167 remove seções por jogo).
    @Suppress("UNUSED_VARIABLE") val unusedCatalog = catalogGames
    @Suppress("UNUSED_VARIABLE") val unusedGroupToggle = onHistoryGroupToggled

    var selectedWindowDays by remember { mutableIntStateOf(14) }
    var selectedGameId by remember { mutableStateOf<String?>(null) }
    var selectedNetwork by remember { mutableStateOf<String?>(null) }
    var showAllTests by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showConfirmDeleteSheet by remember { mutableStateOf(false) }
    var showPeriodMenu by remember { mutableStateOf(false) }
    var showGameFilterMenu by remember { mutableStateOf(false) }
    var showCompareSheet by remember { mutableStateOf(false) }

    val state = remember(historyItems, selectedWindowDays, selectedGameId, selectedNetwork) {
        buildHistoryPresentationState(
            historyItems = historyItems,
            selectedWindowDays = selectedWindowDays,
            selectedGameId = selectedGameId,
            selectedNetwork = selectedNetwork
        )
    }
    val nativeAd = if (showNativeAd && state.mode !is HistoryPresentationMode.Empty) {
        com.lagcheck.android.ads.rememberNativeAd(com.lagcheck.session.ads.AdPlacement.HISTORY)
    } else null

    val listState = rememberLazyListState()
    val isHeaderCollapsed by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 }
    }

    val contextLabel = remember(state.contextNetwork, state.contextRegionId, state.contextPlatform, AppLocale.language) {
        listOfNotNull(
            networkDisplayLabel(state.contextNetwork),
            state.contextRegionId?.takeIf { it.isNotBlank() }?.let(routeRegionName)?.takeIf { it.isNotBlank() },
            platformDisplayLabel(state.contextPlatform)
        ).joinToString(" · ").takeIf { it.isNotBlank() }
    }

    val selectGameFilter: (String?) -> Unit = { gameId ->
        selectedGameId = gameId
        selectedNetwork = null
        showAllTests = false
        showGameFilterMenu = false
        onHistoryFilterChanged("scope", gameId ?: "all_games")
    }

    val selectWindowDays: (Int) -> Unit = { days ->
        selectedWindowDays = days
        showPeriodMenu = false
        onHistoryFilterChanged("period_days", days.toString())
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            HistoryTopBar(
                onBack = onBack,
                isCollapsed = isHeaderCollapsed,
                showMenuButton = state.mode !is HistoryPresentationMode.Empty,
                menuExpanded = showMenu,
                onToggleMenu = { showMenu = it },
                onRequestClear = {
                    showMenu = false
                    showConfirmDeleteSheet = true
                }
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = LagCheckSpacing.space6)
            ) {
                if (state.networkOptions.size > 1) {
                    item(key = "history_network") {
                        HistoryNetworkFilter(state.networkOptions, state.networkFilter) { network ->
                            selectedNetwork = network
                            showAllTests = false
                            onHistoryFilterChanged("network", network ?: "all_networks")
                        }
                    }
                }
                when (val mode = state.mode) {
                    HistoryPresentationMode.Empty -> {
                        item(key = "history_empty") {
                            HistoryEmptyState(onChooseGame = onChooseGame)
                        }
                    }

                    is HistoryPresentationMode.BelowThreshold -> {
                        if (contextLabel != null) {
                            item(key = "context_line") {
                                HistoryContextLine(
                                    networkType = state.contextNetwork,
                                    contextLabel = contextLabel
                                )
                            }
                        }

                        if (state.effectiveGameId != null || state.gameOptions.size > 1) {
                            item(key = "below_filter_row") {
                                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${tr("ÚLTIMO TESTE")} · ${mode.heroItem.formattedDate.uppercase(AppLocale.javaLocale)}",
                                        style = LagCheckTypography.MonoKicker,
                                        color = LagCheckColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(LagCheckSpacing.space2))
                                    HistoryGameFilterTrigger(
                                        options = state.gameOptions,
                                        selectedGameId = state.effectiveGameId,
                                        expanded = showGameFilterMenu,
                                        onExpandedChange = { showGameFilterMenu = it },
                                        onSelectGame = selectGameFilter
                                    )
                                }
                            }
                        } else {
                            item(key = "hero_kicker") {
                                Spacer(modifier = Modifier.height(LagCheckSpacing.space3))
                                Text(
                                    text = "${tr("ÚLTIMO TESTE")} · ${mode.heroItem.formattedDate.uppercase(AppLocale.javaLocale)}",
                                    style = LagCheckTypography.MonoKicker,
                                    color = LagCheckColors.TextSecondary
                                )
                            }
                        }

                        item(key = "hero_single_test") {
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
                            SingleTestHeroCard(
                                item = mode.heroItem,
                                regionName = routeRegionName,
                                onOpenDetails = onSelectCheck
                            )
                        }

                        item(key = "evolution_progress") {
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
                            EvolutionSectionHeader(
                                showPeriodSelector = state.showPeriodSelector,
                                selectedWindowDays = state.selectedWindowDays,
                                periodMenuExpanded = showPeriodMenu,
                                onPeriodMenuExpandedChange = { showPeriodMenu = it },
                                onSelectWindowDays = selectWindowDays
                            )
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space2_5))
                            EvolutionProgressSection(
                                comparableCount = mode.comparableCount,
                                missingComparableCount = mode.missingComparableCount,
                                networkType = state.contextNetwork,
                                regionId = state.contextRegionId,
                                regionName = routeRegionName
                            )
                        }

                        if (mode.remainingEntries.isNotEmpty()) {
                            val visibleRemaining = if (showAllTests) mode.remainingEntries else mode.remainingEntries.take(3)
                            item(key = "remaining_header") {
                                Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
                                Text(
                                    text = tr("OUTROS TESTES"),
                                    style = LagCheckTypography.MonoKicker,
                                    color = LagCheckColors.TextPrimary
                                )
                                Spacer(modifier = Modifier.height(LagCheckSpacing.space2))
                            }
                            itemsIndexed(
                                items = visibleRemaining,
                                key = { _, item -> "rem_${item.id}" }
                            ) { index, item ->
                                HistoryChronologicalRowItem(
                                    item = item,
                                    showDivider = index < visibleRemaining.lastIndex,
                                    onClick = { onSelectCheck(item) }
                                )
                            }
                            if (mode.remainingEntries.size > 3) {
                                item(key = "remaining_see_all") {
                                    SeeAllToggleRow(
                                        expanded = showAllTests,
                                        totalCount = mode.remainingEntries.size,
                                        onToggle = { showAllTests = !showAllTests }
                                    )
                                }
                            }
                        }

                        item(key = "history_footer") {
                            HistoryFooterNote(hasAdBelow = nativeAd != null)
                        }
                        if (nativeAd != null) {
                            item(key = "native_ad") {
                                com.lagcheck.android.ads.NativeAdSlot(
                                    nativeAd,
                                    Modifier.padding(bottom = LagCheckSpacing.space10)
                                )
                            }
                        }
                    }

                    is HistoryPresentationMode.EvolutionReady -> {
                        if (contextLabel != null) {
                            item(key = "context_line") {
                                HistoryContextLine(
                                    networkType = state.contextNetwork,
                                    contextLabel = contextLabel
                                )
                            }
                        }

                        item(key = "evolution_header") {
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space4))
                            EvolutionSectionHeader(
                                showPeriodSelector = true,
                                selectedWindowDays = state.selectedWindowDays,
                                periodMenuExpanded = showPeriodMenu,
                                onPeriodMenuExpandedChange = { showPeriodMenu = it },
                                onSelectWindowDays = selectWindowDays
                            )
                        }

                        item(key = "evolution_card") {
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space2_5))
                            EvolutionReadyCard(
                                summary = mode.summary,
                                prioritizedGameName = mode.prioritizedGameName,
                                entries = historyItems,
                                onSelectCheck = onSelectCheck,
                                onOpenCompare = { showCompareSheet = true }
                            )
                        }

                        val visibleEntries = if (showAllTests) mode.listEntries else mode.listEntries.take(3)
                        item(key = "latest_tests_header") {
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("ÚLTIMOS TESTES"),
                                    style = LagCheckTypography.MonoKicker,
                                    color = LagCheckColors.TextPrimary
                                )
                                HistoryGameFilterTrigger(
                                    options = state.gameOptions,
                                    selectedGameId = state.effectiveGameId,
                                    expanded = showGameFilterMenu,
                                    onExpandedChange = { showGameFilterMenu = it },
                                    onSelectGame = selectGameFilter
                                )
                            }
                            if (state.effectiveGameId != null) {
                                val activeName = state.gameOptions
                                    .firstOrNull { it.gameId == state.effectiveGameId }
                                    ?.let { localizedGameTitle(it.gameId, it.gameName) }
                                if (activeName != null) {
                                    Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))
                                    ActiveGameFilterChip(
                                        gameName = activeName,
                                        onClear = { selectGameFilter(null) }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(LagCheckSpacing.space1_5))
                        }

                        itemsIndexed(
                            items = visibleEntries,
                            key = { _, item -> "row_${item.id}" }
                        ) { index, item ->
                            HistoryChronologicalRowItem(
                                item = item,
                                showDivider = index < visibleEntries.lastIndex,
                                onClick = { onSelectCheck(item) }
                            )
                        }

                        if (mode.listEntries.size > 3) {
                            item(key = "see_all_tests") {
                                SeeAllToggleRow(
                                    expanded = showAllTests,
                                    totalCount = mode.listEntries.size,
                                    onToggle = { showAllTests = !showAllTests }
                                )
                            }
                        }

                        item(key = "history_footer") {
                            HistoryFooterNote(hasAdBelow = nativeAd != null)
                        }
                        if (nativeAd != null) {
                            item(key = "native_ad") {
                                com.lagcheck.android.ads.NativeAdSlot(
                                    nativeAd,
                                    Modifier.padding(bottom = LagCheckSpacing.space10)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showCompareSheet && state.mode is HistoryPresentationMode.EvolutionReady) {
            val compareContext = listOfNotNull(
                contextLabel,
                trf("%d dias", state.selectedWindowDays)
            ).joinToString(" · ")
            CompareTestsBottomSheet(
                summary = state.mode.summary,
                entries = historyItems,
                contextLabel = compareContext,
                onDismiss = { showCompareSheet = false },
                onSelectCheck = onSelectCheck
            )
        }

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

@Composable
private fun HistoryTopBar(
    onBack: () -> Unit,
    isCollapsed: Boolean,
    showMenuButton: Boolean,
    menuExpanded: Boolean,
    onToggleMenu: (Boolean) -> Unit,
    onRequestClear: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LagCheckColors.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isCollapsed) 56.dp else 64.dp)
                .padding(horizontal = LagCheckSpacing.space6)
                .padding(top = if (isCollapsed) 0.dp else LagCheckSpacing.space2),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val backDesc = tr("Voltar")
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = backDesc }
                    .clickable { onBack() },
                contentAlignment = Alignment.CenterStart
            ) {
                com.lagcheck.core.designsystem.components.ChevronLeftIcon(size = 20.dp, color = LagCheckColors.TextPrimary)
            }

            Text(
                modifier = Modifier.weight(1f),
                textAlign = if (isCollapsed) androidx.compose.ui.text.style.TextAlign.Center else null,
                text = tr("HISTÓRICO"),
                style = if (isCollapsed) {
                    LagCheckTypography.PageTitle.copy(
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        letterSpacing = (-0.4).sp
                    )
                } else {
                    LagCheckTypography.PageTitle
                },
                color = LagCheckColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!showMenuButton) {
                // Contrapeso do voltar, para o título ficar no centro.
                Box(modifier = Modifier.size(48.dp))
            }

            if (showMenuButton) {
                val menuDesc = tr("Opções do histórico")
                Box {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = menuDesc }
                            .clickable { onToggleMenu(!menuExpanded) },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(LagCheckColors.Surface),
                            contentAlignment = Alignment.Center
                        ) {
                            ThreeDotsGlyph(color = LagCheckColors.TextPrimary)
                        }
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { onToggleMenu(false) },
                        containerColor = LagCheckColors.Panel
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = tr("Apagar histórico"),
                                    style = LagCheckTypography.BodyMedium,
                                    color = LagCheckColors.CoralWarning
                                )
                            },
                            onClick = onRequestClear
                        )
                    }
                }
            }
        }

        if (isCollapsed) {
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
private fun ThreeDotsGlyph(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val cy = size.height / 2f
        val r = 1.4.dp.toPx()
        drawCircle(color = color, radius = r, center = Offset(size.width * 0.22f, cy))
        drawCircle(color = color, radius = r, center = Offset(size.width * 0.50f, cy))
        drawCircle(color = color, radius = r, center = Offset(size.width * 0.78f, cy))
    }
}

@Composable
private fun HistoryContextLine(
    networkType: String?,
    contextLabel: String
) {
    Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        HistoryNetworkGlyph(networkType = networkType)
        Text(
            text = contextLabel,
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HistoryEmptyState(onChooseGame: () -> Unit) {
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
            text = tr("Nenhum teste ainda"),
            style = LagCheckTypography.PageTitle.copy(fontSize = 25.sp),
            color = LagCheckColors.TextPrimary
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space2))

        Text(
            text = tr("Escolha um jogo para testar sua conexão."),
            style = LagCheckTypography.BodyMedium,
            color = LagCheckColors.TextMuted,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(LagCheckSpacing.space5))

        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(LagCheckRadius.lg))
                .background(LagCheckColors.Surface)
                .clickable { onChooseGame() }
                .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = tr("Escolher jogo"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = LagCheckColors.TextPrimary
            )
        }
    }
}

@Composable
private fun EvolutionSectionHeader(
    showPeriodSelector: Boolean,
    selectedWindowDays: Int,
    periodMenuExpanded: Boolean,
    onPeriodMenuExpandedChange: (Boolean) -> Unit,
    onSelectWindowDays: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = tr("EVOLUÇÃO DA CONEXÃO"),
            style = LagCheckTypography.MonoKicker,
            color = LagCheckColors.TextSecondary
        )

        if (showPeriodSelector) {
            Box {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(LagCheckRadius.sm))
                        .clickable { onPeriodMenuExpandedChange(!periodMenuExpanded) }
                        .padding(horizontal = LagCheckSpacing.space2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
                ) {
                    Text(
                        text = trf("%d dias", selectedWindowDays),
                        style = LagCheckTypography.Subtext.copy(fontWeight = FontWeight.SemiBold),
                        color = LagCheckColors.TextPrimary
                    )
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = LagCheckColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                DropdownMenu(
                    expanded = periodMenuExpanded,
                    onDismissRequest = { onPeriodMenuExpandedChange(false) },
                    containerColor = LagCheckColors.Panel
                ) {
                    listOf(7, 14, 30).forEach { days ->
                        val selected = days == selectedWindowDays
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = trf("%d dias", days),
                                        style = LagCheckTypography.BodyMedium,
                                        color = if (selected) LagCheckColors.TextPrimary else LagCheckColors.TextSecondary
                                    )
                                    if (selected) {
                                        Spacer(modifier = Modifier.width(LagCheckSpacing.space3))
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = LagCheckColors.AccentPrimaryLight,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            onClick = { onSelectWindowDays(days) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryNetworkFilter(options: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        androidx.compose.material3.TextButton(onClick = { expanded = true }) {
            Text(networkDisplayLabel(selected) ?: tr("Todas as redes"), color = LagCheckColors.AccentPrimaryLight)
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = LagCheckColors.AccentPrimaryLight)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = LagCheckColors.Panel) {
            (listOf(null) + options).forEach { option ->
                DropdownMenuItem(
                    text = { Text(networkDisplayLabel(option) ?: tr("Todas as redes"), color = LagCheckColors.TextPrimary) },
                    onClick = { expanded = false; onSelect(option) }
                )
            }
        }
    }
}

@Composable
private fun HistoryGameFilterTrigger(
    options: List<HistoryGameFilterOption>,
    selectedGameId: String?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectGame: (String?) -> Unit
) {
    if (options.size < 2) return
    Box {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(LagCheckRadius.sm))
                .clickable { onExpandedChange(!expanded) }
                .padding(horizontal = LagCheckSpacing.space2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1_5)
        ) {
            Text(
                text = tr("Filtrar"),
                style = LagCheckTypography.Subtext.copy(fontWeight = FontWeight.SemiBold),
                color = LagCheckColors.AccentPrimaryLight
            )
            FilterSlidersGlyph(color = LagCheckColors.AccentPrimaryLight)
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            containerColor = LagCheckColors.Panel
        ) {
            val allSelected = selectedGameId == null
            DropdownMenuItem(
                text = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Todos os jogos"),
                            style = LagCheckTypography.BodyMedium,
                            color = if (allSelected) LagCheckColors.TextPrimary else LagCheckColors.TextSecondary
                        )
                        if (allSelected) {
                            Spacer(modifier = Modifier.width(LagCheckSpacing.space3))
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = LagCheckColors.AccentPrimaryLight,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                onClick = { onSelectGame(null) }
            )

            options.forEach { option ->
                val selected = option.gameId == selectedGameId
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${localizedGameTitle(option.gameId, option.gameName)} (${option.count})",
                                style = LagCheckTypography.BodyMedium,
                                color = if (selected) LagCheckColors.TextPrimary else LagCheckColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (selected) {
                                Spacer(modifier = Modifier.width(LagCheckSpacing.space3))
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = LagCheckColors.AccentPrimaryLight,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    onClick = { onSelectGame(option.gameId) }
                )
            }
        }
    }
}

@Composable
private fun ActiveGameFilterChip(
    gameName: String,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(LagCheckRadius.pill))
            .background(LagCheckColors.Surface)
            .clickable { onClear() }
            .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space1_5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        Text(
            text = gameName,
            style = LagCheckTypography.Subtext,
            color = LagCheckColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "×",
            style = LagCheckTypography.BodySemibold,
            color = LagCheckColors.AccentPrimaryLight
        )
    }
}

@Composable
private fun FilterSlidersGlyph(color: Color) {
    Canvas(modifier = Modifier.size(15.dp)) {
        val stroke = 1.6.dp.toPx()
        val y1 = size.height * 0.30f
        val y2 = size.height * 0.70f
        drawLine(color, Offset(0f, y1), Offset(size.width, y1), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(0f, y2), Offset(size.width, y2), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(color, radius = 2.2.dp.toPx(), center = Offset(size.width * 0.68f, y1))
        drawCircle(color, radius = 2.2.dp.toPx(), center = Offset(size.width * 0.32f, y2))
    }
}

@Composable
private fun HistoryChronologicalRowItem(
    item: CheckHistoryItem,
    showDivider: Boolean,
    onClick: () -> Unit
) {
    val inconclusive = isInconclusiveItem(item)
    val pingText = if (!inconclusive && item.pingMs != null) {
        trf("%d ms", item.pingMs.roundToInt())
    } else {
        "—"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (showDivider) Modifier.rowDivider() else Modifier)
            .clickable { onClick() }
            .padding(vertical = LagCheckSpacing.space3),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = localizedGameTitle(item.gameId, item.gameName),
                style = LagCheckTypography.BodySemibold,
                color = LagCheckColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
            Text(
                text = item.formattedDate,
                style = LagCheckTypography.Subtext,
                color = LagCheckColors.TextSecondary
            )
            Spacer(modifier = Modifier.height(LagCheckSpacing.space1))
            HistoryVerdictIndicator(verdict = item.verdict)
        }

        Spacer(modifier = Modifier.width(LagCheckSpacing.space3))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1_5)
        ) {
            Text(
                text = pingText,
                style = LagCheckTypography.MonoData.copy(fontSize = 16.sp),
                color = if (pingText == "—") LagCheckColors.TextMuted else LagCheckColors.TextPrimary
            )
            HistoryChevronRight(color = LagCheckColors.TextSecondary)
        }
    }
}

@Composable
private fun SeeAllToggleRow(
    expanded: Boolean,
    totalCount: Int,
    onToggle: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(LagCheckRadius.sm))
            .clickable { onToggle() }
            .padding(vertical = LagCheckSpacing.space2),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = if (expanded) tr("Mostrar menos") else trf("Ver todos (%d)", totalCount),
            style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
            color = LagCheckColors.AccentPrimaryLight
        )
    }
}

@Composable
private fun HistoryFooterNote(hasAdBelow: Boolean) {
    Spacer(modifier = Modifier.height(LagCheckSpacing.space5))
    Text(
        text = tr("Histórico salvo neste dispositivo · até 100 testes"),
        style = LagCheckTypography.MonoSmall,
        color = LagCheckColors.TextMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(modifier = Modifier.height(if (hasAdBelow) LagCheckSpacing.space4 else LagCheckSpacing.space10))
}

@Composable
private fun HistoryVerdictIndicator(verdict: GameReadinessVerdict) {
    val verdictColor = historyVerdictColor(verdict)
    val verdictSymbol = when (verdict) {
        GameReadinessVerdict.READY -> "●"
        GameReadinessVerdict.CAUTION -> "▲"
        GameReadinessVerdict.NOT_READY -> "▲"
        GameReadinessVerdict.INCONCLUSIVE -> "—"
    }
    val verdictText = shortVerdictLabel(verdict)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1_5)
    ) {
        Text(
            text = verdictSymbol,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = verdictColor
        )
        Text(
            text = verdictText,
            style = LagCheckTypography.Subtext.copy(fontWeight = FontWeight.SemiBold),
            color = verdictColor
        )
    }
}

private enum class HistoryNetworkKind { WIFI, CELLULAR, UNKNOWN }

private fun resolveNetworkKind(networkType: String?): HistoryNetworkKind {
    return when (networkType?.trim()?.uppercase(Locale.ROOT)) {
        "WIFI", "WI-FI", "WI_FI", "WLAN" -> HistoryNetworkKind.WIFI
        "CELLULAR", "CELL", "MOBILE", "MOBILE_DATA", "MOBILE DATA", "DADOS MÓVEIS",
        "5G", "4G", "3G", "LTE" -> HistoryNetworkKind.CELLULAR
        else -> HistoryNetworkKind.UNKNOWN
    }
}

@Composable
private fun HistoryNetworkGlyph(networkType: String?) {
    val networkKind = resolveNetworkKind(networkType)
    Canvas(modifier = Modifier.size(14.dp)) {
        scale(scale = size.minDimension / 24f, pivot = Offset.Zero) {
            val color = LagCheckColors.TextSecondary
            val stroke = Stroke(width = 1.8f, cap = StrokeCap.Round)
            when (networkKind) {
                HistoryNetworkKind.WIFI -> {
                    drawArc(color, 222f, 96f, false, Offset(2f, 2f), Size(20f, 20f), style = stroke)
                    drawArc(color, 222f, 96f, false, Offset(6f, 6f), Size(12f, 12f), style = stroke)
                    drawCircle(color, radius = 1.4f, center = Offset(12f, 17.5f))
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
