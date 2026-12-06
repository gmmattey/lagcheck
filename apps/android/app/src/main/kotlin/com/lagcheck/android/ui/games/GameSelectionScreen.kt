package com.lagcheck.android.ui.games

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.window.Dialog
import com.lagcheck.session.CheckMode
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.ui.components.CollapsibleScreenTopBar
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.trf
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.components.StarIcon
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.FavoriteGames

/** Seleção direta: a tela só apresenta arte editorial e nome de jogos já conhecidos. */
@Composable
fun GameSelectionScreen(
    allGames: List<CatalogGame>,
    showBackButton: Boolean = false,
    onBack: () -> Unit,
    onGameSelected: (game: CatalogGame, mode: CheckMode) -> Unit,
    onStartGeneralCheck: () -> Unit,
    defaultCheckMode: CheckMode = CheckMode.COMPLETE,
    recentChecks: List<CheckHistoryItem> = emptyList(),
    favorites: FavoriteGames = FavoriteGames.EMPTY,
    onToggleFavorite: (CatalogGame) -> Unit = {},
    showNativeAd: Boolean = false,
    /** Decisão 160: busca sem resultado local consulta o IGDB ao vivo (sem curadoria humana). */
    igdbResults: List<CatalogGame> = emptyList(),
    igdbSearchInFlight: Boolean = false,
    onIgdbSearch: (query: String) -> Unit = {},
    onGameSearchStarted: (queryLength: Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val nativeAd = if (showNativeAd) {
        com.lagcheck.android.ads.rememberNativeAd(com.lagcheck.session.ads.AdPlacement.GAMES)
    } else null
    var searchQuery by remember { mutableStateOf("") }
    var hasTrackedSearchSession by remember { mutableStateOf(false) }
    var pendingGameToCheck by remember { mutableStateOf<CatalogGame?>(null) }
    pendingGameToCheck?.let { game ->
        GameCheckConfirmationDialog(game, defaultCheckMode, { chosenMode ->
            pendingGameToCheck = null
            onGameSelected(game, chosenMode)
        }, { pendingGameToCheck = null })
    }
    val content = remember(allGames, recentChecks, favorites, searchQuery) {
        gameSelectionContent(allGames, recentChecks, favorites, searchQuery)
    }
    val hasSearchText = searchQuery.isNotBlank()
    // Só consulta o IGDB quando a busca local já veio vazia — nunca duplica uma busca que
    // o catálogo local já respondeu.
    androidx.compose.runtime.LaunchedEffect(searchQuery, content.searchResults.isEmpty()) {
        if (hasSearchText && content.searchResults.isEmpty()) onIgdbSearch(searchQuery) else onIgdbSearch("")
    }
    androidx.compose.runtime.LaunchedEffect(hasSearchText) {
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

    Column(
        modifier = modifier.fillMaxSize().background(LagCheckColors.Background)
    ) {
        CollapsibleScreenTopBar(
            title = tr("Jogos"),
            isCollapsed = isHeaderCollapsed,
            onBack = if (showBackButton) onBack else null
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(horizontal = LagCheckSpacing.space6)
        ) {
            item {
                Spacer(Modifier.height(LagCheckSpacing.space2))
                SearchField(searchQuery) { searchQuery = it }
                Spacer(Modifier.height(LagCheckSpacing.space5))
            }

        if (hasSearchText) {
            if (content.searchResults.isNotEmpty()) {
                item { RailTitle(trf("RESULTADOS (%d)", content.searchResults.size)) }
                items(content.searchResults, key = { "result-${it.id}" }) { game ->
                    GameRow(game, game.id in favorites, onToggleFavorite, { pendingGameToCheck = it })
                }
                item { Spacer(Modifier.height(LagCheckSpacing.space10)) }
            } else if (igdbSearchInFlight) {
                item { SearchingOnline() }
            } else if (igdbResults.isNotEmpty()) {
                item { RailTitle(trf("RESULTADOS (%d)", igdbResults.size)) }
                items(igdbResults, key = { "igdb-result-${it.id}" }) { game ->
                    GameRow(game, game.id in favorites, onToggleFavorite, { pendingGameToCheck = it })
                }
                item { Spacer(Modifier.height(LagCheckSpacing.space10)) }
            } else {
                item { EmptySearch(onStartGeneralCheck) }
            }
        } else {
            if (content.recentGames.isNotEmpty()) {
                item { GameRail(tr("RECENTES"), content.recentGames, favorites, onToggleFavorite, { pendingGameToCheck = it }) }
            }
            if (content.favoriteGames.isNotEmpty()) {
                item { GameRail(tr("FAVORITOS"), content.favoriteGames, favorites, onToggleFavorite, { pendingGameToCheck = it }) }
            }
            item { RailTitle(tr("TODOS OS JOGOS A–Z")) }
            items(content.allGames.chunked(3), key = { row -> "grid-${row.first().id}" }) { row ->
                Row(Modifier.padding(bottom = LagCheckSpacing.space3), horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)) {
                    row.forEach { game ->
                        GameCard(game, game.id in favorites, onToggleFavorite, { pendingGameToCheck = it }, Modifier.weight(1f))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            // A escolha essencial terminou; anúncio nunca entra em busca ou vazio.
            if (nativeAd != null) {
                item(key = "native_ad") {
                    com.lagcheck.android.ads.NativeAdSlot(nativeAd, Modifier.padding(top = LagCheckSpacing.space2, bottom = LagCheckSpacing.space8))
                }
            } else item { Spacer(Modifier.height(LagCheckSpacing.space10)) }
        }
        }
    }
}

/** Barra de busca padronizada com a Home: 12dp de canto, superfície #15181E sem contorno. */
@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    val searchShape = RoundedCornerShape(LagCheckRadius.md)
    val focusManager = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 46.dp)
            .clip(searchShape)
            .background(LagCheckColors.Surface)
            .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5)
    ) {
        com.lagcheck.core.designsystem.components.SearchIcon(
            size = 18.dp,
            color = LagCheckColors.TextMuted
        )
        Box(
            modifier = Modifier.weight(1f),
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
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") }
                    .semantics { contentDescription = tr("Fechar busca") },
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

/** Estrela de favorito: alvo de 44 dp próprio, separado do toque que inicia o Check. */
@Composable
private fun FavoriteToggle(game: CatalogGame, isFavorite: Boolean, onToggle: (CatalogGame) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(44.dp).clip(CircleShape).clickable { onToggle(game) }
            .semantics { contentDescription = if (isFavorite) tr("Remover dos favoritos") else tr("Favoritar") },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(LagCheckColors.Scrim), contentAlignment = Alignment.Center) {
            StarIcon(
                filled = isFavorite,
                size = 17.dp,
                color = if (isFavorite) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextPrimary
            )
        }
    }
}

@Composable
private fun GameCard(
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
            Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(LagCheckRadius.sm)).background(LagCheckColors.Panel)) {
                com.lagcheck.android.ui.components.RemoteGameArtwork(game, Modifier.fillMaxSize())
            }
            Text(
                game.name,
                modifier = Modifier.padding(top = LagCheckSpacing.space2).defaultMinSize(minHeight = 44.dp),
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
            Modifier.weight(1f).defaultMinSize(minHeight = 60.dp).clip(RoundedCornerShape(LagCheckRadius.md))
                .clickable { onClick(game) }
                .semantics { contentDescription = trf("Fazer Check de %s", game.name) },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(width = 80.dp, height = 60.dp).clip(RoundedCornerShape(LagCheckRadius.sm)).background(LagCheckColors.Panel)) {
                com.lagcheck.android.ui.components.RemoteGameArtwork(game, Modifier.fillMaxSize())
            }
            Text(
                game.name,
                modifier = Modifier.weight(1f).padding(horizontal = LagCheckSpacing.space3),
                style = LagCheckTypography.BodySemibold,
                color = LagCheckColors.TextPrimary
            )
        }
        FavoriteToggle(game, isFavorite, onToggleFavorite)
    }
}

@Composable
private fun SearchingOnline() {
    Column(Modifier.fillMaxWidth().padding(vertical = LagCheckSpacing.space6), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr("Procurando no catálogo online..."), style = LagCheckTypography.BodyMedium, color = LagCheckColors.TextMuted)
    }
}

@Composable
private fun EmptySearch(onStartGeneralCheck: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = LagCheckSpacing.space6), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr("Nenhum jogo encontrado"), style = LagCheckTypography.SectionHeader, color = LagCheckColors.TextPrimary)
        Spacer(Modifier.height(LagCheckSpacing.space4))
        PrimaryButton(text = tr("Fazer Check Geral"), onClick = onStartGeneralCheck, modifier = Modifier.width(260.dp), height = 52.dp)
    }
    Spacer(Modifier.height(LagCheckSpacing.space10))
}

private data class GameSelectionContent(
    val allGames: List<CatalogGame>,
    val recentGames: List<CatalogGame>,
    val favoriteGames: List<CatalogGame>,
    val searchResults: List<CatalogGame>
)

private fun gameSelectionContent(
    allGames: List<CatalogGame>,
    recentChecks: List<CheckHistoryItem>,
    favorites: FavoriteGames,
    searchQuery: String
): GameSelectionContent {
    val alphabetical = allGames.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    val recent = recentChecks
        .distinctBy { it.gameId }
        .mapNotNull { check -> alphabetical.firstOrNull { it.id == check.gameId } }
        .take(3)
    val query = searchQuery.trim()
    val results = if (query.isEmpty()) alphabetical else alphabetical.filter {
        it.name.contains(query, ignoreCase = true)
    }
    return GameSelectionContent(
        allGames = alphabetical,
        recentGames = recent,
        favoriteGames = favorites.resolve(alphabetical),
        searchResults = results
    )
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
                    Triple(CheckMode.COMPLETE, tr("Completo · ~1 min"), tr("Repouso + carga · veredito")),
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
