package com.lagcheck.android.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.ui.games.GameCheckConfirmationDialog
import com.lagcheck.android.ui.games.GameCard
import com.lagcheck.android.ui.games.quickAccessAction
import com.lagcheck.android.R
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.ui.components.PlatformHealthBanner
import com.lagcheck.android.ui.components.RemoteGameArtwork
import com.lagcheck.android.ui.components.RouteMapSupport
import com.lagcheck.core.designsystem.components.map.RouteMapController
import com.lagcheck.core.designsystem.components.map.RouteMeasurementMap
import com.lagcheck.android.ui.tr
import com.lagcheck.core.designsystem.components.PrimaryButton
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckTypography
import com.lagcheck.core.designsystem.theme.LagCheckRadius
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.FavoriteGames
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.network.health.PlatformHealth
import com.lagcheck.session.CheckMode
import kotlinx.coroutines.delay

/**
 * 01 · Home Cockpit (Decisão 113).
 * Check Geral de Conexão protagonista com Gauge Circular ("TESTAR" no centro)
 * e atalhos fixos em três colunas.
 */
@Composable
fun HomeScreen(
    selectedGame: CatalogGame,
    platform: String,
    connectionType: String,
    latestCheck: CheckHistoryItem?,
    recentGameChecks: List<Pair<CatalogGame, CheckHistoryItem>> = emptyList(),
    favoriteGames: List<CatalogGame>,
    favorites: FavoriteGames,
    onToggleFavorite: (CatalogGame) -> Unit,
    popularGames: List<CatalogGame> = emptyList(),
    onStartCheck: () -> Unit,
    onStartGeneralWithMode: (CheckMode) -> Unit = { onStartCheck() },
    onStartGameCheck: (CatalogGame) -> Unit = {},
    onStartGameCheckWithMode: (CatalogGame, CheckMode) -> Unit = { game, _ -> onStartGameCheck(game) },
    defaultCheckMode: CheckMode = CheckMode.COMPLETE,
    onOpenGames: () -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenLatestResult: () -> Unit,
    onOpenHistoryItem: (CheckHistoryItem) -> Unit = { onOpenLatestResult() },
    platformHealth: PlatformHealth? = null,
    showNativeAd: Boolean = false,
    modifier: Modifier = Modifier
) {
    val nativeAd = if (showNativeAd) com.lagcheck.android.ads.rememberNativeAd(com.lagcheck.session.ads.AdPlacement.HOME) else null
    var heroMode by remember(defaultCheckMode) { mutableStateOf(defaultCheckMode) }
    var pendingGameToCheck by remember { mutableStateOf<CatalogGame?>(null) }

    val toggleShortcut = quickAccessAction(favorites, onToggleFavorite)
    pendingGameToCheck?.let { game ->
        GameCheckConfirmationDialog(
            game = game,
            defaultMode = defaultCheckMode,
            onConfirm = { chosenMode ->
                pendingGameToCheck = null
                onStartGameCheckWithMode(game, chosenMode)
            },
            onDismiss = { pendingGameToCheck = null }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LagCheckColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // 1. Hero full-bleed até o topo (edge-to-edge com fade contínuo na base)
            HomeHeroCarousel(
                recentGameChecks = recentGameChecks,
                fallbackLatestCheck = latestCheck,
                defaultCheckMode = heroMode,
                onChooseMode = { heroMode = it },
                onStartGeneralCheck = { onStartGeneralWithMode(heroMode) },
                onStartGameCheck = { onStartGameCheckWithMode(it, heroMode) },
                onOpenHistoryItem = onOpenHistoryItem
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LagCheckSpacing.space6)
            ) {
                Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

                // 2. Barra de busca logo abaixo da capa principal
                val searchShape = RoundedCornerShape(LagCheckRadius.md)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(searchShape)
                        .background(LagCheckColors.Surface)
                        .clickable { onOpenGames() }
                        .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = LagCheckColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tr("Buscar jogo"),
                        style = LagCheckTypography.BodyMedium.copy(fontSize = 14.sp),
                        color = LagCheckColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (platformHealth != null) {
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space4))
                    PlatformHealthBanner(platformHealth)
                }

                Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

                // 3. Acesso Rápido (pôsteres 3:4 em 3 colunas fixas, sem rolagem lateral)
                val maxQuickAccess = FavoriteGames.MAX
                val gamesList = favoriteGames.take(maxQuickAccess)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                ) {
                    HomeSectionHeader(
                        title = tr("ACESSO RÁPIDO"),
                        onSeeAll = onOpenGames
                    )

                    if (gamesList.isEmpty()) {
                        // Estado vazio compacto: libera espaço vertical para a grade 2x3 de Populares acima da dobra.
                        val emptyShape = RoundedCornerShape(LagCheckRadius.md)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(emptyShape)
                                .background(LagCheckColors.Surface)
                                .clickable { onOpenGames() }
                                .padding(horizontal = LagCheckSpacing.space4),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
                        ) {
                            Text(
                                text = "+",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = LagCheckColors.AccentPrimaryLight
                            )
                            Text(
                                text = tr("Adicionar jogo"),
                                style = LagCheckTypography.BodyMedium.copy(fontSize = 14.sp),
                                color = LagCheckColors.TextSecondary
                            )
                        }
                    } else {
                        val showAddCard = gamesList.size < maxQuickAccess
                        val emptySlots = (maxQuickAccess - gamesList.size - if (showAddCard) 1 else 0).coerceAtLeast(0)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                        ) {
                            gamesList.forEach { game ->
                                GameCard(
                                    game = game,
                                    isFavorite = true,
                                    onToggleFavorite = toggleShortcut,
                                    onClick = { onStartGameCheck(game) },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (showAddCard) {
                                AddFavoriteGameCard(
                                    onClick = onOpenGames,
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(0.75f)
                                )
                            }

                            repeat(emptySlots) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (nativeAd != null) {
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
                }
                                if (nativeAd != null) {
                    com.lagcheck.android.ads.NativeAdSlot(
                        nativeAd,
                        Modifier.padding(top = LagCheckSpacing.space6)
                    )
                }

                // 4. Grade 2x3: POPULARES
                if (popularGames.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                    ) {
                        HomeSectionHeader(
                            title = tr("POPULARES"),
                            onSeeAll = onOpenGames
                        )

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                        ) {
                            popularGames.take(6).chunked(3).forEach { rowGames ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
                                ) {
                                    rowGames.forEach { game ->
                                        GameCard(
                                            game = game,
                                            isFavorite = false,
                                            onToggleFavorite = toggleShortcut,
                                            onClick = { pendingGameToCheck = game },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(3 - rowGames.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Último teste (atalho do Histórico, Decisão 179): só existe quando há teste
                val lastTest = (recentGameChecks.map { it.second } + listOfNotNull(latestCheck)).maxByOrNull { it.timestamp }
                if (lastTest != null) {
                    Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
                    LastTestRow(lastTest, onOpenHistory)
                }

                Spacer(modifier = Modifier.height(LagCheckSpacing.space6))
            }
        }

        // Protege os ícones da barra de status durante a rolagem sobre a arte e o conteúdo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(
                    Brush.verticalGradient(
                        0.0f to LagCheckColors.Background.copy(alpha = 0.85f),
                        1.0f to LagCheckColors.Background.copy(alpha = 0.35f)
                    )
                )
        )
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    onSeeAll: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = LagCheckTypography.MonoSmall,
            color = LagCheckColors.TextSecondary,
            letterSpacing = 1.2.sp
        )

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(LagCheckRadius.sm))
                .clickable { onSeeAll() }
                .padding(horizontal = LagCheckSpacing.space1_5, vertical = LagCheckSpacing.space1),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Ver todos"),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = LagCheckColors.TextSecondary
            )
            Text(
                text = " ›",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = LagCheckColors.TextSecondary
            )
        }
    }
}

@Composable
private fun AddFavoriteGameCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
        .width(114.dp)
        .height(152.dp)
) {
    val shape = RoundedCornerShape(LagCheckRadius.md)
    Box(
        modifier = modifier
            .clip(shape)
            .background(LagCheckColors.Surface)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(horizontal = LagCheckSpacing.space2),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = LagCheckColors.AccentPrimaryLight
            )
            Text(
                text = tr("Adicionar jogo"),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = LagCheckColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Apenas dados já disponíveis no aparelho. O banner não inicia sondas nem consulta localização. */
@Composable
private fun HeroBackdrop(check: CheckHistoryItem?) {
    val controller = remember(check?.id) {
        RouteMapController(animate = false).apply {
            RouteMapSupport.ensureUser(this)
            check?.regionId?.takeIf(RouteMapSupport::canDraw)?.let { selectRegion(it) }
        }
    }
    RouteMeasurementMap(
        controller = controller,
        userLabel = tr("Você"),
        unavailableLabel = "",
        accessibilityText = "",
        regionName = { it },
        modifier = Modifier.fillMaxSize(),
        backdropMode = true
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to LagCheckColors.Background.copy(alpha = 0.68f),
                0.34f to LagCheckColors.Background.copy(alpha = 0.18f),
                0.78f to LagCheckColors.Background.copy(alpha = 0.86f),
                1f to LagCheckColors.Background
            )
        )
    )
}

@Composable
private fun HomeHeroCarousel(
    recentGameChecks: List<Pair<CatalogGame, CheckHistoryItem>>,
    fallbackLatestCheck: CheckHistoryItem?,
    defaultCheckMode: CheckMode,
    onChooseMode: (CheckMode) -> Unit,
    onStartGeneralCheck: () -> Unit,
    onStartGameCheck: (CatalogGame) -> Unit,
    onOpenHistoryItem: (CheckHistoryItem) -> Unit
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val heroHeight = 290.dp + statusBarTop

    if (recentGameChecks.isEmpty()) {
        HomeHeroSlideCard(
            title = tr("PRONTO PRA RANKED?"),
            latestCheck = fallbackLatestCheck,
            defaultCheckMode = defaultCheckMode, onChooseMode = onChooseMode,
            onStartClick = onStartGeneralCheck,
            onOpenCheck = { fallbackLatestCheck?.let(onOpenHistoryItem) },
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
        )
        return
    }

    val pagerState = rememberPagerState(pageCount = { recentGameChecks.size })
    val isDragged by pagerState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pagerState, recentGameChecks.size, isDragged) {
        if (!isDragged && recentGameChecks.size > 1) {
            while (true) {
                delay(5_000L)
                val nextPage = (pagerState.currentPage + 1) % recentGameChecks.size
                pagerState.animateScrollToPage(nextPage)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2)
    ) {
        Box(Modifier.fillMaxWidth().height(heroHeight)) {
            HeroBackdrop(recentGameChecks.getOrNull(pagerState.currentPage)?.second ?: fallbackLatestCheck)
            HorizontalPager(
                state = pagerState,
                pageSpacing = 0.dp,
                modifier = Modifier.fillMaxWidth()
            ) { page ->
                val (game, check) = recentGameChecks[page]
                HomeHeroGameSlideCard(
                    game = game,
                    latestCheck = check,
                    defaultCheckMode = defaultCheckMode, onChooseMode = onChooseMode,
                    onStartClick = { onStartGameCheck(game) },
                    onOpenCheck = { onOpenHistoryItem(check) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeight)
                )
            }
        }

        if (recentGameChecks.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(recentGameChecks.size) { index ->
                    val active = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .width(if (active) 18.dp else 6.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(if (active) LagCheckColors.AccentPrimary else LagCheckColors.TextTertiary)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeroSlideCard(
    title: String,
    latestCheck: CheckHistoryItem?,
    defaultCheckMode: CheckMode,
    onChooseMode: (CheckMode) -> Unit,
    onStartClick: () -> Unit,
    onOpenCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        HeroBackdrop(latestCheck)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(
                    start = LagCheckSpacing.space6,
                    end = LagCheckSpacing.space6,
                    top = LagCheckSpacing.space3,
                    bottom = LagCheckSpacing.space4
                ),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    HeroLastCheckPill(
                        latestCheck = latestCheck,
                        onClick = onOpenCheck
                    )
                }
                Spacer(modifier = Modifier.width(LagCheckSpacing.space2))
                HeroModeBadge(defaultCheckMode, onChooseMode)
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space3)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.lagcheck_wordmark_official),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    modifier = Modifier.height(34.dp)
                )

                Text(
                    text = title,
                    style = LagCheckTypography.VerdictHero.copy(fontSize = 32.sp, lineHeight = 34.sp),
                    color = LagCheckColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                PrimaryButton(
                    text = tr("TESTAR AGORA"),
                    onClick = onStartClick,
                    height = 46.dp,
                    contentColor = Color.White
                )
            }
        }
    }
}

/**
 * Hero com jogo testado recentemente: capa inteira 3:4 à direita do nome em Barlow Semi Condensed 800,
 * sobre o mapa da rota, pílula de status acima do nome (nunca sobrepõe a arte).
 */
@Composable
private fun HomeHeroGameSlideCard(
    game: CatalogGame,
    latestCheck: CheckHistoryItem,
    defaultCheckMode: CheckMode,
    onChooseMode: (CheckMode) -> Unit,
    onStartClick: () -> Unit,
    onOpenCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = LagCheckSpacing.space6, top = LagCheckSpacing.space3)
        ) {
            HeroModeBadge(defaultCheckMode, onChooseMode)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(
                    start = LagCheckSpacing.space6,
                    end = LagCheckSpacing.space6,
                    top = LagCheckSpacing.space3,
                    bottom = LagCheckSpacing.space4
                ),
            verticalArrangement = Arrangement.Bottom
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space4)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space2_5)
                ) {
                    HeroLastCheckPill(
                        latestCheck = latestCheck,
                        onClick = onOpenCheck
                    )

                    Text(
                        text = game.name.uppercase(),
                        style = LagCheckTypography.VerdictHero.copy(fontSize = 30.sp, lineHeight = 32.sp),
                        color = LagCheckColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(width = 92.dp, height = 122.dp)
                        .clip(RoundedCornerShape(LagCheckRadius.md))
                        .background(LagCheckColors.Surface)
                ) {
                    RemoteGameArtwork(
                        game = game,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(LagCheckSpacing.space4))

            PrimaryButton(
                text = tr("TESTAR AGORA"),
                onClick = onStartClick,
                height = 46.dp,
                contentColor = Color.White
            )
        }
    }
}

@Composable
private fun HeroModeBadge(mode: CheckMode, choose: (CheckMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val quick = tr("Rápido · 20 s")
    val complete = tr("Completo · até 35 s")
    Box {
        Text(
            text = (if (mode == CheckMode.QUICK) quick else complete) + " ▾",
            style = LagCheckTypography.MonoSmall,
            color = LagCheckColors.TextPrimary,
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(LagCheckColors.Background.copy(alpha = 0.72f))
                .clickable { expanded = true }
                .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space3)
        )
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(tr("Vale só para este teste."), modifier = Modifier.padding(horizontal = LagCheckSpacing.space4))
            listOf(CheckMode.QUICK to quick, CheckMode.COMPLETE to complete).forEach { (value, label) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(label) },
                    onClick = { choose(value); expanded = false }
                )
            }
        }
    }
}

@Composable
private fun HeroLastCheckPill(
    latestCheck: CheckHistoryItem?,
    onClick: () -> Unit
) {
    val pillShape = RoundedCornerShape(percent = 50)
    if (latestCheck == null) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(LagCheckColors.Background.copy(alpha = 0.72f))
                .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space1_5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1_5)
        ) {
            Text(
                text = "—",
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.TextMuted
            )
            Text(
                text = tr("Nenhum teste ainda"),
                style = LagCheckTypography.MonoSmall,
                color = LagCheckColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    val symbol = when (latestCheck.verdict) {
        GameReadinessVerdict.READY -> "●"
        GameReadinessVerdict.CAUTION, GameReadinessVerdict.NOT_READY -> "▲"
        GameReadinessVerdict.INCONCLUSIVE -> "—"
    }
    val verdictName = when (latestCheck.verdict) {
        GameReadinessVerdict.READY -> tr("PRONTO PARA RANKED")
        GameReadinessVerdict.CAUTION -> tr("CONDIÇÕES INSTÁVEIS")
        GameReadinessVerdict.NOT_READY -> tr("EU EVITARIA RANKED AGORA")
        GameReadinessVerdict.INCONCLUSIVE -> tr("INCONCLUSIVO")
    }
    val verdictColor = when (latestCheck.verdict) {
        GameReadinessVerdict.READY -> LagCheckColors.Good
        GameReadinessVerdict.CAUTION -> LagCheckColors.SemanticCaution
        GameReadinessVerdict.NOT_READY -> LagCheckColors.CoralWarning
        GameReadinessVerdict.INCONCLUSIVE -> LagCheckColors.TextMuted
    }

    Row(
        modifier = Modifier
            .clip(pillShape)
            .background(LagCheckColors.Background.copy(alpha = 0.72f))
            .clickable { onClick() }
            .padding(horizontal = LagCheckSpacing.space3, vertical = LagCheckSpacing.space1_5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1_5)
    ) {
        Text(
            text = symbol,
            style = LagCheckTypography.MonoSmall,
            color = verdictColor
        )
        Text(
            text = verdictName,
            style = LagCheckTypography.MonoSmall,
            color = LagCheckColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Text(
            text = "›",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = LagCheckColors.TextMuted
        )
    }
}

@Composable
private fun LastTestRow(item: CheckHistoryItem, onClick: () -> Unit) {
    val verdictName = when (item.verdict) {
        GameReadinessVerdict.READY -> tr("PRONTO PARA RANKED")
        GameReadinessVerdict.CAUTION -> tr("CONDIÇÕES INSTÁVEIS")
        GameReadinessVerdict.NOT_READY -> tr("EU EVITARIA RANKED AGORA")
        GameReadinessVerdict.INCONCLUSIVE -> tr("INCONCLUSIVO")
    }
    val locale = java.util.Locale.forLanguageTag(
        when (com.lagcheck.android.ui.AppLocale.language) {
            com.lagcheck.domain.presentation.ReadinessLanguage.EN -> "en"
            com.lagcheck.domain.presentation.ReadinessLanguage.ES -> "es"
            else -> "pt-BR"
        }
    )
    val relative = android.icu.text.RelativeDateTimeFormatter.getInstance(locale).let { formatter ->
        val minutes = ((System.currentTimeMillis() - item.timestamp) / 60_000L).coerceAtLeast(0L)
        val (amount, unit) = when {
            minutes < 60 -> minutes to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.MINUTES
            minutes < 1_440 -> minutes / 60 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.HOURS
            else -> minutes / 1_440 to android.icu.text.RelativeDateTimeFormatter.RelativeUnit.DAYS
        }
        formatter.format(amount.toDouble(), android.icu.text.RelativeDateTimeFormatter.Direction.LAST, unit)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(LagCheckRadius.md))
            .background(LagCheckColors.Surface)
            .clickable { onClick() }
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(LagCheckSpacing.space1)
        ) {
            Text(text = tr("Último teste"), style = LagCheckTypography.Subtext, color = LagCheckColors.TextSecondary)
            Text(
                text = "${item.gameName} · $verdictName",
                style = LagCheckTypography.BodySemibold,
                color = LagCheckColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(text = relative, style = LagCheckTypography.Subtext, color = LagCheckColors.TextSecondary)
        }
        Spacer(modifier = Modifier.width(LagCheckSpacing.space3))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = LagCheckColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}
