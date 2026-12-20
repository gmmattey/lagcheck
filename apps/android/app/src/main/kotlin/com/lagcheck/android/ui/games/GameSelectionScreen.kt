package com.lagcheck.android.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.ui.components.CollapsibleScreenTopBar
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.FavoriteGames
import com.lagcheck.session.CheckMode

/** Seleção direta: a tela só apresenta arte editorial e nome de jogos já conhecidos. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameSelectionScreen(
    allGames: List<CatalogGame>,
    showBackButton: Boolean = false,
    onOpenHistory: () -> Unit = {},
    onBack: () -> Unit,
    onGameSelected: (game: CatalogGame, mode: CheckMode) -> Unit,
    onStartGeneralCheck: () -> Unit,
    defaultCheckMode: CheckMode = CheckMode.COMPLETE,
    recentChecks: List<CheckHistoryItem> = emptyList(),
    favorites: FavoriteGames = FavoriteGames.EMPTY,
    onToggleFavorite: (CatalogGame) -> Unit = {},
    showNativeAd: Boolean = false,
    onGameSearchStarted: (queryLength: Int) -> Unit = {},
    catalogFailed: Boolean = false,
    onRetryCatalog: () -> Unit = {},
    onSearchQuery: (String) -> Unit = {},
    onReachEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    var searchQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) { onSearchQuery(searchQuery) }
    var hasTrackedSearchSession by remember { mutableStateOf(false) }
    var pendingGameToCheck by remember { mutableStateOf<CatalogGame?>(null) }
    var platformFilter by remember { mutableStateOf(PlatformFilter.ALL) }
    var historyFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var sortOrder by remember { mutableStateOf(GameSortOrder.NAME_ASC) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    val hasActiveFilters = platformFilter != PlatformFilter.ALL || historyFilter != HistoryFilter.ALL
    val activeFilterCount = (if (platformFilter != PlatformFilter.ALL) 1 else 0) +
        (if (historyFilter != HistoryFilter.ALL) 1 else 0)
    val hasActiveSelection = hasActiveFilters || sortOrder != GameSortOrder.NAME_ASC

    val handleFavoriteToggle = quickAccessAction(favorites, onToggleFavorite)
    val content = remember(allGames, recentChecks, favorites, searchQuery, platformFilter, historyFilter, sortOrder) {
        gameSelectionContent(
            allGames = allGames,
            recentChecks = recentChecks,
            favorites = favorites,
            searchQuery = searchQuery,
            platformFilter = platformFilter,
            historyFilter = historyFilter,
            sortOrder = sortOrder
        )
    }
    val hasSearchText = searchQuery.isNotBlank()
    val nativeAd = if (showNativeAd && !hasSearchText && !hasActiveFilters && content.catalogGames.isNotEmpty()) {
        com.lagcheck.android.ads.rememberNativeAd(com.lagcheck.session.ads.AdPlacement.GAMES)
    } else null
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(hasSearchText) {
        if (hasSearchText && !hasTrackedSearchSession) {
            onGameSearchStarted(searchQuery.trim().length)
            hasTrackedSearchSession = true
        } else if (!hasSearchText) {
            hasTrackedSearchSession = false
        }
    }
    val listState = rememberLazyListState()
    val isHeaderCollapsed by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 }
    }

    pendingGameToCheck?.let { game ->
        GameCheckConfirmationDialog(
            game = game,
            defaultMode = defaultCheckMode,
            onConfirm = { chosenMode ->
                pendingGameToCheck = null
                onGameSelected(game, chosenMode)
            },
            onDismiss = { pendingGameToCheck = null }
        )
    }

    if (showFilterSheet) {
        FilterGamesBottomSheet(
            platformFilter = platformFilter,
            historyFilter = historyFilter,
            onPlatformSelected = { platformFilter = it },
            onHistorySelected = { historyFilter = it },
            onClearFilters = {
                platformFilter = PlatformFilter.ALL
                historyFilter = HistoryFilter.ALL
            },
            onDismiss = { showFilterSheet = false }
        )
    }

    Column(
        modifier = modifier.fillMaxSize().background(LagCheckColors.Background)
    ) {
        CollapsibleScreenTopBar(
            title = tr("Jogos"),
            isCollapsed = isHeaderCollapsed || isImeVisible,
            onBack = if (showBackButton) onBack else null,
            trailingAction = {
                val historyDesc = tr("Histórico")
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .semantics { contentDescription = historyDesc }
                        .clickable { onOpenHistory() },
                    contentAlignment = Alignment.CenterEnd
                ) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
                        val stroke = 1.8.dp.toPx()
                        drawCircle(LagCheckColors.TextPrimary, radius = size.width * 0.4f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke))
                        drawLine(LagCheckColors.TextPrimary, center, androidx.compose.ui.geometry.Offset(center.x, size.height * 0.28f), stroke)
                        drawLine(LagCheckColors.TextPrimary, center, androidx.compose.ui.geometry.Offset(size.width * 0.66f, size.height * 0.58f), stroke)
                    }
                }
            }
        )

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = LagCheckSpacing.space6),
            modifier = Modifier.fillMaxSize().padding(horizontal = LagCheckSpacing.space6)
        ) {
            item(key = "search_and_controls") {
                Spacer(Modifier.height(LagCheckSpacing.space2))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                ) {
                    SearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        modifier = Modifier.weight(1f)
                    )
                    FilterControlButton(
                        activeCount = activeFilterCount,
                        stateLabel = activeFilterSummary(platformFilter, historyFilter),
                        onClick = { showFilterSheet = true }
                    )
                    Box {
                        SortControlButton(
                            isActive = sortOrder != GameSortOrder.NAME_ASC,
                            activeLabel = tr(sortOrder.label),
                            onClick = { showSortMenu = true }
                        )
                        SortDropdownMenu(
                            expanded = showSortMenu,
                            selectedOrder = sortOrder,
                            onSelected = {
                                sortOrder = it
                                showSortMenu = false
                            },
                            onDismiss = { showSortMenu = false }
                        )
                    }
                }
                Spacer(Modifier.height(if (hasActiveSelection) LagCheckSpacing.space2 else LagCheckSpacing.space5))
            }

            if (hasActiveSelection) {
                item(key = "active_filters_strip") {
                    ActiveSelectionStrip(
                        platformFilter = platformFilter,
                        historyFilter = historyFilter,
                        sortOrder = sortOrder,
                        onClearPlatform = { platformFilter = PlatformFilter.ALL },
                        onClearHistory = { historyFilter = HistoryFilter.ALL },
                        onOpenSort = { showSortMenu = true },
                        onClearAllFilters = {
                            platformFilter = PlatformFilter.ALL
                            historyFilter = HistoryFilter.ALL
                        }
                    )
                    Spacer(Modifier.height(LagCheckSpacing.space4))
                }
            }

            if (allGames.isEmpty()) {
                item(key = "catalog_state") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = LagCheckSpacing.space8),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                    ) {
                        if (catalogFailed) {
                            Text(tr("Não deu para carregar os jogos."), style = LagCheckTypography.BodyMedium, color = LagCheckColors.TextSecondary)
                            androidx.compose.material3.TextButton(onClick = onRetryCatalog, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text(tr("Tentar de novo"), style = LagCheckTypography.BodySemibold, color = LagCheckColors.AccentPrimary)
                            }
                        } else {
                            androidx.compose.material3.CircularProgressIndicator(color = LagCheckColors.AccentPrimary)
                        }
                    }
                }
            } else if (hasActiveFilters) {
                if (content.filteredGames.isNotEmpty()) {
                    item(key = "filtered_header") {
                        RailTitle(trf("RESULTADOS (%d)", content.filteredGames.size))
                    }
                    items(content.filteredGames.chunked(3), key = { row -> "filtered-grid-${row.first().id}" }) { row ->
                        Row(
                            Modifier.padding(bottom = LagCheckSpacing.space3),
                            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                        ) {
                            row.forEach { game ->
                                GameCard(game, game.id in favorites, handleFavoriteToggle, { pendingGameToCheck = it }, Modifier.weight(1f))
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    item(key = "empty_filtered") {
                        EmptyFilteredGames(
                            onClearFilters = {
                                platformFilter = PlatformFilter.ALL
                                historyFilter = HistoryFilter.ALL
                            }
                        )
                    }
                }
            } else if (hasSearchText) {
                if (content.searchResults.isNotEmpty()) {
                    item(key = "search_results_header") {
                        RailTitle(trf("RESULTADOS (%d)", content.searchResults.size))
                    }
                    items(content.searchResults, key = { "result-${it.id}" }) { game ->
                        GameRow(game, game.id in favorites, handleFavoriteToggle) { pendingGameToCheck = it }
                    }
                    item(key = "search_results_spacer") { Spacer(Modifier.height(LagCheckSpacing.space6)) }
                } else {
                    item(key = "empty_search") { EmptySearch(onStartGeneralCheck) }
                }
            } else {
                if (content.favoriteGames.isNotEmpty()) {
                    item(key = "quick_access_header") { RailTitle(tr("ACESSO RÁPIDO")) }
                    items(content.favoriteGames.chunked(3), key = { row -> "quick-access-${row.first().id}" }) { row ->
                        Row(
                            Modifier.padding(bottom = LagCheckSpacing.space3),
                            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                        ) {
                            row.forEach { game ->
                                GameCard(game, game.id in favorites, handleFavoriteToggle, { pendingGameToCheck = it }, Modifier.weight(1f))
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item(key = "quick_access_spacer") { Spacer(Modifier.height(LagCheckSpacing.space3)) }
                }
                if (content.recentGames.isNotEmpty()) {
                    item(key = "recent_rail") {
                        GameRail(tr("RECENTES"), content.recentGames, favorites, handleFavoriteToggle) { pendingGameToCheck = it }
                    }
                }
                if (content.catalogGames.isNotEmpty()) {
                    item(key = "catalog_header") { RailTitle(tr(sortOrder.catalogHeader)) }
                    items(content.catalogGames.chunked(3), key = { row -> "grid-${row.first().id}" }) { row ->
                        Row(
                            Modifier.padding(bottom = LagCheckSpacing.space3),
                            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                        ) {
                            row.forEach { game ->
                                GameCard(game, game.id in favorites, handleFavoriteToggle, { pendingGameToCheck = it }, Modifier.weight(1f))
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    item(key = "igdb_credit") {
                        // Fim da lista: pede a próxima página.
                        LaunchedEffect(content.catalogGames.size) { onReachEnd() }
                        Text(
                            text = "IGDB",
                            style = LagCheckTypography.BodyMedium.copy(fontSize = 12.sp),
                            color = LagCheckColors.TextMuted,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { uriHandler.openUri("https://www.igdb.com/") }
                                .padding(vertical = LagCheckSpacing.space2)
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "IGDB"
                                }
                        )
                    }
                }
                // A escolha essencial terminou; anúncio nunca entra em busca, filtro ou vazio e fica no fim sem deslocar.
                if (nativeAd != null) {
                    item(key = "native_ad") {
                        com.lagcheck.android.ads.NativeAdSlot(nativeAd, Modifier.padding(top = LagCheckSpacing.space2, bottom = LagCheckSpacing.space4))
                    }
                }
            }
        }
    }
}

/** Barra de busca padronizada com a Home: 12dp de canto, superfície #15181E sem contorno. */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val searchShape = RoundedCornerShape(LagCheckRadius.md)
    val focusManager = LocalFocusManager.current
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(searchShape)
            .background(LagCheckColors.Surface)
            .padding(
                start = LagCheckSpacing.space3_5,
                end = if (query.isEmpty()) LagCheckSpacing.space3_5 else 0.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        com.lagcheck.core.designsystem.components.SearchIcon(
            size = 18.dp,
            color = LagCheckColors.TextMuted
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = LagCheckSpacing.space3),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = tr("Buscar jogo"),
                    style = LagCheckTypography.BodyMedium.copy(fontSize = 14.sp),
                    color = LagCheckColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = LagCheckTypography.BodyMedium.copy(
                    fontSize = 14.sp,
                    color = LagCheckColors.TextPrimary
                ),
                cursorBrush = SolidColor(LagCheckColors.AccentPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") }
                    .semantics {
                        role = Role.Button
                        contentDescription = tr("Limpar busca")
                    },
                contentAlignment = Alignment.Center
            ) {
                com.lagcheck.core.designsystem.components.CloseIcon(
                    size = 15.dp,
                    color = LagCheckColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun FilterControlButton(
    activeCount: Int,
    stateLabel: String,
    onClick: () -> Unit
) {
    val isActive = activeCount > 0
    val shape = RoundedCornerShape(LagCheckRadius.md)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(shape)
            .background(if (isActive) LagCheckColors.AccentPrimarySubtle else LagCheckColors.Surface)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = tr("Filtrar jogos")
                stateDescription = stateLabel
            },
        contentAlignment = Alignment.Center
    ) {
        FilterIcon(
            size = 18.dp,
            color = if (isActive) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextMuted
        )
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 9.dp, end = 9.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(LagCheckColors.AccentPrimaryLight)
            )
        }
    }
}

@Composable
private fun SortControlButton(
    isActive: Boolean,
    activeLabel: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(LagCheckRadius.md)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(shape)
            .background(if (isActive) LagCheckColors.AccentPrimarySubtle else LagCheckColors.Surface)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = tr("Ordenar jogos")
                stateDescription = activeLabel
            },
        contentAlignment = Alignment.Center
    ) {
        SortIcon(
            size = 18.dp,
            color = if (isActive) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextMuted
        )
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 9.dp, end = 9.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(LagCheckColors.AccentPrimaryLight)
            )
        }
    }
}

@Composable
private fun FilterIcon(
    size: androidx.compose.ui.unit.Dp = 18.dp,
    color: Color = LagCheckColors.TextPrimary
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = 1.8.dp.toPx()
        drawLine(color, Offset(w * 0.14f, h * 0.28f), Offset(w * 0.86f, h * 0.28f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.26f, h * 0.50f), Offset(w * 0.74f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.38f, h * 0.72f), Offset(w * 0.62f, h * 0.72f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
private fun SortIcon(
    size: androidx.compose.ui.unit.Dp = 18.dp,
    color: Color = LagCheckColors.TextPrimary
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = 1.8.dp.toPx()
        drawLine(color, Offset(w * 0.14f, h * 0.28f), Offset(w * 0.56f, h * 0.28f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.14f, h * 0.50f), Offset(w * 0.44f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.14f, h * 0.72f), Offset(w * 0.32f, h * 0.72f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.74f, h * 0.24f), Offset(w * 0.74f, h * 0.76f), strokeWidth = stroke, cap = StrokeCap.Round)
        val arrow = Path().apply {
            moveTo(w * 0.61f, h * 0.62f)
            lineTo(w * 0.74f, h * 0.76f)
            lineTo(w * 0.87f, h * 0.62f)
        }
        drawPath(arrow, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun ActiveSelectionStrip(
    platformFilter: PlatformFilter,
    historyFilter: HistoryFilter,
    sortOrder: GameSortOrder,
    onClearPlatform: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenSort: () -> Unit,
    onClearAllFilters: () -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (platformFilter != PlatformFilter.ALL) {
            item(key = "chip_platform") {
                SelectionPill(
                    label = "${tr(platformFilter.label)} ×",
                    description = tr("Remover filtro de plataforma"),
                    highlighted = true,
                    onClick = onClearPlatform
                )
            }
        }
        if (historyFilter != HistoryFilter.ALL) {
            item(key = "chip_history") {
                SelectionPill(
                    label = "${tr(historyFilter.label)} ×",
                    description = tr("Remover filtro de histórico"),
                    highlighted = true,
                    onClick = onClearHistory
                )
            }
        }
        if (sortOrder != GameSortOrder.NAME_ASC) {
            item(key = "chip_sort") {
                SelectionPill(
                    label = tr(sortOrder.label),
                    description = tr("Alterar ordenação"),
                    highlighted = true,
                    onClick = onOpenSort
                )
            }
        }
        if (platformFilter != PlatformFilter.ALL || historyFilter != HistoryFilter.ALL) {
            item(key = "chip_clear_all") {
                SelectionPill(
                    label = tr("Limpar filtros"),
                    description = tr("Limpar filtros"),
                    highlighted = false,
                    onClick = onClearAllFilters
                )
            }
        }
    }
}

@Composable
private fun SelectionPill(
    label: String,
    description: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = description
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(LagCheckRadius.pill))
                .background(if (highlighted) LagCheckColors.AccentPrimarySubtle else LagCheckColors.Panel)
                .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space1_5),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = LagCheckTypography.MonoSmall,
                color = if (highlighted) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SortDropdownMenu(
    expanded: Boolean,
    selectedOrder: GameSortOrder,
    onSelected: (GameSortOrder) -> Unit,
    onDismiss: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(LagCheckRadius.md),
        containerColor = LagCheckColors.Panel
    ) {
        Text(
            text = tr("ORDENAR POR"),
            style = LagCheckTypography.MonoKicker,
            color = LagCheckColors.TextMuted,
            modifier = Modifier.padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space2)
        )
        GameSortOrder.entries.forEach { order ->
            val isSelected = order == selectedOrder
            DropdownMenuItem(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .semantics { selected = isSelected },
                text = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(order.label),
                            style = LagCheckTypography.BodyMedium,
                            color = if (isSelected) LagCheckColors.TextPrimary else LagCheckColors.TextSecondary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = LagCheckColors.AccentPrimaryLight,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                onClick = { onSelected(order) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterGamesBottomSheet(
    platformFilter: PlatformFilter,
    historyFilter: HistoryFilter,
    onPlatformSelected: (PlatformFilter) -> Unit,
    onHistorySelected: (HistoryFilter) -> Unit,
    onClearFilters: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasActiveFilters = platformFilter != PlatformFilter.ALL || historyFilter != HistoryFilter.ALL

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                .padding(bottom = LagCheckSpacing.space8),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space4)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Filtrar jogos"),
                    style = LagCheckTypography.SectionHeader,
                    color = LagCheckColors.TextPrimary
                )
                if (hasActiveFilters) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(LagCheckRadius.md))
                            .clickable(onClick = onClearFilters)
                            .padding(horizontal = LagCheckSpacing.space2),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Limpar filtros"),
                            style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
                            color = LagCheckColors.AccentPrimaryLight
                        )
                    }
                }
            }

            FilterOptionGroup(
                title = tr("PLATAFORMA"),
                options = PlatformFilter.entries,
                selectedOption = platformFilter,
                labelFor = { tr(it.label) },
                onSelected = onPlatformSelected
            )

            FilterOptionGroup(
                title = tr("HISTÓRICO"),
                options = HistoryFilter.entries,
                selectedOption = historyFilter,
                labelFor = { tr(it.label) },
                onSelected = onHistorySelected
            )

            PrimaryButton(
                text = tr("Fechar"),
                onClick = onDismiss,
                height = 48.dp,
                contentColor = Color.White
            )
        }
    }
}

@Composable
private fun <T> FilterOptionGroup(
    title: String,
    options: List<T>,
    selectedOption: T,
    labelFor: (T) -> String,
    onSelected: (T) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        Text(
            text = title,
            style = LagCheckTypography.MonoKicker,
            color = LagCheckColors.TextMuted
        )
        options.chunked(2).forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
            ) {
                rowOptions.forEach { option ->
                    val isSelected = option == selectedOption
                    val optionLabel = labelFor(option)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(LagCheckRadius.md))
                            .background(if (isSelected) LagCheckColors.AccentPrimarySubtle else LagCheckColors.Panel)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { onSelected(option) }
                            )
                            .padding(horizontal = LagCheckSpacing.space3),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                    ) {
                        Text(
                            text = optionLabel,
                            style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
                            color = if (isSelected) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = LagCheckColors.AccentPrimaryLight,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                repeat(2 - rowOptions.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun GameRail(
    title: String,
    games: List<CatalogGame>,
    favorites: FavoriteGames,
    onToggleFavorite: (CatalogGame) -> Unit,
    onGameSelected: (CatalogGame) -> Unit
) {
    RailTitle(title)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)) {
        items(games, key = { "rail-$title-${it.id}" }) { game ->
            GameCard(game, game.id in favorites, onToggleFavorite, onGameSelected, Modifier.width(140.dp))
        }
    }
    Spacer(Modifier.height(LagCheckSpacing.space6))
}

@Composable
private fun RailTitle(title: String) {
    Text(title, style = LagCheckTypography.MonoKicker, color = LagCheckColors.TextMuted)
    Spacer(Modifier.height(LagCheckSpacing.space3))
}

/** Controle do Acesso Rápido: alvo de 48 dp próprio com alto contraste e estado acessível. */
@Composable
private fun FavoriteToggle(game: CatalogGame, isFavorite: Boolean, onToggle: (CatalogGame) -> Unit, modifier: Modifier = Modifier) {
    val label = if (isFavorite) trf("Remover %s do Acesso Rápido", game.name) else trf("Adicionar %s ao Acesso Rápido", game.name)
    val stateLabel = if (isFavorite) tr("No Acesso Rápido") else tr("Fora do Acesso Rápido")
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(
                value = isFavorite,
                role = Role.Checkbox,
                onValueChange = { onToggle(game) }
            )
            .semantics {
                contentDescription = label
                stateDescription = stateLabel
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (isFavorite) LagCheckColors.AccentPrimary else LagCheckColors.Background.copy(alpha = 0.88f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isFavorite) "✓" else "+",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.clearAndSetSemantics { }
            )
        }
    }
}

@Composable
internal fun GameCard(
    game: CatalogGame,
    isFavorite: Boolean,
    onToggleFavorite: (CatalogGame) -> Unit,
    onClick: (CatalogGame) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(LagCheckRadius.sm)).clickable { onClick(game) }
                .semantics { contentDescription = trf("Fazer Check de %s", game.name) }
        ) {
            // Capa é mídia: raio sm (8), igual à linha de busca e ao GameArtwork do iOS.
            Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(LagCheckRadius.sm)).background(LagCheckColors.Panel)) {
                com.lagcheck.android.ui.components.RemoteGameArtwork(game, Modifier.fillMaxSize())
            }
            Text(
                game.name,
                modifier = Modifier.padding(top = LagCheckSpacing.space2),
                style = LagCheckTypography.Subtext.copy(fontWeight = FontWeight.SemiBold),
                color = LagCheckColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        FavoriteToggle(game, isFavorite, onToggleFavorite, Modifier.align(Alignment.TopEnd))
    }
}

/** Resultado de busca: lista vertical A–Z, mais rápida de varrer que um trilho. */
@Composable
private fun GameRow(
    game: CatalogGame,
    isFavorite: Boolean,
    onToggleFavorite: (CatalogGame) -> Unit,
    onClick: (CatalogGame) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(bottom = LagCheckSpacing.space2), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).defaultMinSize(minHeight = 64.dp).clip(RoundedCornerShape(LagCheckRadius.md))
                .clickable { onClick(game) }
                .semantics { contentDescription = trf("Fazer Check de %s", game.name) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(width = 48.dp, height = 64.dp).clip(RoundedCornerShape(LagCheckRadius.sm)).background(LagCheckColors.Panel)) {
                com.lagcheck.android.ui.components.RemoteGameArtwork(game, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).padding(horizontal = LagCheckSpacing.space3)) {
                Text(
                    text = game.name,
                    style = LagCheckTypography.BodySemibold,
                    color = LagCheckColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = game.platformsFormatted,
                    style = LagCheckTypography.Subtext.copy(fontSize = 12.sp),
                    color = LagCheckColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        FavoriteToggle(game, isFavorite, onToggleFavorite)
    }
}

@Composable
private fun EmptySearch(onStartGeneralCheck: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = LagCheckSpacing.space6),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            tr("Nenhum jogo encontrado"),
            style = LagCheckTypography.SectionHeader,
            color = LagCheckColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(LagCheckSpacing.space4))
        PrimaryButton(
            text = tr("Fazer Check Geral"),
            onClick = onStartGeneralCheck,
            modifier = Modifier.fillMaxWidth().widthIn(max = 260.dp),
            height = 52.dp
        )
        Spacer(Modifier.height(LagCheckSpacing.space6))
    }
}

@Composable
private fun EmptyFilteredGames(onClearFilters: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = LagCheckSpacing.space6),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            tr("Nenhum jogo encontrado"),
            style = LagCheckTypography.SectionHeader,
            color = LagCheckColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(LagCheckSpacing.space2))
        Text(
            tr("Nenhum jogo com esses filtros"),
            style = LagCheckTypography.BodyMedium,
            color = LagCheckColors.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(LagCheckSpacing.space4))
        PrimaryButton(
            text = tr("Limpar filtros"),
            onClick = onClearFilters,
            modifier = Modifier.fillMaxWidth().widthIn(max = 260.dp),
            height = 48.dp,
            contentColor = Color.White
        )
        Spacer(Modifier.height(LagCheckSpacing.space6))
    }
}

@Composable
internal fun GameCheckConfirmationDialog(
    game: CatalogGame,
    defaultMode: CheckMode = CheckMode.COMPLETE,
    onConfirm: (CheckMode) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMode by remember(game.id, defaultMode) { mutableStateOf(defaultMode) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LagCheckRadius.lg))
                .background(LagCheckColors.Surface)
                .padding(LagCheckSpacing.space6),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space4)
        ) {
            Text(
                text = game.name,
                style = LagCheckTypography.SectionHeader,
                color = LagCheckColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Column(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
            ) {
                listOf(
                    Triple(CheckMode.COMPLETE, tr("Completo · até 35 s"), tr("Repouso + carga · veredito")),
                    Triple(CheckMode.QUICK, tr("Rápido (20 s)"), tr("Só repouso · sem nota"))
                ).forEach { (modeOption, title, subtitle) ->
                    val isSelected = selectedMode == modeOption
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(LagCheckRadius.md))
                            .background(if (isSelected) LagCheckColors.AccentPrimarySubtle else LagCheckColors.Panel)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { selectedMode = modeOption }
                            )
                            .padding(horizontal = LagCheckSpacing.space3_5, vertical = LagCheckSpacing.space2),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = LagCheckSpacing.space2)) {
                            Text(
                                text = title,
                                style = LagCheckTypography.BodySemibold.copy(fontSize = 14.sp),
                                color = if (isSelected) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextPrimary
                            )
                            Text(
                                text = subtitle,
                                style = LagCheckTypography.Subtext.copy(fontSize = 12.sp),
                                color = LagCheckColors.TextMuted
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = LagCheckColors.AccentPrimaryLight,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Text(
                    text = tr("Vale só para este teste."),
                    style = LagCheckTypography.Subtext.copy(fontSize = 12.sp),
                    color = LagCheckColors.TextMuted
                )
            }
            PrimaryButton(
                text = tr("Testar agora"),
                onClick = { onConfirm(selectedMode) },
                height = 48.dp,
                contentColor = Color.White
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(LagCheckRadius.md))
                    .background(LagCheckColors.Panel)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr("Cancelar"),
                    style = LagCheckTypography.BodySemibold,
                    color = LagCheckColors.TextPrimary
                )
            }
        }
    }
}

@Composable
internal fun quickAccessAction(
    favorites: FavoriteGames,
    onToggle: (CatalogGame) -> Unit
): (CatalogGame) -> Unit {
    var full by remember { mutableStateOf(false) }
    if (full) QuickAccessFullDialog(onDismiss = { full = false })
    return { game ->
        if (game.id !in favorites && favorites.ids.size >= FavoriteGames.MAX) {
            full = true
        } else {
            onToggle(game)
        }
    }
}

@Composable
private fun QuickAccessFullDialog(
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(LagCheckRadius.lg))
                .background(LagCheckColors.Surface)
                .padding(LagCheckSpacing.space6),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space4)
        ) {
            Text(
                text = tr("Acesso Rápido cheio"),
                style = LagCheckTypography.SectionHeader,
                color = LagCheckColors.TextPrimary
            )
            Text(
                text = tr("Remova um jogo para adicionar outro. O limite é de 3 jogos."),
                style = LagCheckTypography.BodyMedium,
                color = LagCheckColors.TextSecondary
            )
            PrimaryButton(
                text = tr("OK"),
                onClick = onDismiss,
                height = 48.dp,
                contentColor = Color.White
            )
        }
    }
}

private enum class PlatformFilter(val label: String) {
    ALL("Todas"),
    MOBILE("Mobile"),
    PC_CONSOLE("PC e consoles")
}

private enum class HistoryFilter(val label: String) {
    ALL("Todos"),
    QUICK_ACCESS("Acesso Rápido"),
    TESTED("Já testados"),
    UNTESTED("Nunca testados")
}

private enum class GameSortOrder(val label: String, val catalogHeader: String) {
    NAME_ASC("Nome A–Z", "TODOS OS JOGOS A–Z"),
    NAME_DESC("Nome Z–A", "TODOS OS JOGOS Z–A"),
    RECENTLY_TESTED("Testados recentemente", "TODOS OS JOGOS")
}

private fun activeFilterSummary(
    platformFilter: PlatformFilter,
    historyFilter: HistoryFilter
): String = buildList {
    if (platformFilter != PlatformFilter.ALL) add(tr(platformFilter.label))
    if (historyFilter != HistoryFilter.ALL) add(tr(historyFilter.label))
}.joinToString(", ").ifEmpty { tr("Sem filtros") }

private data class GameSelectionContent(
    val catalogGames: List<CatalogGame>,
    val recentGames: List<CatalogGame>,
    val favoriteGames: List<CatalogGame>,
    val searchResults: List<CatalogGame>,
    val filteredGames: List<CatalogGame>
)

private fun latestTimestampByGameId(recentChecks: List<CheckHistoryItem>): Map<String, Long> =
    recentChecks.groupBy { it.gameId }.mapValues { (_, items) -> items.maxOf { it.timestamp } }

private fun matchesPlatformFilter(game: CatalogGame, filter: PlatformFilter): Boolean {
    if (filter == PlatformFilter.ALL) return true
    return game.platforms.any { raw ->
        val normalized = raw.trim().lowercase()
        when (filter) {
            PlatformFilter.ALL -> true
            PlatformFilter.MOBILE -> normalized == "mobile" || "android" in normalized || "ios" in normalized || "iphone" in normalized
            PlatformFilter.PC_CONSOLE -> normalized == "pc" || "playstation" in normalized ||
                "xbox" in normalized || "nintendo" in normalized || "switch" in normalized
        }
    }
}

private fun matchesHistoryFilter(
    game: CatalogGame,
    filter: HistoryFilter,
    favorites: FavoriteGames,
    testedGameIds: Set<String>
): Boolean = when (filter) {
    HistoryFilter.ALL -> true
    HistoryFilter.QUICK_ACCESS -> game.id in favorites
    HistoryFilter.TESTED -> game.id in testedGameIds
    HistoryFilter.UNTESTED -> game.id !in testedGameIds
}

private fun sortGames(
    games: List<CatalogGame>,
    sortOrder: GameSortOrder,
    latestTimestampByGameId: Map<String, Long>
): List<CatalogGame> {
    val comparator = when (sortOrder) {
        GameSortOrder.NAME_ASC -> Comparator<CatalogGame> { a, b ->
            String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name).let { if (it != 0) it else a.id.compareTo(b.id) }
        }
        GameSortOrder.NAME_DESC -> Comparator<CatalogGame> { a, b ->
            String.CASE_INSENSITIVE_ORDER.compare(b.name, a.name).let { if (it != 0) it else a.id.compareTo(b.id) }
        }
        GameSortOrder.RECENTLY_TESTED -> Comparator<CatalogGame> { a, b ->
            val tsA = latestTimestampByGameId[a.id]
            val tsB = latestTimestampByGameId[b.id]
            when {
                tsA != null && tsB != null -> tsB.compareTo(tsA).let { cmp ->
                    if (cmp != 0) cmp else String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name)
                }.let { cmp -> if (cmp != 0) cmp else a.id.compareTo(b.id) }
                tsA != null -> -1
                tsB != null -> 1
                else -> String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name).let { cmp ->
                    if (cmp != 0) cmp else a.id.compareTo(b.id)
                }
            }
        }
    }
    return games.sortedWith(comparator)
}

private fun gameSelectionContent(
    allGames: List<CatalogGame>,
    recentChecks: List<CheckHistoryItem>,
    favorites: FavoriteGames,
    searchQuery: String,
    platformFilter: PlatformFilter,
    historyFilter: HistoryFilter,
    sortOrder: GameSortOrder
): GameSelectionContent {
    val deduplicated = allGames.distinctBy { it.id }
    val byId = deduplicated.associateBy { it.id }
    val latestByGameId = latestTimestampByGameId(recentChecks)
    val testedGameIds = latestByGameId.keys
    val sortedCatalog = sortGames(deduplicated, sortOrder, latestByGameId)
    val recent = recentChecks
        .sortedByDescending { it.timestamp }
        .distinctBy { it.gameId }
        .filter { it.gameId !in favorites }
        .mapNotNull { byId[it.gameId] }
        .take(3)
    val query = searchQuery.trim()
    val searchResults = if (query.isEmpty()) {
        sortedCatalog
    } else {
        sortedCatalog.filter { it.name.contains(query, ignoreCase = true) }
    }
    val filteredGames = sortedCatalog.filter { game ->
        (query.isEmpty() || game.name.contains(query, ignoreCase = true)) &&
            matchesPlatformFilter(game, platformFilter) &&
            matchesHistoryFilter(game, historyFilter, favorites, testedGameIds)
    }
    return GameSelectionContent(
        catalogGames = sortedCatalog,
        recentGames = recent,
        favoriteGames = favorites.resolve(deduplicated),
        searchResults = searchResults,
        filteredGames = filteredGames
    )
}
