package com.lagcheck.android

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagcheck.android.data.toAppLanguage
import com.lagcheck.android.ui.AppLocale
import com.lagcheck.android.ui.MainViewModel
import com.lagcheck.android.ui.Screen
import com.lagcheck.android.ui.tr
import com.lagcheck.android.ui.check.CheckCockpitScreen
import com.lagcheck.android.ui.details.TechnicalDetailsScreen
import com.lagcheck.android.ui.diagnostics.DiagnosticsScreen
import com.lagcheck.android.ui.diagnostics.hasCompletedReading
import com.lagcheck.android.ui.games.GameSelectionScreen
import com.lagcheck.android.ui.history.HistoryScreen
import com.lagcheck.android.ui.home.HomeScreen
import com.lagcheck.android.ui.onboarding.GamingOnboardingScreen
import com.lagcheck.android.ui.settings.SettingsScreen
import com.lagcheck.android.ui.verdict.QuickResultScreen
import com.lagcheck.android.ui.verdict.VerdictScreen
import com.lagcheck.core.designsystem.theme.LagCheckColors
import com.lagcheck.core.designsystem.theme.LagCheckSpacing
import com.lagcheck.core.designsystem.theme.LagCheckTypography

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_REMINDER_GAME_ID = "pre_match_reminder_game_id"
        const val EXTRA_WIDGET_GAME_ID = "widget_game_id"
        const val EXTRA_WIDGET_PLATFORM = "widget_platform"
        const val EXTRA_WIDGET_EXTERNAL_LINK = "widget_external_link"
    }
    private var artworkForeground by mutableStateOf(false)

    override fun onStart() {
        super.onStart()
        artworkForeground = true
    }

    override fun onResume() {
        super.onResume()
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            viewModel.refreshReminderPermission(ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        }
        viewModel.resyncCatalogIfNeeded()
    }

    private val viewModel: MainViewModel by viewModels()
    private val ads by lazy { com.lagcheck.android.ads.AdsController(this) }
    private var enableReminderAfterPermission = false
    private var deferredLaunchIntent: android.content.Intent? = null
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && enableReminderAfterPermission) viewModel.enableReminder()
        else if (enableReminderAfterPermission) viewModel.reminderPermissionDenied()
        enableReminderAfterPermission = false
    }

    override fun onStop() {
        artworkForeground = false
        com.lagcheck.android.data.RemoteArtworkRepository.setDownloadsEnabled(false)
        super.onStop()
        // Ir para segundo plano no meio da medição descarta o resultado parcial (ciclo de vida da sessão).
        viewModel.onAppBackgrounded()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null || !viewModel.onboardingCompleted.value) {
            deferredLaunchIntent = intent
            if (viewModel.onboardingCompleted.value) consumeDeferredLaunchIntent()
        }

        // Idioma inicial já na primeira composição (sem piscar em PT-BR antes de trocar).
        AppLocale.language = viewModel.language.value.toAppLanguage()

        setContent {
            val onboardingCompleted by viewModel.onboardingCompleted.collectAsState()
            val language by viewModel.language.collectAsState()
            if (!onboardingCompleted) {
                GamingOnboardingScreen(
                    language = language.toAppLanguage(),
                    onDismiss = {
                        viewModel.completeGamingOnboarding()
                        consumeDeferredLaunchIntent()
                    }
                )
                return@setContent
            }
            var gamesOpenedFromHome by rememberSaveable { mutableStateOf(false) }
            // Histórico deixou de ser aba (Decisão 179): o voltar retorna a quem abriu.
            var historyFromGames by rememberSaveable { mutableStateOf(false) }
            val currentScreen by viewModel.currentScreen.collectAsState()
            val selectedGame by viewModel.selectedGame.collectAsState()
            val catalogGames by viewModel.games.collectAsState()
            val selectedPlatform by viewModel.selectedPlatform.collectAsState()
            val selectedConnectionType by viewModel.selectedConnectionType.collectAsState()
            val historyItems by viewModel.historyItems.collectAsState()
            val latestCheck by viewModel.latestCheck.collectAsState()
            val defaultCheckMode by viewModel.defaultCheckMode.collectAsState()
            SideEffect { AppLocale.language = language.toAppLanguage() }
            val radioSnapshot by viewModel.liveRadioTelemetry.collectAsState()
            val platformHealth by viewModel.platformHealth.collectAsState()
            val favorites by viewModel.favorites.collectAsState()
            val reminderEnabled by viewModel.reminderEnabledState.collectAsState()
            val reminderPermissionDenied by viewModel.reminderPermissionDenied.collectAsState()
            val analyticsCollectionEnabled by viewModel.analyticsCollectionEnabled.collectAsState()
            val pendingDuel by viewModel.pendingDuelInvitation.collectAsState()
            val lastDuelResolution by viewModel.lastDuelResolution.collectAsState()
            val updateState by viewModel.updateUiState.collectAsState()
            val diagnosticsState by viewModel.diagnosticsState.collectAsState()
            val diagnosticsSavedTargets by viewModel.diagnosticsSavedTargets.collectAsState()
            val diagnosticsHistory by viewModel.diagnosticsHistory.collectAsState()

            // Firebase não enxerga transições internas de uma Activity única em Compose.
            androidx.compose.runtime.LaunchedEffect(currentScreen::class) {
                viewModel.onScreenViewed(currentScreen)
            }

            // Decisão 77: Sistema Unificado de Avaliação In-App (Google Play In-App Review)
            androidx.compose.runtime.LaunchedEffect(Unit) {
                viewModel.reviewPromptTrigger.collect {
                    // Proteção de contexto: só dispara se a tela atual ainda for o resultado (Screen.Verdict)
                    if (viewModel.currentScreen.value is Screen.Verdict) {
                        viewModel.onReviewPromptRequested()
                        launchPlayReviewFlow()
                    }
                }
            }

            // Back button handling nativo conforme a tela
            BackHandler(enabled = currentScreen !is Screen.Home) {
                when (val screen = currentScreen) {
                    is Screen.GameSelection, is Screen.Settings, is Screen.Diagnostics -> {
                        if (screen is Screen.Diagnostics) viewModel.closeDiagnostics()
                        else viewModel.navigateTo(Screen.Home)
                    }
                    is Screen.History -> {
                        viewModel.navigateTo(if (historyFromGames) Screen.GameSelection else Screen.Home)
                    }
                    is Screen.Measurement, is Screen.RegionalSelection, is Screen.ConnectionRequired -> {
                        viewModel.cancelCheck()
                    }
                    is Screen.Verdict, is Screen.QuickResult, is Screen.HostDuelVersus -> {
                        viewModel.navigateTo(Screen.Home)
                    }
                    is Screen.TechnicalDetails -> {
                        if (screen.fromHistory) {
                            viewModel.navigateTo(Screen.History)
                        } else {
                            viewModel.navigateTo(
                                Screen.Verdict(
                                    screen.game,
                                    screen.evaluation,
                                    routeRegionId = screen.routeRegionId,
                                    wifiReading = screen.wifiReading,
                                    isWiFiConnection = screen.evaluation.connectionType.contains("Wi-Fi", ignoreCase = true)
                                )
                            )
                        }
                    }
                    is Screen.HistoryDetails -> {
                        viewModel.navigateTo(if (screen.fromHome) Screen.Home else Screen.History)
                    }
                    is Screen.Home -> {
                        // Comportamento padrão de saída do app
                    }
                }
            }

            // Decisão 96: Native Advanced no fluxo das quatro telas, somente após UMP.
            val canRequestAds by ads.canRequestAds.collectAsState()
            val privacyOptionsRequired by ads.privacyOptionsRequired.collectAsState()
            androidx.compose.runtime.LaunchedEffect(currentScreen is Screen.Home) {
                if (currentScreen is Screen.Home) ads.start()
            }
            val adPlacement = when (val screen = currentScreen) {
                is Screen.Home -> com.lagcheck.session.ads.AdPlacement.HOME
                is Screen.History -> com.lagcheck.session.ads.AdPlacement.HISTORY
                is Screen.GameSelection -> com.lagcheck.session.ads.AdPlacement.GAMES
                is Screen.Diagnostics -> if (diagnosticsState.hasCompletedReading) com.lagcheck.session.ads.AdPlacement.XRAY else null
                is Screen.Verdict -> if (screen.evaluation.verdict != com.lagcheck.domain.model.GameReadinessVerdict.INCONCLUSIVE) {
                    com.lagcheck.session.ads.AdPlacement.RESULT
                } else {
                    null
                }
                else -> null
            }
            val showNativeAd = com.lagcheck.session.ads.AdPolicy.shouldShowNative(
                com.lagcheck.session.ads.AdContext(
                    enabled = ads.enabled,
                    placement = adPlacement,
                    canRequestAds = canRequestAds,
                    measuring = currentScreen is Screen.Measurement || currentScreen is Screen.RegionalSelection ||
                        currentScreen is Screen.ConnectionRequired ||
                        (currentScreen is Screen.Diagnostics && diagnosticsState.isRunning)
                )
            )

            val isHomeOrGames = currentScreen is Screen.Home || currentScreen is Screen.GameSelection ||
                currentScreen is Screen.Diagnostics || currentScreen is Screen.Settings
            val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            val showBottomBar = isHomeOrGames && !imeVisible

            val artworkAllowed = artworkForeground && (currentScreen is Screen.Home || currentScreen is Screen.GameSelection ||
                currentScreen is Screen.History || (currentScreen as? Screen.Verdict)?.evaluation?.let {
                    it.verdict != com.lagcheck.domain.model.GameReadinessVerdict.INCONCLUSIVE
                } == true)
            androidx.compose.runtime.SideEffect {
                com.lagcheck.android.data.RemoteArtworkRepository.setDownloadsEnabled(artworkAllowed)
            }
            androidx.compose.material3.MaterialTheme(
                typography = com.lagcheck.core.designsystem.theme.LagCheckTypography.MaterialTypography
            ) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.lagcheck.android.ui.components.LocalArtworkDownloadsAllowed provides artworkAllowed
            ) {
            val duelInvite = pendingDuel
            if (duelInvite != null) {
                val duelGameName = androidx.compose.runtime.remember(duelInvite) {
                    catalogGames.firstOrNull { it.id.equals(duelInvite.gameId, ignoreCase = true) }?.name
                        ?: duelInvite.gameId.replaceFirstChar { it.uppercase() }
                }
                com.lagcheck.android.ui.duel.HostDuelInvitationSheet(
                    duel = duelInvite,
                    gameName = duelGameName,
                    onAccept = { viewModel.acceptDuelInvitation(duelInvite) },
                    onDecline = { viewModel.declineDuelInvitation() }
                )
            }
            val isMeasuring = currentScreen is Screen.Measurement ||
                currentScreen is Screen.RegionalSelection ||
                (currentScreen is Screen.Diagnostics && diagnosticsState.isRunning)

            // Tela acesa só enquanto mede: apagar leva o app a segundo plano e descarta o teste.
            val hostView = androidx.compose.ui.platform.LocalView.current
            // Esperando a pessoa (seletor, cancelado, falha, dados móveis): a tela pode apagar.
            val waitingUser = (currentScreen as? Screen.RegionalSelection)?.isConfirming == false ||
                (currentScreen as? Screen.Measurement)?.let { it.isCancelled || it.showMobileDataConsent } == true
            val keepAwake = isMeasuring && !waitingUser
            androidx.compose.runtime.DisposableEffect(hostView, keepAwake) {
                hostView.keepScreenOn = keepAwake
                onDispose { hostView.keepScreenOn = false }
            }
            val isNeedsInstallPerm = updateState is com.lagcheck.android.update.AppUpdateUiState.NeedsInstallPermission
            androidx.compose.runtime.DisposableEffect(isNeedsInstallPerm, updateState) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        val pending = updateState as? com.lagcheck.android.update.AppUpdateUiState.NeedsInstallPermission
                        if (pending != null && com.lagcheck.android.update.ApkInstaller.canInstallPackages(this@MainActivity)) {
                            viewModel.proceedWithApkInstall(pending.apkFile)
                        }
                    }
                }
                this@MainActivity.lifecycle.addObserver(observer)
                onDispose { this@MainActivity.lifecycle.removeObserver(observer) }
            }
            if (!isMeasuring) {
                com.lagcheck.android.ui.components.UpdateDialog(
                    state = updateState,
                    onStartUpdate = { viewModel.startUpdate(this@MainActivity) },
                    onInstallApk = { apkFile -> viewModel.proceedWithApkInstall(apkFile) },
                    onDismiss = { viewModel.dismissUpdatePrompt() },
                    onCancelDownload = { viewModel.cancelUpdateDownload() },
                    onOpenInBrowser = { viewModel.openUpdateInBrowser() },
                    onOpenInStore = { viewModel.openUpdateInStore() }
                )
            }
            Scaffold(
                containerColor = LagCheckColors.Background,
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    if (showBottomBar) {
                        FloatingBottomNavBar(
                            currentScreen = currentScreen,
                            onSelectHome = {
                                gamesOpenedFromHome = false
                                viewModel.selectNavigationTab("home", Screen.Home)
                            },
                            onSelectGames = {
                                gamesOpenedFromHome = false
                                viewModel.selectNavigationTab("games", Screen.GameSelection)
                            },
                            onSelectDiagnostics = {
                                gamesOpenedFromHome = false
                                viewModel.openDiagnosticsTab()
                            },
                            onSelectSettings = {
                                viewModel.selectNavigationTab("settings", Screen.Settings)
                            }
                        )
                    }
                }
            ) { innerPadding ->
                val contentInsetsModifier = when {
                    currentScreen is Screen.Home && showBottomBar -> {
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    }
                    currentScreen is Screen.Home -> {
                        Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                        )
                    }
                    showBottomBar -> {
                        Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        )
                    }
                    else -> {
                        Modifier.safeDrawingPadding()
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LagCheckColors.Background)
                        .padding(innerPadding)
                        .then(contentInsetsModifier)
                ) {
                AnimatedContent(
                    targetState = currentScreen,
                    // Mesma classe de tela = mesmo conteúdo: o progresso da medição atualiza sem transição.
                    contentKey = { it::class },
                    transitionSpec = { oneUiScreenTransition(initialState, targetState) }
                ) { screen ->
                when (screen) {
                    is Screen.Home -> {
                        val favGames = favorites.resolve(catalogGames)
                        val favoriteIds = favGames.map { it.id }.toSet()
                        val catalogById = catalogGames.associateBy { it.id }
                        val recentGameChecks = kotlin.run {
                            val seen = mutableSetOf<String>()
                            historyItems
                                .sortedByDescending { it.timestamp }
                                .mapNotNull { item ->
                                    if (com.lagcheck.session.PlatformLabels.isGenericGameId(item.gameId) || !seen.add(item.gameId)) {
                                        null
                                    } else {
                                        catalogById[item.gameId]?.let { game -> game to item }
                                    }
                                }
                                .take(3)
                        }
                        val heroGameIds = recentGameChecks.map { it.first.id }.toSet()
                        // A ordem dos populares vem do catálogo remoto.
                        val popularGames = catalogGames
                            .filter {
                                !com.lagcheck.session.PlatformLabels.isGenericGameId(it.id) &&
                                    it.id !in favoriteIds &&
                                    it.id !in heroGameIds
                            }
                            .take(6)

                        HomeScreen(
                            selectedGame = selectedGame,
                            platform = selectedPlatform,
                            connectionType = selectedConnectionType,
                            latestCheck = latestCheck,
                            recentGameChecks = recentGameChecks,
                            platformHealth = platformHealth,
                            favoriteGames = favGames,
                            favorites = favorites,
                            onToggleFavorite = { viewModel.toggleFavorite(it.id) },
                            popularGames = popularGames,
                            onStartGeneralWithMode = { viewModel.startGeneralCheck(it) },
                            onStartCheck = {
                                viewModel.startGeneralCheck()
                            },
                            onStartGameCheck = { game ->
                                viewModel.onGameStartedFromHome(game)
                                viewModel.startCheck(targetGame = game)
                            },
                            onStartGameCheckWithMode = { game, mode ->
                                viewModel.onGameStartedFromHome(game)
                                viewModel.startCheck(targetGame = game, mode = mode)
                            },
                            defaultCheckMode = defaultCheckMode,
                            onOpenGames = {
                                gamesOpenedFromHome = true
                                viewModel.navigateTo(Screen.GameSelection)
                            },
                            onOpenHistory = {
                                historyFromGames = false
                                viewModel.navigateTo(Screen.History)
                            },
                            onOpenLatestResult = {
                                viewModel.openLatestResult()
                            },
                            onOpenHistoryItem = { item ->
                                viewModel.navigateTo(Screen.HistoryDetails(item = item, fromHome = true))
                            },
                            showNativeAd = showNativeAd
                        )
                    }

                    is Screen.GameSelection -> {
                        val catalogFailed by viewModel.catalogFailed.collectAsState()
                        GameSelectionScreen(
                            allGames = catalogGames,
                            catalogFailed = catalogFailed,
                            onRetryCatalog = viewModel::retryCatalog,
                            onSearchQuery = viewModel::searchCatalog,
                            onReachEnd = viewModel::loadMoreGames,
                            showBackButton = gamesOpenedFromHome,
                            onOpenHistory = {
                                historyFromGames = true
                                viewModel.navigateTo(Screen.History)
                            },
                            recentChecks = historyItems,
                            favorites = favorites,
                            onToggleFavorite = { viewModel.toggleFavorite(it.id) },
                            onBack = {
                                viewModel.navigateTo(Screen.Home)
                            },
                            onGameSelected = { game, mode ->
                                viewModel.chooseGame(game)
                                gamesOpenedFromHome = false
                                viewModel.startCheck(targetGame = game, mode = mode, origin = com.lagcheck.android.analytics.EntryOrigin.GAME)
                            },
                            onStartGeneralCheck = {
                                gamesOpenedFromHome = false
                                viewModel.startGeneralCheck(origin = com.lagcheck.android.analytics.EntryOrigin.GAME)
                            },
                            defaultCheckMode = defaultCheckMode,
                            showNativeAd = showNativeAd,
                            onGameSearchStarted = viewModel::onGameSearchStarted
                        )
                    }

                    is Screen.RegionalSelection -> {
                        com.lagcheck.android.ui.check.RegionalSelectionScreen(
                            isConfirming = screen.isConfirming,
                            viewModel = viewModel,
                            onBack = { viewModel.cancelCheck() }
                        )
                    }

                    is Screen.ConnectionRequired -> {
                        com.lagcheck.android.ui.check.ConnectionRequiredScreen(
                            gameName = screen.game.name,
                            onBack = { viewModel.cancelCheck() }
                        )
                    }

                    is Screen.Measurement -> {
                        CheckCockpitScreen(
                            game = screen.game,
                            platform = screen.platform,
                            connectionType = screen.connectionType,
                            progressRatio = screen.progressRatio,
                            currentPingMs = screen.currentPingMs,
                            isPhaseRest = screen.isPhaseRest,
                            isWiFi = screen.connectionType.contains("Wi-Fi", ignoreCase = true),
                            isCancelled = screen.isCancelled,
                            cancelReason = screen.cancelReason,
                            destinationName = screen.destinationName,
                            routeRegionId = screen.routeRegionId,
                            routeMap = viewModel.routeMap,
                            routeRegionName = viewModel::routeRegionName,
                            restBaseline = screen.restBaseline,
                            mode = screen.mode,
                            wifiStageStatus = screen.wifiStageStatus,
                            wifiReading = screen.wifiReading,
                            showMobileDataConsent = screen.showMobileDataConsent,
                            limitedWiFi = screen.limitedWiFi,
                            onCancel = {
                                viewModel.cancelCheck()
                            },
                            onRetry = {
                                viewModel.retryCheck()
                            },
                            onConfirmMobileData = {
                                viewModel.confirmMobileDataAndStart()
                            },
                            regionOptions = viewModel.currentRegionChoices(screen.game.id),
                            onChangeRegion = viewModel::changeRegionDuringTest
                        )
                    }

                    is Screen.Verdict -> {
                        androidx.compose.runtime.LaunchedEffect(screen) {
                            viewModel.onResultViewed(screen.game, screen.evaluation)
                        }
                        VerdictScreen(
                            game = screen.game,
                            evaluation = screen.evaluation,
                            platform = screen.platform,
                            routeRegionId = screen.routeRegionId,
                            validResponseCount = screen.validResponseCount,
                            totalResponseCount = screen.totalResponseCount,
                            onRetry = {
                                viewModel.retryCheck()
                            },
                            onDetails = {
                                viewModel.onDetailsViewed(screen.game, screen.evaluation)
                                viewModel.navigateTo(
                                    Screen.TechnicalDetails(
                                        screen.game,
                                        screen.evaluation,
                                        platform = screen.platform,
                                        fromHistory = false,
                                        routeRegionId = screen.routeRegionId,
                                        wifiReading = screen.wifiReading
                                    )
                                )
                            },
                            onClose = {
                                viewModel.navigateTo(Screen.Home)
                            },
                            showNativeAd = showNativeAd,
                            savedGamerNick = viewModel.getSavedGamerNick(),
                            onSaveGamerNick = { viewModel.saveGamerNick(it) },
                            lastDuelResolution = lastDuelResolution,
                            onViewDuelVersus = lastDuelResolution?.let { res ->
                                {
                                    viewModel.navigateTo(Screen.HostDuelVersus(res.first, res.second, screen.game.name))
                                }
                            },
                            onShare = { attempt, signal ->
                                viewModel.onShare(screen.game.id, screen.evaluation.platform, attempt, signal)
                            },
                            wifiReading = screen.wifiReading,
                            isWiFiConnection = screen.isWiFiConnection
                        )
                    }

                    is Screen.QuickResult -> {
                        androidx.compose.runtime.LaunchedEffect(screen) {
                            viewModel.onQuickResultViewed(screen.game, screen.platform, screen.routeReading != null)
                        }
                        QuickResultScreen(
                            game = screen.game,
                            platform = screen.platform,
                            regionIsGameScope = screen.regionIsGameScope,
                            routeRegionId = screen.routeRegionId,
                            regionLabel = screen.regionLabel,
                            routeReading = screen.routeReading,
                            wifiReading = screen.wifiReading,
                            isWiFi = screen.isWiFi,
                            onStartCompleteCheck = {
                                viewModel.startCompleteCheck(screen.game, screen.platform)
                            },
                            onRetry = {
                                viewModel.retryCheck()
                            },
                            onClose = {
                                viewModel.navigateTo(Screen.Home)
                            }
                        )
                    }

                    is Screen.HostDuelVersus -> {
                        screen.measured?.let { (game, evaluation) ->
                            androidx.compose.runtime.LaunchedEffect(screen) {
                                viewModel.onResultViewed(game, evaluation)
                            }
                        }
                        com.lagcheck.android.ui.duel.HostDuelVersusScreen(
                            challenger = screen.challenger,
                            opponent = screen.opponent,
                            gameTitle = screen.gameTitle,
                            onShare = { attempt, signal ->
                                viewModel.onShare(screen.opponent.gameId, selectedPlatform, attempt, signal)
                            },
                            onDismiss = {
                                viewModel.navigateTo(Screen.Home)
                            }
                        )
                    }

                    is Screen.TechnicalDetails -> {
                        TechnicalDetailsScreen(
                            game = screen.game,
                            evaluation = screen.evaluation,
                            platform = screen.platform,
                            wifiReading = screen.wifiReading,
                            onClose = {
                                if (screen.fromHistory) {
                                    viewModel.navigateTo(Screen.History)
                                } else {
                                    viewModel.navigateTo(
                                        Screen.Verdict(
                                            screen.game,
                                            screen.evaluation,
                                            platform = screen.platform,
                                            routeRegionId = screen.routeRegionId,
                                            wifiReading = screen.wifiReading,
                                            isWiFiConnection = screen.evaluation.connectionType.contains("Wi-Fi", ignoreCase = true)
                                        )
                                    )
                                }
                            }
                        )
                    }

                    is Screen.HistoryDetails -> {
                        val itemRegion = screen.item.regionId?.let(viewModel::routeRegionName).orEmpty()
                        val itemGame = catalogGames.firstOrNull { it.id == screen.item.gameId }
                            ?: com.lagcheck.domain.model.CatalogGame(
                                screen.item.gameId, screen.item.gameName, "Online",
                                drawableResName = com.lagcheck.android.data.GameCover.localArtName(screen.item.gameId)
                            )
                        com.lagcheck.android.ui.details.CheckHistoryItemDetailsScreen(
                            item = screen.item,
                            regionName = itemRegion,
                            onRetry = {
                                if (com.lagcheck.session.PlatformLabels.isGenericGameId(screen.item.gameId)) {
                                    viewModel.startGeneralCheck(origin = com.lagcheck.android.analytics.EntryOrigin.HISTORY)
                                } else {
                                    viewModel.onGameStartedFromHome(itemGame)
                                    viewModel.startCheck(targetGame = itemGame, origin = com.lagcheck.android.analytics.EntryOrigin.HISTORY)
                                }
                            },
                            onClose = {
                                viewModel.navigateTo(if (screen.fromHome) Screen.Home else Screen.History)
                            }
                        )
                    }

                    is Screen.History -> {
                        HistoryScreen(
                            catalogGames = catalogGames,
                            historyItems = historyItems,
                            onBack = {
                                viewModel.navigateTo(if (historyFromGames) Screen.GameSelection else Screen.Home)
                            },
                            onSelectCheck = { item ->
                                viewModel.openCheckDetails(item)
                            },
                            onClearHistory = {
                                viewModel.clearHistory()
                            },
                            onHistoryFilterChanged = viewModel::onHistoryFilterChanged,
                            onHistoryGroupToggled = viewModel::onHistoryGroupToggled,
                            routeRegionName = viewModel::routeRegionName,
                            onChooseGame = {
                                gamesOpenedFromHome = false
                                viewModel.navigateTo(Screen.GameSelection)
                            },
                            showNativeAd = showNativeAd
                        )
                    }

                    is Screen.Settings -> {
                        val regionCandidates by viewModel.regionCandidates.collectAsState()
                        val manualRegionId by viewModel.manualRegionId.collectAsState()
                        SettingsScreen(
                            currentLanguage = language,
                            onLanguageSelected = { viewModel.setLanguage(it) },
                            regionCandidates = regionCandidates,
                            manualRegionId = manualRegionId,
                            onRegionSelected = { viewModel.setManualRegionId(it) },
                            onOpenHistory = { historyFromGames = false; viewModel.navigateTo(Screen.History) },
                            onClearHistory = { viewModel.clearHistory() },
                            reminderEnabled = reminderEnabled,
                            reminderHour = viewModel.reminderHour(),
                            reminderMinute = viewModel.reminderMinute(),
                            reminderGameName = selectedGame.name,
                            reminderPermissionDenied = reminderPermissionDenied,
                            analyticsCollectionAvailable = viewModel.analyticsCollectionAvailable,
                            analyticsCollectionEnabled = analyticsCollectionEnabled,
                            onAnalyticsCollectionEnabledChanged = viewModel::setAnalyticsCollectionEnabled,
                            defaultCheckMode = defaultCheckMode,
                            onCheckModeSelected = viewModel::setDefaultCheckMode,
                            onReminderToggle = { enabled ->
                                if (!enabled) viewModel.disableReminder()
                                else if (android.os.Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) viewModel.enableReminder()
                                else { enableReminderAfterPermission = true; notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            },
                            onReminderTimeChanged = viewModel::changeReminderTime,
                            onOpenNotificationSettings = {
                                startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
                            },
                            privacyOptionsRequired = privacyOptionsRequired,
                            onOpenPrivacyOptions = { ads.showPrivacyOptions() },
                            onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
                            onBack = { viewModel.navigateTo(Screen.Home) }
                        )
                    }

                    is Screen.Diagnostics -> {
                        DiagnosticsScreen(
                            state = diagnosticsState,
                            savedTargets = diagnosticsSavedTargets,
                            history = diagnosticsHistory,
                            onBack = null,
                            showNativeAd = showNativeAd,
                            onSelectTab = viewModel::selectDiagnosticsTab,
                            onRefreshNetwork = viewModel::refreshDiagnosticsNetwork,
                            onStartMyNetwork = viewModel::startMyNetworkDiagnostics,
                            onSelectInternetRegion = viewModel::selectInternetDiagnosticsRegion,
                            onStartInternet = viewModel::startInternetDiagnostics,
                            onServerHostChange = viewModel::updateDiagnosticsServerHost,
                            onServerPortChange = viewModel::updateDiagnosticsServerPort,
                            onStartServer = viewModel::startServerDiagnostics,
                            onSaveServerTarget = viewModel::saveDiagnosticsServerTarget,
                            onRemoveSavedTarget = viewModel::removeDiagnosticsSavedTarget,
                            onSelectTarget = viewModel::selectDiagnosticsServerTarget,
                            onClearHistory = viewModel::clearDiagnosticsHistory,
                            onCancelActive = viewModel::cancelActiveDiagnostics,
                            regionLabel = viewModel::diagnosticsRegionName
                        )
                    }
                }
                }
            }
            }
            }
        }
    }

    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deferredLaunchIntent = intent
        if (viewModel.onboardingCompleted.value) consumeDeferredLaunchIntent()
    }

    private fun consumeDeferredLaunchIntent() {
        val launchIntent = deferredLaunchIntent ?: return
        deferredLaunchIntent = null
        launchIntent.getStringExtra(EXTRA_REMINDER_GAME_ID)?.let(viewModel::openReminderGame)
        consumeWidgetCheck(launchIntent)
        consumeDeepLink(launchIntent)
    }

    private fun consumeWidgetCheck(intent: android.content.Intent) {
        if (intent.action != "com.lagcheck.app.WIDGET_CHECK") return
        viewModel.onWidgetOpened()
        val gameId = intent.getStringExtra(EXTRA_WIDGET_GAME_ID)
        val platform = intent.getStringExtra(EXTRA_WIDGET_PLATFORM)
        if (gameId != null && platform != null) {
            viewModel.startCheckFromWidget(gameId, platform, intent.getStringExtra(EXTRA_WIDGET_EXTERNAL_LINK))
        } else {
            viewModel.startDefaultCheckFromWidget()
        }
    }

    private fun consumeDeepLink(intent: android.content.Intent) {
        val uri = intent.data?.toString() ?: return
        when (val deepLink = com.lagcheck.domain.model.DeepLinkParser.parse(uri)) {
            is com.lagcheck.domain.model.AppDeepLink.HostDuel -> {
                viewModel.handleIncomingDuel(deepLink.payload)
            }
            else -> Unit
        }
    }
    private fun launchPlayReviewFlow() {
        try {
            val manager = com.google.android.play.core.review.ReviewManagerFactory.create(this)
            val request = manager.requestReviewFlow()
            request.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val reviewInfo = task.result
                    manager.launchReviewFlow(this, reviewInfo)
                    viewModel.onReviewPromptLaunched()
                }
            }
        } catch (_: Exception) {
            // Degradação silenciosa em emulador ou sem Play Services
        }
    }
}
@Composable
private fun FloatingBottomNavBar(
    currentScreen: Screen,
    onSelectHome: () -> Unit,
    onSelectGames: () -> Unit,
    onSelectDiagnostics: () -> Unit,
    onSelectSettings: () -> Unit
) {
    val pillShape = RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = LagCheckSpacing.space4, vertical = LagCheckSpacing.space2_5)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(elevation = 14.dp, shape = pillShape)
                .clip(pillShape)
                .background(LagCheckColors.Surface.copy(alpha = 0.96f))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FloatingNavItem(
                label = tr("Início"),
                selected = currentScreen is Screen.Home,
                onClick = onSelectHome,
                modifier = Modifier.weight(1f)
            ) { tint ->
                Icon(
                    imageVector = Icons.Filled.Home,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            FloatingNavItem(
                label = tr("Jogos"),
                selected = currentScreen is Screen.GameSelection,
                onClick = onSelectGames,
                modifier = Modifier.weight(1f)
            ) { tint ->
                GamepadTabIcon(tint = tint)
            }
            FloatingNavItem(
                label = tr("Raio-X"),
                selected = currentScreen is Screen.Diagnostics,
                onClick = onSelectDiagnostics,
                modifier = Modifier.weight(1f)
            ) { tint ->
                XRayTabIcon(tint = tint)
            }
            FloatingNavItem(
                label = tr("Ajustes"),
                selected = currentScreen is Screen.Settings,
                onClick = onSelectSettings,
                modifier = Modifier.weight(1f)
            ) { tint ->
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit
) {
    val itemShape = RoundedCornerShape(percent = 50)
    val contentColor = if (selected) LagCheckColors.AccentPrimaryLight else LagCheckColors.TextMuted
    Column(
        modifier = modifier
            .clip(itemShape)
            .then(
                if (selected) Modifier.background(LagCheckColors.Panel) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon(contentColor)
        Spacer(modifier = Modifier.height(2.dp))
        val density = androidx.compose.ui.platform.LocalDensity.current
        val labelDensity = androidx.compose.ui.unit.Density(
            density = density.density,
            fontScale = density.fontScale.coerceAtMost(1.0f)
        )
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides labelDensity
        ) {
            Text(
                text = label,
                style = LagCheckTypography.BodyMedium.copy(
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GamepadTabIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.8.dp.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.08f, size.height * 0.25f),
            size = Size(size.width * 0.84f, size.height * 0.55f),
            cornerRadius = CornerRadius(size.height * 0.22f),
            style = Stroke(width = stroke)
        )
        drawLine(tint, Offset(size.width * 0.28f, size.height * 0.44f), Offset(size.width * 0.28f, size.height * 0.65f), stroke)
        drawLine(tint, Offset(size.width * 0.18f, size.height * 0.55f), Offset(size.width * 0.38f, size.height * 0.55f), stroke)
        drawCircle(tint, radius = stroke * 0.75f, center = Offset(size.width * 0.68f, size.height * 0.47f))
        drawCircle(tint, radius = stroke * 0.75f, center = Offset(size.width * 0.78f, size.height * 0.60f))
    }
}

@Composable
private fun XRayTabIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = 1.8.dp.toPx()
        val points = listOf(0.05f to 0.55f, 0.28f to 0.55f, 0.42f to 0.18f, 0.6f to 0.85f, 0.73f to 0.55f, 0.95f to 0.55f)
        points.zipWithNext().forEach { (from, to) ->
            drawLine(
                tint,
                Offset(size.width * from.first, size.height * from.second),
                Offset(size.width * to.first, size.height * to.second),
                stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}

// Movimento no estilo One UI: curva "sine" suave, deslocamento curto e fade; abas usam fade-through.
private val OneUiEasing = androidx.compose.animation.core.CubicBezierEasing(0.33f, 0f, 0.67f, 1f)
private const val OneUiSlideMillis = 400
private const val OneUiFadeMillis = 200

private fun screenDepth(screen: Screen): Int = when (screen) {
    is Screen.Home, is Screen.GameSelection, is Screen.Diagnostics, is Screen.Settings -> 0
    is Screen.History, is Screen.HistoryDetails, is Screen.RegionalSelection, is Screen.ConnectionRequired -> 1
    is Screen.Measurement -> 2
    is Screen.Verdict, is Screen.QuickResult, is Screen.HostDuelVersus -> 3
    is Screen.TechnicalDetails -> 4
}

private fun oneUiScreenTransition(
    from: Screen,
    to: Screen
): androidx.compose.animation.ContentTransform {
    val fromDepth = screenDepth(from)
    val toDepth = screenDepth(to)
    val slide = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(OneUiSlideMillis, easing = OneUiEasing)
    val fadeIn = androidx.compose.animation.core.tween<Float>(OneUiFadeMillis, delayMillis = 90, easing = OneUiEasing)
    val fadeOut = androidx.compose.animation.core.tween<Float>(90, easing = OneUiEasing)
    return when {
        toDepth > fromDepth ->
            (androidx.compose.animation.slideInHorizontally(slide) { it / 3 } + androidx.compose.animation.fadeIn(fadeIn))
                .togetherWith(androidx.compose.animation.slideOutHorizontally(slide) { -it / 4 } + androidx.compose.animation.fadeOut(fadeOut))
                .apply { targetContentZIndex = 1f }
        toDepth < fromDepth ->
            (androidx.compose.animation.slideInHorizontally(slide) { -it / 4 } + androidx.compose.animation.fadeIn(fadeIn))
                .togetherWith(androidx.compose.animation.slideOutHorizontally(slide) { it / 3 } + androidx.compose.animation.fadeOut(fadeOut))
                .apply { targetContentZIndex = 0f }
        else ->
            (androidx.compose.animation.fadeIn(fadeIn) + androidx.compose.animation.scaleIn(
                androidx.compose.animation.core.tween(OneUiSlideMillis, easing = OneUiEasing), initialScale = 0.94f
            )).togetherWith(androidx.compose.animation.fadeOut(fadeOut))
    }
}
