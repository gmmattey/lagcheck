package com.lagcheck.android.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lagcheck.android.BuildConfig
import com.lagcheck.android.analytics.AnalyticsCollectionPreference
import com.lagcheck.android.analytics.AnalyticsJourney
import com.lagcheck.android.analytics.EntryOrigin
import com.lagcheck.android.analytics.ShareAttempt
import com.lagcheck.android.analytics.ShareSignal
import com.lagcheck.android.analytics.events
import com.lagcheck.android.analytics.regionSelectionOf
import com.lagcheck.android.analytics.CollectionGatedProductAnalyticsTracker
import com.lagcheck.android.analytics.FirebaseAnalyticsRuntime
import com.lagcheck.android.analytics.FirebaseProductAnalyticsTracker
import com.lagcheck.android.analytics.NoopProductAnalyticsTracker
import com.lagcheck.android.analytics.ProductAnalyticsEvent
import com.lagcheck.android.analytics.ProductAnalyticsTracker
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.data.DiagnosticsHistoryEntry
import com.lagcheck.android.data.DiagnosticsRepository
import com.lagcheck.android.data.HistoryRepository
import com.lagcheck.android.data.NetworkPathWatcher
import com.lagcheck.android.data.PreferencesRepository
import com.lagcheck.android.data.PrefsInstallationIdStore
import com.lagcheck.android.data.SavedDiagnosticsTarget
import com.lagcheck.android.data.toTargetKey
import com.lagcheck.android.ui.diagnostics.DiagnosticsStageLabel
import com.lagcheck.android.ui.diagnostics.DiagnosticsTab
import com.lagcheck.android.ui.diagnostics.DiagnosticsUiState
import com.lagcheck.android.widget.WidgetCompletionPolicy
import com.lagcheck.android.widget.WidgetLaunchResolution
import com.lagcheck.android.widget.WidgetLaunchResolver
import com.lagcheck.android.widget.WidgetSnapshotStore
import com.lagcheck.android.widget.WidgetTerminalAction
import com.lagcheck.android.data.toAppLanguage
import com.lagcheck.catalog.CatalogPayload
import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.core.telemetry.radio.AndroidRadioTelemetryProvider
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.FavoriteGames
import com.lagcheck.domain.model.GameReadinessEvaluation
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.HostDuelPayload
import com.lagcheck.domain.model.OfficialGameCatalog
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.domain.presentation.ReadinessPresenter
import com.lagcheck.domain.rules.CheckReadingResult
import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReadingStatus
import com.lagcheck.domain.rules.DiagnosticsTargetError
import com.lagcheck.domain.rules.DiagnosticsTargetValidator
import com.lagcheck.network.diagnostics.DiagnosticsInternetPresets
import com.lagcheck.network.diagnostics.DiagnosticsProber
import com.lagcheck.network.diagnostics.LocalNetworkProbeResult
import com.lagcheck.network.diagnostics.Stage
import com.lagcheck.network.health.PlatformHealth
import com.lagcheck.network.health.PlatformHealthClient
import com.lagcheck.network.transport.UdpProbeTransport
import com.lagcheck.network.worker.HttpLoadTransport
import com.lagcheck.session.CheckEnvironment
import com.lagcheck.session.CheckMode
import com.lagcheck.session.CheckOrchestrator
import com.lagcheck.session.DiagnosticsInternetCoordinator
import com.lagcheck.session.LocalDiagnostics
import com.lagcheck.session.LocalNetworkReport
import com.lagcheck.session.LocalNetworkReporter
import com.lagcheck.session.CheckPhase
import com.lagcheck.session.MeasurementPlanner
import com.lagcheck.session.PlanResult
import com.lagcheck.session.PlatformLabels
import com.lagcheck.session.QuickCheckOrchestrator
import com.lagcheck.session.QuickCheckStage
import com.lagcheck.session.RegionalPreReadCoordinator
import com.lagcheck.session.TelemetryReporter
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Por que um check foi cancelado. A tela diz a verdade sobre o motivo em vez de sempre dizer "a conexão mudou". */
enum class CancelReason { NETWORK_CHANGED, BACKGROUND, POOR_QUALITY, UNAVAILABLE }

enum class RegionalFailureReason { CATALOG_UNAVAILABLE, NO_CANDIDATES, NO_VIABLE_ROUTE }

enum class WifiStageStatus { NOT_WIFI, MEASURING, COMPLETED }

fun CancelReason?.headline(): String = when (this) {
    null, CancelReason.NETWORK_CHANGED -> "A conexão mudou."
    CancelReason.BACKGROUND -> "O teste foi interrompido."
    CancelReason.POOR_QUALITY -> "Sem resposta suficiente na rota."
    CancelReason.UNAVAILABLE -> "Rota indisponível agora."
}

sealed class Screen {
    data object Home : Screen()
    data object GameSelection : Screen()
    data class ConnectionRequired(val game: CatalogGame) : Screen()
    data class RegionalSelection(
        val game: CatalogGame,
        val platform: String,
        val connectionType: String,
        val isConfirming: Boolean = true,
        val failureReason: RegionalFailureReason? = null,
        val mode: CheckMode = CheckMode.COMPLETE,
        /** Não vazio = a pessoa escolhe a região antes do teste. */
        val regionChoices: List<MainViewModel.RegionCandidate> = emptyList()
    ) : Screen()
    data class RestBaselineSummary(
        val p50Ms: Double,
        val jitterMs: Double
    )

    data class Measurement(
        val game: CatalogGame,
        val platform: String,
        val connectionType: String,
        val progressRatio: Float = 0f,
        val currentPingMs: Double? = null,
        val isPhaseRest: Boolean = true,
        val isCancelled: Boolean = false,
        val showMobileDataConsent: Boolean = false,
        /** O consentimento veio de um Wi-Fi que o sistema trata como rede com franquia. */
        val limitedWiFi: Boolean = false,
        val cancelReason: CancelReason? = null,
        val destinationName: String = "",
        /** Região medida (id do catálogo); o mapa em si vive em [MainViewModel.routeMap]. */
        val routeRegionId: String? = null,
        val restBaseline: RestBaselineSummary? = null,
        val mode: CheckMode = CheckMode.COMPLETE,
        val wifiStageStatus: WifiStageStatus = WifiStageStatus.NOT_WIFI,
        val wifiReading: CheckReadingResult? = null
    ) : Screen()
    data class Verdict(
        val game: CatalogGame,
        val evaluation: GameReadinessEvaluation,
        val platform: String = "Mobile",
        /** Região medida, para o mapa estático da rota. Nulo quando não há região conhecida. */
        val routeRegionId: String? = null,
        val validResponseCount: Int? = null,
        val totalResponseCount: Int? = null,
        val wifiReading: CheckReadingResult? = null,
        val isWiFiConnection: Boolean = false
    ) : Screen()
    data class QuickResult(
        val game: CatalogGame,
        val platform: String,
        val connectionType: String,
        val routeRegionId: String? = null,
        val regionLabel: String = "",
        val routeReading: CheckReadingResult? = null,
        val wifiReading: CheckReadingResult? = null,
        val isWiFi: Boolean = false,
        val regionIsGameScope: Boolean = false,
    ) : Screen()
    data class HostDuelVersus(
        val challenger: com.lagcheck.domain.model.HostDuelPayload,
        val opponent: com.lagcheck.domain.model.HostDuelPayload,
        val gameTitle: String,
        /** Presente quando o confronto abre direto do teste: é onde o resultado é visto. */
        val measured: Pair<com.lagcheck.domain.model.CatalogGame, com.lagcheck.domain.model.GameReadinessEvaluation>? = null
    ) : Screen()
    data class TechnicalDetails(
        val game: CatalogGame,
        val evaluation: GameReadinessEvaluation,
        val platform: String = "Mobile",
        val fromHistory: Boolean = false,
        /** Preserva a região do Veredito de origem para o mapa voltar igual. */
        val routeRegionId: String? = null,
        val wifiReading: CheckReadingResult? = null
    ) : Screen()
    data class HistoryDetails(
        val item: CheckHistoryItem,
        val fromHome: Boolean = false
    ) : Screen()
    data object History : Screen()
    data object Settings : Screen()
    data object Diagnostics : Screen()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val radioTelemetryProvider = AndroidRadioTelemetryProvider(application)
    private val localDiagnostics = LocalDiagnostics()
    private val orchestrator = CheckOrchestrator(UdpProbeTransport(), HttpLoadTransport(), localDiagnostics)
    private val quickOrchestrator = QuickCheckOrchestrator(UdpProbeTransport(), localDiagnostics)
    /**
     * Mapa de medição (comportamento do site), compartilhado entre a escolha do servidor e o Check: a varredura recebe
     * cada envio e resposta reais da pré-leitura; o Check, uma sonda por resposta UDP válida. Só a thread principal mexe.
     */
    val routeMap = com.lagcheck.core.designsystem.components.map.RouteMapController()

    /**
     * "Você" no mapa: resultado em memória na hora; senão a varredura espera (como o site) enquanto o IP é consultado
     * em paralelo ao check. Se a consulta falhar, usa o país do aparelho.
     */
    private fun resolveRouteUser() {
        val cached = com.lagcheck.android.data.ApproxLocationClient.cachedLocation()
        if (cached != null) {
            routeMap.setUser(com.lagcheck.core.designsystem.components.map.MapGeoPoint(cached.lat, cached.lon), cached.city)
            return
        }
        routeMap.clearUser()
        viewModelScope.launch {
            val location = com.lagcheck.android.data.ApproxLocationClient.location()
            if (location != null) {
                routeMap.setUser(com.lagcheck.core.designsystem.components.map.MapGeoPoint(location.lat, location.lon), location.city)
            } else {
                routeMap.setUser(com.lagcheck.android.ui.components.RouteMapSupport.countryPoint())
            }
        }
    }

    private fun onRouteMapThread(block: com.lagcheck.core.designsystem.components.map.RouteMapController.() -> Unit) {
        viewModelScope.launch(Dispatchers.Main.immediate) { routeMap.block() }
    }

    private val regionalPreReadCoordinator = com.lagcheck.session.RegionalPreReadCoordinator(
        com.lagcheck.session.RegionalPreReadCollector(onEvent = { regionId, event ->
            onRouteMapThread {
                when (event) {
                    com.lagcheck.session.RegionalPreReadEvent.Sent -> regionSent(regionId)
                    is com.lagcheck.session.RegionalPreReadEvent.Answered -> regionSample(regionId, event.rttMs)
                    com.lagcheck.session.RegionalPreReadEvent.Unanswered -> regionSample(regionId, null)
                }
            }
        })
    )
    private val pathWatcher = NetworkPathWatcher(application)
    private val analyticsCollectionPreference = AnalyticsCollectionPreference.from(
        application,
        buildAllowsCollection = BuildConfig.FIREBASE_ANALYTICS_ENABLED
    )
    // A telemetria do Worker obedece à mesma escolha de coleta do Firebase (paridade com o iOS).
    private val telemetryClient = com.lagcheck.network.worker.TelemetryClient()
    private val telemetry = TelemetryReporter(viewModelScope, PrefsInstallationIdStore(application)) { id, event, game, platform, verdict ->
        analyticsCollectionPreference.isCollectionEnabled && telemetryClient.send(id, event, game, platform, verdict)
    }
    private val productAnalytics: ProductAnalyticsTracker = if (BuildConfig.FIREBASE_ANALYTICS_ENABLED) {
        val firebase = FirebaseAnalyticsRuntime.configure(
            application,
            analyticsCollectionPreference.isCollectionEnabled,
            BuildConfig.ANALYTICS_ENVIRONMENT
        )
        CollectionGatedProductAnalyticsTracker(analyticsCollectionPreference, FirebaseProductAnalyticsTracker(firebase))
    } else {
        NoopProductAnalyticsTracker
    }

    // Decisão 177: o único catálogo é o remoto, com cache persistido de 24 h. O app não leva lista de jogos.
    private val catalogRepository = com.lagcheck.android.data.LagcheckCatalogRepository(application, BuildConfig.CATALOG_BASE_URL)
    private val catalogSyncMutex = Mutex()
    private val _catalogPayload = MutableStateFlow<CatalogPayload?>(null)
    private val _games = MutableStateFlow<List<CatalogGame>>(emptyList())
    val games: StateFlow<List<CatalogGame>> = _games.asStateFlow()
    @Volatile private var remoteGames: Map<String, com.lagcheck.domain.catalog.CatalogGameV2> = emptyMap()
    private val _catalogFailed = MutableStateFlow(false)
    /** Sem cache e sem resposta: a tela de Jogos mostra o erro com "tentar de novo". */
    val catalogFailed: StateFlow<Boolean> = _catalogFailed.asStateFlow()
    private var searchJob: Job? = null
    @Volatile private var loadingMore = false
    /** Região trocada durante o teste: (jogo, escolha). Vale acima de Ajustes até outro jogo ser escolhido. */
    private var testRegion: Pair<String, String>? = null

    private val historyRepository = HistoryRepository(application)
    private val diagnosticsRepository = DiagnosticsRepository(application)
    private val diagnosticsProber = DiagnosticsProber()
    private val diagnosticsInternetCoordinator = DiagnosticsInternetCoordinator(
        prober = diagnosticsProber,
        preReadCoordinator = RegionalPreReadCoordinator()
    )
    private val preferencesRepository = PreferencesRepository(application)
    private val preMatchReminder = com.lagcheck.android.data.PreMatchReminder(application)
    private val _reminderEnabled = MutableStateFlow(preMatchReminder.enabled)
    val reminderEnabledState: StateFlow<Boolean> = _reminderEnabled.asStateFlow()
    private val _reminderPermissionDenied = MutableStateFlow(preMatchReminder.permissionDenied)
    val reminderPermissionDenied: StateFlow<Boolean> = _reminderPermissionDenied.asStateFlow()
    private var pendingReminderGameID: String? = null
    private val reviewPromptStore = com.lagcheck.android.data.PreferencesReviewPromptStore(application)
    private val reviewPromptCoordinator = com.lagcheck.session.ReviewPromptCoordinator(
        store = reviewPromptStore,
        appVersionProvider = {
            try {
                application.packageManager.getPackageInfo(application.packageName, 0).versionName ?: "1.0"
            } catch (_: Exception) {
                "1.0"
            }
        }
    )
    private val _reviewPromptTrigger = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val reviewPromptTrigger: kotlinx.coroutines.flow.Flow<Unit> = _reviewPromptTrigger.receiveAsFlow()
    private var reviewPromptJob: Job? = null

    val updateCoordinator = com.lagcheck.android.update.AppUpdateCoordinator(
        context = application,
        scope = viewModelScope,
        installedVersionName = BuildConfig.VERSION_NAME,
        installedVersionCode = BuildConfig.VERSION_CODE
    )
    val updateUiState = updateCoordinator.uiState

    fun checkForUpdates(manual: Boolean = true) {
        updateCoordinator.checkForUpdates(manual = manual)
    }

    fun startUpdate(activity: android.app.Activity) {
        updateCoordinator.startUpdate(activity)
    }

    fun dismissUpdatePrompt() {
        updateCoordinator.dismissUpdatePrompt()
    }

    fun cancelUpdateDownload() {
        updateCoordinator.cancelDownload()
    }

    fun proceedWithApkInstall(apkFile: java.io.File) {
        updateCoordinator.proceedWithInstallation(apkFile)
    }

    fun openUpdateInBrowser() {
        updateCoordinator.openInBrowser(getApplication())
    }

    fun openUpdateInStore() {
        updateCoordinator.openStore(getApplication())
    }

    private val _currentScreen = MutableStateFlow<Screen>(Screen.Home)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _selectedGame = MutableStateFlow(
        // Até o catálogo chegar (cache ou rede) vale a conexão geral.
        OfficialGameCatalog.genericGaming
    )
    val selectedGame: StateFlow<CatalogGame> = _selectedGame.asStateFlow()

    private val _selectedPlatform = MutableStateFlow(preferencesRepository.selectedPlatform.value)
    val selectedPlatform: StateFlow<String> = _selectedPlatform.asStateFlow()

    private val _selectedConnectionType = MutableStateFlow(preferencesRepository.selectedConnectionType.value)
    val selectedConnectionType: StateFlow<String> = _selectedConnectionType.asStateFlow()

    private val _declaredExternalLink = MutableStateFlow<com.lagcheck.domain.model.ExternalEquipmentLink?>(null)
    val declaredExternalLink: StateFlow<com.lagcheck.domain.model.ExternalEquipmentLink?> = _declaredExternalLink.asStateFlow()

    val historyItems: StateFlow<List<CheckHistoryItem>> = historyRepository.history
    val diagnosticsSavedTargets: StateFlow<List<SavedDiagnosticsTarget>> = diagnosticsRepository.savedTargets
    val diagnosticsHistory: StateFlow<List<DiagnosticsHistoryEntry>> = diagnosticsRepository.history

    private val _diagnosticsState = MutableStateFlow(DiagnosticsUiState())
    val diagnosticsState: StateFlow<DiagnosticsUiState> = _diagnosticsState.asStateFlow()

    val latestCheck: StateFlow<CheckHistoryItem?> = historyItems.map {
        it.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, historyRepository.history.value.firstOrNull())

    val language: StateFlow<String> = preferencesRepository.language
    val onboardingCompleted: StateFlow<Boolean> = preferencesRepository.onboardingCompleted

    fun completeGamingOnboarding() = preferencesRepository.completeGamingOnboarding()

    /** Só existe no Release: Debug não inclui configuração Firebase. */
    val analyticsCollectionAvailable: Boolean = BuildConfig.FIREBASE_ANALYTICS_ENABLED
    private val _analyticsCollectionEnabled = MutableStateFlow(analyticsCollectionPreference.isCollectionEnabled)
    val analyticsCollectionEnabled: StateFlow<Boolean> = _analyticsCollectionEnabled.asStateFlow()

    fun setAnalyticsCollectionEnabled(enabled: Boolean) {
        if (!analyticsCollectionAvailable) return
        analyticsCollectionPreference.setOwnerExcluded(!enabled)
        _analyticsCollectionEnabled.value = analyticsCollectionPreference.isCollectionEnabled
        FirebaseAnalyticsRuntime.setCollectionEnabled(
            getApplication(),
            _analyticsCollectionEnabled.value,
            BuildConfig.ANALYTICS_ENVIRONMENT
        )
    }


    /** [group] é o continente; nulo = destaque no topo. */
    data class RegionCandidate(val id: String, val label: String, val group: String? = null)

    val regionCandidates: StateFlow<List<RegionCandidate>> = kotlinx.coroutines.flow.combine(
        _catalogPayload, language
    ) { payload, lang ->
        if (payload == null) return@combine emptyList()
        val langKey = lang.toAppLanguage().catalogLabelKey()
        val list = mutableListOf<RegionCandidate>()
        list.add(RegionCandidate("automatic", com.lagcheck.domain.presentation.UiStrings.translate("Automática", lang.toAppLanguage())))
        payload.regions.forEach { r ->
            list.add(RegionCandidate(r.id, r.label[langKey] ?: r.id))
        }
        list
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val manualRegionId: StateFlow<String?> = preferencesRepository.manualRegionId

    fun setManualRegionId(regionId: String?) {
        preferencesRepository.setManualRegionId(regionId)
        productAnalytics.track(ProductAnalyticsEvent.ReferenceRegionChanged(regionId ?: "automatic"))
    }

    val favorites: StateFlow<FavoriteGames> = preferencesRepository.favorites
    fun toggleFavorite(gameId: String) {
        val isFavorite = gameId !in favorites.value
        if (!preferencesRepository.toggleFavorite(gameId)) return
        productAnalytics.track(ProductAnalyticsEvent.FavoriteChanged(gameId, isFavorite))
    }

    // Status público da rede do console escolhido (PSN/Xbox/Nintendo). Nulo = nada a avisar (inclui falha de leitura).
    private val platformHealthClient = PlatformHealthClient()
    private val _platformHealth = MutableStateFlow<PlatformHealth?>(null)
    val platformHealth: StateFlow<PlatformHealth?> = _platformHealth.asStateFlow()
    private var platformHealthJob: Job? = null

    private fun refreshPlatformHealth() {
        platformHealthJob?.cancel()
        val platform = PlatformLabels.toPlatform(_selectedPlatform.value)
        _platformHealth.value = null
        platformHealthJob = viewModelScope.launch(Dispatchers.IO) {
            _platformHealth.value = runCatching { platformHealthClient.check(platform) }.getOrNull()?.takeIf { it.isIssueReported }
        }
    }

    private val _liveRadioTelemetry = MutableStateFlow<RadioTelemetrySnapshot?>(null)
    val liveRadioTelemetry: StateFlow<RadioTelemetrySnapshot?> = _liveRadioTelemetry.asStateFlow()

    // Decisão 112: Duelo de Host (Lobby 1v1)
    private val _pendingDuelInvitation = MutableStateFlow<HostDuelPayload?>(null)
    val pendingDuelInvitation: StateFlow<HostDuelPayload?> = _pendingDuelInvitation.asStateFlow()
    private var activeDuelChallenger: HostDuelPayload? = null
    private val _lastDuelResolution = MutableStateFlow<Pair<HostDuelPayload, HostDuelPayload>?>(null)
    val lastDuelResolution: StateFlow<Pair<HostDuelPayload, HostDuelPayload>?> = _lastDuelResolution.asStateFlow()

    fun getSavedGamerNick(): String = preferencesRepository.getGamerNick()

    fun saveGamerNick(nick: String) {
        preferencesRepository.setGamerNick(nick)
    }

    fun handleIncomingDuel(payload: HostDuelPayload) {
        if (payload.isExpired()) {
            return
        }
        _pendingDuelInvitation.value = payload
    }

    fun declineDuelInvitation() {
        _pendingDuelInvitation.value = null
    }

    fun acceptDuelInvitation(payload: HostDuelPayload) {
        _pendingDuelInvitation.value = null
        if (payload.isExpired()) return

        val targetGame = games.value.firstOrNull { it.id.equals(payload.gameId, ignoreCase = true) }
            ?: games.value.firstOrNull() ?: _selectedGame.value

        activeDuelChallenger = payload
        startCheck(targetGame = targetGame, mode = CheckMode.COMPLETE, origin = EntryOrigin.DUEL)
    }

    private var measurementJob: Job? = null
    private var widgetLaunchJob: Job? = null
    private val measurementGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private var dxJob: Job? = null
    private val dxGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private var activeDxAnalytics: ActiveDxAnalytics? = null
    private var hasConsentedMobileData: Boolean = false
    private var nextStartIsRetest: Boolean = false
    private var activeAnalyticsMeasurement: ActiveAnalyticsMeasurement? = null
    private var entryOrigin = EntryOrigin.HOME
    private var regionSelection: String? = null
    private var pendingReminderEntry: String? = null
    /** Tentativa do resultado exibido e a que o reteste repete; só em memória (Decisão 182). */
    private var resultAttempt: AnalyticsJourney.Attempt? = null
    private var retestedAttempt: AnalyticsJourney.Attempt? = null

    private data class ActiveDxAnalytics(
        val targetKind: String,
        val protocol: String,
        val networkType: String
    )

    private data class ActiveAnalyticsMeasurement(
        val gameId: String,
        val gamePlatform: String,
        val networkType: String,
        val regionId: String,
        val startedAtElapsedRealtime: Long
    )

    init {
        refreshRadioTelemetry()
        refreshPlatformHealth()
        telemetry.appOpen()
        updateCoordinator.checkForUpdates(manual = false)
        // Cache primeiro (mesmo vencido), depois a rota remota.
        viewModelScope.launch(Dispatchers.IO) {
            publishCachedCatalog()
            synchronizeCatalogIfNeeded()
        }
    }

    /** Reavalia ao voltar ao app; o repositório renova a cada 24 h. */
    fun resyncCatalogIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) { synchronizeCatalogIfNeeded() }
    }

    fun retryCatalog() {
        _catalogFailed.value = false
        viewModelScope.launch(Dispatchers.IO) { synchronizeCatalogIfNeeded(force = true) }
    }

    /** Busca no servidor: o que for achado entra na lista e a tela filtra como sempre. */
    fun searchCatalog(query: String) {
        searchJob?.cancel()
        if (query.trim().length < 2) return
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(SEARCH_DEBOUNCE_MILLIS)
            catalogRepository.search(query)?.let(::publishCache)
        }
    }

    fun loadMoreGames() {
        if (loadingMore) return
        loadingMore = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                catalogRepository.loadMore()?.let(::publishCache)
            } finally {
                loadingMore = false
            }
        }
    }

    /** Jogos que a pessoa usa continuam no cache mesmo fora das primeiras páginas. */
    private fun pinnedGameIds(): Set<String> = buildSet {
        add(preferencesRepository.selectedGameId.value)
        addAll(preferencesRepository.favorites.value.ids)
        preMatchReminder.gameId?.let(::add)
        WidgetSnapshotStore(getApplication()).currentGameId()?.let(::add)
        historyRepository.history.value.take(50).forEach { add(it.gameId) }
    }.filterTo(mutableSetOf()) { it.isNotBlank() && !PlatformLabels.isGenericGameId(it) }

    private suspend fun synchronizeCatalogIfNeeded(force: Boolean = false) {
        catalogSyncMutex.withLock {
            val fresh = catalogRepository.refresh(pinnedGameIds(), force)
            if (fresh != null) publishCache(fresh)
            else if (_catalogPayload.value == null) _catalogFailed.value = true
        }
    }

    private fun publishCachedCatalog() {
        catalogRepository.cached()?.let(::publishCache)
        val savedRegion = preferencesRepository.manualRegionId.value
        val regions = _catalogPayload.value?.regions ?: return
        if (savedRegion != null && savedRegion != "automatic" && regions.none { it.id == savedRegion }) {
            preferencesRepository.setManualRegionId(null)
        }
    }

    private fun publishCache(cache: com.lagcheck.domain.catalog.CatalogCacheV2) {
        val payload = com.lagcheck.catalog.LagcheckCatalogMapping.payload(cache.page)
        remoteGames = cache.page.games.associateBy { it.id }
        _games.value = cache.page.games.map { game ->
            CatalogGame(
                id = game.id,
                name = game.name,
                category = game.category,
                platforms = game.platformKeys.mapNotNull(PlatformLabels::labelForCatalogKey).distinct(),
                drawableResName = com.lagcheck.android.data.GameCover.localArtName(game.id),
                artworkUrl = game.coverUrl,
                artworkRevision = game.igdbId.toString()
            )
        }
        _catalogFailed.value = false
        publishCatalog(payload)
    }

    private fun publishCatalog(payload: CatalogPayload) {
        _catalogPayload.value = payload
        val available = _games.value
        if (available.isEmpty()) return
        pendingReminderGameID?.let { pending ->
            available.firstOrNull { it.id == pending }?.let { game ->
                pendingReminderGameID = null; chooseGame(game); navigateTo(Screen.Home)
            }
        }
        val selected = available.firstOrNull { it.id == preferencesRepository.selectedGameId.value }
            ?: available.first()
        val changed = _selectedGame.value.id != selected.id
        _selectedGame.value = selected
        // Sem escolha de dispositivo (Decisão 80): só ajusta a plataforma quando o jogo selecionado muda.
        if (changed || _selectedPlatform.value !in selected.platforms) _selectedPlatform.value = preferredPlatformFor(selected)
    }

    /** Catálogo vigente. Sem cache, tenta a rede; sem resposta, não mede nem inventa destino. */
    private suspend fun currentCatalog(): CatalogPayload? {
        _catalogPayload.value?.let { return it }
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            catalogRepository.cached()?.let(::publishCache) ?: synchronizeCatalogIfNeeded(force = true)
        }
        return _catalogPayload.value
    }

    fun navigateTo(screen: Screen) {
        reviewPromptJob?.cancel()
        reviewPromptJob = null
        com.lagcheck.android.data.RemoteArtworkRepository.setDownloadsEnabled(
            screen is Screen.Home || screen is Screen.GameSelection || screen is Screen.History
        )
        _currentScreen.value = screen
    }

    /** Compose roda numa Activity única; as telas internas precisam ser registradas manualmente. */
    fun onScreenViewed(screen: Screen) {
        val screenName = when (screen) {
            is Screen.Home -> "home"
            is Screen.GameSelection -> "games"
            is Screen.History -> "history"
            is Screen.Settings -> "settings"
            is Screen.Diagnostics -> "diagnostics"
            is Screen.ConnectionRequired -> "connection_required"
            is Screen.RegionalSelection -> "regional_selection"
            is Screen.Measurement -> if (screen.showMobileDataConsent) "mobile_data_consent" else "measurement"
            is Screen.Verdict -> "verdict"
            is Screen.QuickResult -> "quick_result"
            is Screen.TechnicalDetails -> "technical_details"
            is Screen.HistoryDetails -> "history_details"
            is Screen.HostDuelVersus -> "duel_versus"
        }
        productAnalytics.track(ProductAnalyticsEvent.ScreenViewed(screenName))
    }

    fun selectNavigationTab(tabName: String, screen: Screen) {
        cancelDiagnosticsSession(trackCancelled = true)
        productAnalytics.track(ProductAnalyticsEvent.NavigationTabSelected(tabName))
        navigateTo(screen)
    }

    fun onGameSearchStarted(queryLength: Int) {
        productAnalytics.track(ProductAnalyticsEvent.GameSearchStarted(queryLength))
    }

    fun onHistoryFilterChanged(filterType: String, filterValue: String) {
        productAnalytics.track(ProductAnalyticsEvent.HistoryFilterChanged(filterType, filterValue))
    }

    fun onHistoryGroupToggled(gameId: String, isExpanded: Boolean) {
        productAnalytics.track(ProductAnalyticsEvent.HistoryGroupToggled(gameId, isExpanded))
    }

    /** Rede que gasta franquia segundo o sistema (Wi-Fi roteado do celular, por exemplo): vale como dados móveis. */
    private fun isMeteredNetwork(): Boolean = runCatching {
        getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered
    }.getOrNull() == true

    /** O que o aparelho sabe do ambiente local agora, vindo só do sistema operacional. */
    private fun environmentOf(radio: RadioTelemetrySnapshot?) = CheckEnvironment(
        isWiFi = radio?.transportType == RadioTelemetrySnapshot.TransportType.WIFI,
        isMetered = radio?.transportType == RadioTelemetrySnapshot.TransportType.WIFI && isMeteredNetwork(),
        gatewayAddress = radio?.gatewayAddress,
        localIp = radio?.localAddress,
        wifiRadio = radio?.wifiDetails
    )

    fun selectGame(game: CatalogGame, platform: String, connectionType: String, declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink? = null) {
        if (testRegion?.first != game.id) testRegion = null
        _selectedGame.value = game
        _selectedPlatform.value = platform
        _declaredExternalLink.value = declaredExternalLink.takeIf { PlatformLabels.toPlatform(platform) != com.lagcheck.catalog.Platform.MOBILE }
        // A conexão não é escolha da pessoa: vem do sistema (`refreshRadioTelemetry`). O parâmetro fica por compatibilidade.
        preferencesRepository.setSelectedGame(game.id)
        preferencesRepository.setSelectedPlatform(platform)
        refreshPlatformHealth()
    }

    private fun preferredPlatformFor(game: CatalogGame): String =
        game.platforms.firstOrNull { it.equals("Mobile", ignoreCase = true) }
            ?: game.platforms.firstOrNull()
            ?: "Mobile"

    /**
     * Escolhe o jogo atual sem perguntar dispositivo (Decisão 80): o aparelho é o celular.
     * A plataforma de rota vem do catálogo: Mobile quando existir, senão o primeiro contexto do jogo.
     */
    fun chooseGame(game: CatalogGame) {
        selectGame(game, preferredPlatformFor(game), _selectedConnectionType.value, null)
        productAnalytics.track(ProductAnalyticsEvent.GameSelected(game.id))
    }

    /** Início direto (Home, Histórico ou teste geral) também conta como jogo escolhido, como no iOS. */
    fun onGameStartedFromHome(game: CatalogGame) {
        productAnalytics.track(ProductAnalyticsEvent.GameSelected(game.id))
    }

    val defaultCheckMode: StateFlow<CheckMode> = preferencesRepository.checkMode

    fun setDefaultCheckMode(mode: CheckMode) {
        preferencesRepository.setCheckMode(mode)
    }

    fun setLanguage(lang: String) {
        if (language.value != lang) {
            productAnalytics.track(ProductAnalyticsEvent.LanguageChanged(languageCodeForAnalytics(lang)))
        }
        preferencesRepository.setLanguage(lang)
        if (preMatchReminder.enabled) preMatchReminder.gameId?.let { preMatchReminder.schedule(it, preMatchReminder.hour, preMatchReminder.minute) }
        com.lagcheck.android.widget.LagCheckWidgetProvider.refreshAsync(getApplication())
    }

    fun reminderHour(): Int = preMatchReminder.hour
    fun reminderMinute(): Int = preMatchReminder.minute
    fun enableReminder() {
        preMatchReminder.markPermissionGranted()
        preMatchReminder.schedule(_selectedGame.value.id)
        _reminderEnabled.value = true
        _reminderPermissionDenied.value = false
        productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("enabled", _selectedGame.value.id))
    }
    fun changeReminderTime(hour: Int, minute: Int) {
        preMatchReminder.gameId?.let {
            preMatchReminder.schedule(it, hour, minute)
            productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("time_changed", it))
        }
    }
    fun disableReminder() {
        val gameId = preMatchReminder.gameId ?: _selectedGame.value.id
        preMatchReminder.cancel()
        _reminderEnabled.value = false
        productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("disabled", gameId))
    }
    fun reminderPermissionDenied() {
        val gameId = preMatchReminder.gameId ?: _selectedGame.value.id
        preMatchReminder.markPermissionDenied()
        _reminderEnabled.value = false
        _reminderPermissionDenied.value = true
        productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("permission_denied", gameId))
    }
    fun refreshReminderPermission(granted: Boolean) {
        if (granted) { preMatchReminder.markPermissionGranted(); _reminderPermissionDenied.value = false }
        else if (preMatchReminder.enabled || preMatchReminder.permissionDenied) reminderPermissionDenied()
    }
    fun openReminderGame(gameId: String) {
        val game = games.value.firstOrNull { it.id == gameId }
        pendingReminderEntry = gameId
        if (game == null) pendingReminderGameID = gameId else { chooseGame(game); navigateTo(Screen.Home) }
    }

    private suspend fun awaitCatalogForWidget(timeoutMs: Long = 5_000L) {
        if (_catalogPayload.value != null || _catalogFailed.value) return
        withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.IO) {
                currentCatalog()
            }
            combine(_catalogPayload, _catalogFailed) { payload, failed -> payload != null || failed }
                .filter { it }
                .first()
        }
    }

    /** Revalida o contexto do widget contra o catálogo vigente antes de iniciar um Teste Completo. */
    fun startCheckFromWidget(gameId: String, platform: String, declaredExternalLink: String?) {
        widgetLaunchJob?.cancel()
        widgetLaunchJob = viewModelScope.launch {
            awaitCatalogForWidget()
            when (val resolution = WidgetLaunchResolver.resolvePopulated(
                gameId = gameId,
                platform = platform,
                declaredExternalLink = declaredExternalLink,
                availableGames = games.value,
                catalogLoaded = _catalogPayload.value != null
            )) {
                is WidgetLaunchResolution.Start -> {
                    productAnalytics.track(
                        ProductAnalyticsEvent.WidgetCheckStarted(
                            resolution.game.id,
                            analyticsPlatform(resolution.platform)
                        )
                    )
                    startCheck(
                        targetGame = resolution.game,
                        platform = resolution.platform,
                        connectionType = _selectedConnectionType.value,
                        declaredExternalLink = resolution.declaredExternalLink,
                        mode = resolution.mode,
                        origin = EntryOrigin.WIDGET
                    )
                }
                WidgetLaunchResolution.CatalogUnavailable -> {
                    interruptActiveMeasurementForWidget()
                    entryOrigin = EntryOrigin.WIDGET
                    trackCheckSetupInconclusive(
                        CatalogGame(gameId, gameId, "", listOf(platform), drawableResName = ""),
                        platform,
                        "catalog_unavailable"
                    )
                    navigateTo(Screen.Home)
                }
                WidgetLaunchResolution.GameRemovedFromCatalog -> {
                    interruptActiveMeasurementForWidget()
                    withContext(Dispatchers.IO) { WidgetSnapshotStore(getApplication()).clear() }
                    navigateTo(Screen.Home)
                }
                WidgetLaunchResolution.InvalidPlatform -> {
                    interruptActiveMeasurementForWidget()
                    navigateTo(Screen.Home)
                }
            }
        }
    }

    /** Toque no widget vazio ou expirado inicia o teste padrão (respeitando defaultCheckMode). */
    fun startDefaultCheckFromWidget() {
        widgetLaunchJob?.cancel()
        widgetLaunchJob = viewModelScope.launch {
            awaitCatalogForWidget()
            val resolution = WidgetLaunchResolver.resolveDefault(
                availableGames = games.value,
                selectedGameId = _selectedGame.value.id.takeIf { it.isNotBlank() },
                selectedPlatform = _selectedPlatform.value.takeIf { it.isNotBlank() },
                declaredExternalLink = _declaredExternalLink.value,
                defaultCheckMode = defaultCheckMode.value,
                preferredPlatformOf = ::preferredPlatformFor
            )
            productAnalytics.track(
                ProductAnalyticsEvent.WidgetCheckStarted(
                    resolution.game.id,
                    analyticsPlatform(resolution.platform)
                )
            )
            startCheck(
                targetGame = resolution.game,
                platform = resolution.platform,
                connectionType = _selectedConnectionType.value,
                declaredExternalLink = resolution.declaredExternalLink,
                mode = resolution.mode,
                origin = EntryOrigin.WIDGET
            )
        }
    }

    fun onWidgetOpened() {
        productAnalytics.track(ProductAnalyticsEvent.WidgetOpened)
    }

    fun clearHistory() {
        productAnalytics.track(ProductAnalyticsEvent.HistoryCleared(historyItems.value.size))
        historyRepository.clearAll()
    }

    fun refreshRadioTelemetry() {
        val snapshot = radioTelemetryProvider.captureCurrentSnapshot()
        _liveRadioTelemetry.value = snapshot
        _selectedConnectionType.value = observedConnectionLabel(snapshot)
    }

    /** Conexão em uso, lida do sistema. Nunca vem de preferência da pessoa. */
    private fun observedConnectionLabel(radio: RadioTelemetrySnapshot?): String = when (radio?.transportType) {
        RadioTelemetrySnapshot.TransportType.WIFI -> "Wi-Fi"
        RadioTelemetrySnapshot.TransportType.CELLULAR -> "Dados móveis"
        RadioTelemetrySnapshot.TransportType.ETHERNET -> "Ethernet"
        else -> "—"
    }

    private fun interruptActiveMeasurementForWidget() {
        cancelDiagnosticsSession(trackCancelled = true)
        if (activeAnalyticsMeasurement != null) trackCancellation("interrupted")
        cancelActiveSession()
    }

    private fun cancelActiveSession() {
        measurementGeneration.incrementAndGet()
        measurementJob?.cancel()
        measurementJob = null
        pathWatcher.stop()
        activeAnalyticsMeasurement = null
    }

    /** Inicia medição da Conexão Geral na melhor rota regional (Decisão 113). */
    fun startGeneralCheck(mode: CheckMode = defaultCheckMode.value, origin: EntryOrigin = EntryOrigin.HOME) {
        onGameStartedFromHome(OfficialGameCatalog.genericGaming)
        startCheck(targetGame = OfficialGameCatalog.genericGaming, mode = mode, origin = origin)
    }

    /** Inicia uma nova sessão completa (com consentimento em dados móveis, se necessário). */
    fun startCompleteCheck(targetGame: CatalogGame, platform: String) {
        // Do Rápido para o Completo conta como reteste, como no iOS.
        retestedAttempt = resultAttempt.takeIf { _currentScreen.value is Screen.QuickResult }
        startCheck(
            targetGame = targetGame,
            platform = platform,
            connectionType = _selectedConnectionType.value,
            declaredExternalLink = _declaredExternalLink.value,
            mode = CheckMode.COMPLETE,
            origin = EntryOrigin.RETEST
        )
    }

    fun startCheck(
        targetGame: CatalogGame = _selectedGame.value,
        platform: String = _selectedPlatform.value,
        connectionType: String = _selectedConnectionType.value,
        declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink? = _declaredExternalLink.value,
        mode: CheckMode = defaultCheckMode.value,
        /** `null` continua a entrada em andamento (troca de região, teste completo depois do rápido). */
        origin: EntryOrigin? = EntryOrigin.HOME
    ) {
        interruptActiveMeasurementForWidget()
        // O confronto pertence ao resultado que o gerou.
        _lastDuelResolution.value = null
        if (origin != null) {
            val reminded = pendingReminderEntry
            pendingReminderEntry = null
            entryOrigin = if (origin == EntryOrigin.HOME && reminded == targetGame.id) EntryOrigin.REMINDER else origin
            // Toda entrada nova redefine a marca: um reteste que não chegou a iniciar não vaza para o teste seguinte.
            nextStartIsRetest = origin == EntryOrigin.RETEST
            if (origin != EntryOrigin.RETEST) retestedAttempt = null
        }
        // Jogo iniciado direto da Home (ex.: CS2 em POPULARES) não pode herdar plataforma incompatível do check anterior.
        val resolvedPlatform = when {
            com.lagcheck.session.PlatformLabels.isGenericGameId(targetGame.id) ->
                platform.takeIf { it.isNotBlank() } ?: "Mobile"
            targetGame.platforms.isEmpty() || targetGame.platforms.any { it.equals(platform, ignoreCase = true) } ->
                platform
            else -> preferredPlatformFor(targetGame)
        }
        selectGame(targetGame, resolvedPlatform, connectionType, declaredExternalLink)
        com.lagcheck.android.data.RemoteArtworkRepository.setDownloadsEnabled(false)
        refreshRadioTelemetry()
        val radioSnapshot = _liveRadioTelemetry.value
        val observedConnection = observedConnectionLabel(radioSnapshot)

        // O aviso de dados móveis depende do que o sistema reporta, não do que foi escolhido na tela.
        val isMobile = radioSnapshot?.transportType == RadioTelemetrySnapshot.TransportType.CELLULAR ||
            (radioSnapshot?.transportType == RadioTelemetrySnapshot.TransportType.WIFI && isMeteredNetwork())

        if (radioSnapshot?.transportType != RadioTelemetrySnapshot.TransportType.WIFI && !isMobile) {
            if (mode == CheckMode.COMPLETE) {
                trackCheckSetupInconclusive(targetGame, resolvedPlatform, "connection_required")
            }
            _currentScreen.value = Screen.ConnectionRequired(targetGame)
            return
        }

        // Completo via dados móveis sempre exige consentimento prévio (até 50 MB de carga).
        if (mode == CheckMode.COMPLETE && isMobile && !hasConsentedMobileData) {
            productAnalytics.track(ProductAnalyticsEvent.MobileDataConsentShown(targetGame.id, analyticsPlatform(resolvedPlatform)))
            _currentScreen.value = Screen.Measurement(
                game = targetGame,
                platform = resolvedPlatform,
                connectionType = observedConnection,
                showMobileDataConsent = true,
                limitedWiFi = radioSnapshot?.transportType == RadioTelemetrySnapshot.TransportType.WIFI,
                mode = CheckMode.COMPLETE
            )
            return
        }

        executeActualCheck(targetGame, resolvedPlatform, observedConnection, _declaredExternalLink.value, radioSnapshot, mode)
    }

    fun confirmMobileDataAndStart() {
        hasConsentedMobileData = true
        productAnalytics.track(
            ProductAnalyticsEvent.MobileDataConsentAction(
                _selectedGame.value.id,
                analyticsPlatform(_selectedPlatform.value),
                "accepted"
            )
        )
        refreshRadioTelemetry()
        val observed = _liveRadioTelemetry.value?.transportType
        if (observed != RadioTelemetrySnapshot.TransportType.WIFI && observed != RadioTelemetrySnapshot.TransportType.CELLULAR) {
            trackCheckSetupInconclusive(_selectedGame.value, _selectedPlatform.value, "connection_required")
            _currentScreen.value = Screen.ConnectionRequired(_selectedGame.value)
            return
        }
        executeActualCheck(
            _selectedGame.value,
            _selectedPlatform.value,
            _selectedConnectionType.value,
            _declaredExternalLink.value,
            _liveRadioTelemetry.value,
            CheckMode.COMPLETE
        )
    }

    /** Decisão 177: sem região confirmada, fixa em Ajustes ou já lembrada, a pessoa escolhe antes de medir. */
    private fun executeActualCheck(
        targetGame: CatalogGame,
        platform: String,
        connectionType: String,
        declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink?,
        radioSnapshot: RadioTelemetrySnapshot?,
        mode: CheckMode = CheckMode.COMPLETE
    ) {
        val gate = measurementGeneration.incrementAndGet()
        measurementJob?.cancel()
        _currentScreen.value = Screen.RegionalSelection(targetGame, platform, connectionType, isConfirming = true, mode = mode)
        measurementJob = viewModelScope.launch {
            val payload = currentCatalog()
            if (measurementGeneration.get() != gate) return@launch
            val decision = payload?.let { regionDecision(it, targetGame) }
            if (payload != null && decision?.ask == true) {
                _currentScreen.value = Screen.RegionalSelection(
                    targetGame, platform, connectionType, isConfirming = false, mode = mode,
                    regionChoices = regionChoices(payload, targetGame.id)
                )
                return@launch
            }
            measurementJob = null
            runCheck(targetGame, platform, connectionType, declaredExternalLink, radioSnapshot, mode)
        }
    }

    private suspend fun regionDecision(payload: CatalogPayload, game: CatalogGame): com.lagcheck.domain.catalog.RegionDecisionV3? {
        val entry = remoteGames[game.id]
        val generic = PlatformLabels.isGenericGameId(game.id)
        if (entry == null && !generic) return null
        fun decide(nearArea: String?) = com.lagcheck.domain.catalog.RemoteRegionRule.decide(
            testChoice = testRegion?.takeIf { it.first == game.id }?.second,
            settingsRegion = preferencesRepository.manualRegionId.value,
            confirmed = entry?.confirmedRegions.orEmpty(),
            suggested = entry?.suggestedRegions.orEmpty(),
            remembered = preferencesRepository.rememberedRegion(game.id),
            available = payload.regions.map { it.id },
            nearArea = nearArea
        )
        var decision = decide(null)
        // Só consulta onde a pessoa está quando isso muda o resultado.
        if (decision.ask && decision.regionIds.isNotEmpty()) {
            com.lagcheck.android.data.ApproxLocationClient.location()?.let {
                decision = decide(com.lagcheck.domain.catalog.RegionArea.near(it.lat, it.lon))
            }
        }
        // A conexão geral não é um jogo: sem escolha, mede todos os pontos de referência.
        return if (generic && decision.ask) decision.copy(ask = false, regionIds = payload.regions.map { it.id }) else decision
    }

    private fun regionSelectionFor(payload: CatalogPayload, game: CatalogGame, source: String): String = regionSelectionOf(
        source = source,
        testChoice = testRegion?.takeIf { it.first == game.id }?.second,
        settingsRegion = preferencesRepository.manualRegionId.value,
        remembered = preferencesRepository.rememberedRegion(game.id),
        available = payload.regions.map { it.id },
        suggested = remoteGames[game.id]?.suggestedRegions.orEmpty()
    )

    /** Sugerida (quando há estimativa que pode ser sugerida) e depois as regiões por continente. */
    fun regionChoices(payload: CatalogPayload, gameId: String): List<RegionCandidate> {
        val language = readinessLanguage().catalogLabelKey()
        val entry = remoteGames[gameId]
        val suggest = entry != null && entry.suggestedRegions.isNotEmpty() && !entry.manualRegion
        val head = if (!suggest) emptyList() else listOf(
            RegionCandidate(
                com.lagcheck.domain.catalog.RemoteRegionRule.SUGGESTED,
                com.lagcheck.domain.presentation.UiStrings.translate("Sugerida (mais próxima)", this.language.value.toAppLanguage())
            )
        )
        val labels = payload.regions.associate { it.id to (it.label[language] ?: it.id) }
        return head + com.lagcheck.domain.catalog.RegionArea.group(payload.regions.map { it.id }, language).flatMap { group ->
            group.regionIds.map { RegionCandidate(it, labels[it] ?: it, group.name) }
        }
    }

    fun currentRegionChoices(gameId: String): List<RegionCandidate> =
        _catalogPayload.value?.let { regionChoices(it, gameId) }.orEmpty()

    /** Escolha no seletor de antes do teste: fica lembrada para o jogo. */
    fun chooseRegion(choiceId: String) {
        val screen = _currentScreen.value as? Screen.RegionalSelection ?: return
        preferencesRepository.setRememberedRegion(screen.game.id, choiceId)
        // Quem chegou aqui no modo completo já passou pelo aviso de dados móveis.
        hasConsentedMobileData = screen.mode == CheckMode.COMPLETE
        startCheck(screen.game, screen.platform, _selectedConnectionType.value, _declaredExternalLink.value, mode = screen.mode, origin = null)
    }

    /** Troca durante o teste: cancela a sessão atual e começa outra na região escolhida. */
    fun changeRegionDuringTest(choiceId: String) {
        val screen = _currentScreen.value as? Screen.Measurement ?: return
        if (choiceId == screen.routeRegionId) return
        testRegion = screen.game.id to choiceId
        if (!PlatformLabels.isGenericGameId(screen.game.id)) preferencesRepository.setRememberedRegion(screen.game.id, choiceId)
        trackCancellation("region_changed")
        hasConsentedMobileData = screen.mode == CheckMode.COMPLETE
        startCheck(screen.game, screen.platform, _selectedConnectionType.value, _declaredExternalLink.value, mode = screen.mode, origin = null)
    }

    private fun runCheck(
        targetGame: CatalogGame,
        platform: String,
        connectionType: String,
        declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink?,
        radioSnapshot: RadioTelemetrySnapshot?,
        mode: CheckMode = CheckMode.COMPLETE
    ) {
        val sessionGen = measurementGeneration.incrementAndGet()
        measurementJob?.cancel()
        pathWatcher.stop()
        hasConsentedMobileData = false // o consentimento vale para esta sessão de medição, não para as próximas

        if (mode == CheckMode.QUICK) {
            val isQuickRetest = nextStartIsRetest
            nextStartIsRetest = false
            executeQuickCheck(sessionGen, targetGame, platform, connectionType, radioSnapshot, isQuickRetest)
            return
        }

        val isRetest = nextStartIsRetest
        nextStartIsRetest = false
        val platformEnum = PlatformLabels.toPlatform(platform)
        if (isRetest) telemetry.retestStarted(targetGame.id, platformEnum) else telemetry.checkStarted(targetGame.id, platformEnum)

        _currentScreen.value = Screen.RegionalSelection(targetGame, platform, connectionType, isConfirming = true)
        // Começo de um check: visão de todos os servidores; "Você" vem da localização aproximada pelo IP, como no site.
        routeMap.reset()
        resolveRouteUser()
        val env = environmentOf(radioSnapshot)
        measurementJob = viewModelScope.launch {
            val payload = currentCatalog()
            if (payload == null) {
                trackCheckSetupInconclusive(targetGame, platform, "catalog_unavailable")
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.RegionalSelection(
                        targetGame, platform, connectionType, isConfirming = false,
                        failureReason = RegionalFailureReason.CATALOG_UNAVAILABLE
                    )
                }
                return@launch
            }

            val isGameOwnedRoute = false
            val regionalSnapshot = regionDecision(payload, targetGame)?.takeIf { !it.ask }?.let { decision ->
                regionSelection = regionSelectionFor(payload, targetGame, decision.source)
                MeasurementPlanner.planRegional(
                    payload, targetGame.id, platform, regionIds = decision.regionIds.toSet(),
                    regionScopeVersion = com.lagcheck.domain.catalog.RemoteRegionRule.VERSION.takeIf { decision.source == "confirmed" }
                )
            }
            if (regionalSnapshot == null || regionalSnapshot.candidates.isEmpty()) {
                trackCheckSetupInconclusive(targetGame, platform, "no_regional_candidates")
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.RegionalSelection(
                        targetGame, platform, connectionType, isConfirming = false,
                        failureReason = RegionalFailureReason.NO_CANDIDATES
                    )
                }
                return@launch
            }

            if (measurementGeneration.get() == sessionGen) {
                _currentScreen.value = Screen.RegionalSelection(targetGame, platform, connectionType, isConfirming = true)
            }

            val job = this.coroutineContext[Job]
            fun cancelledScreen(reason: CancelReason) {
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.Measurement(
                        game = targetGame, platform = platform, connectionType = connectionType,
                        isCancelled = true, showMobileDataConsent = false, cancelReason = reason,
                        mode = CheckMode.COMPLETE
                    )
                }
            }

            // Troca de rede durante a medição ou pré-leitura descarta o resultado parcial.
            pathWatcher.start { viewModelScope.launch {
                if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                    val wasSelectingRegion = _currentScreen.value is Screen.RegionalSelection
                    measurementGeneration.incrementAndGet()
                    job.cancel()
                    pathWatcher.stop()
                    if (wasSelectingRegion) {
                        trackCancellation("network_changed")
                        _currentScreen.value = Screen.Home
                    }
                    else {
                        trackCancellation("network_changed")
                        _currentScreen.value = Screen.Measurement(
                            game = targetGame, platform = platform, connectionType = connectionType,
                            isCancelled = true, showMobileDataConsent = false, cancelReason = CancelReason.NETWORK_CHANGED,
                            mode = CheckMode.COMPLETE
                        )
                    }
                }
            } }
            val decision = try {
                regionalPreReadCoordinator.select(regionalSnapshot, null)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive(com.lagcheck.domain.rules.RegionalSelectionInconclusiveReason.NO_VIABLE_REGIONAL_CANDIDATE)
            }

            if (decision is com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive) {
                pathWatcher.stop()
                trackCheckSetupInconclusive(targetGame, platform, "regional_selection_inconclusive")
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.RegionalSelection(
                        targetGame, platform, connectionType, isConfirming = false,
                        failureReason = RegionalFailureReason.NO_VIABLE_ROUTE
                    )
                }
                return@launch
            }

            val selectedContext = (decision as com.lagcheck.domain.rules.RegionalSelectionDecision.Selected).result.selected.resolvedContext

            var destinationLabel = ""
            // A região escolhida: a câmera do mapa se aproxima dela sem exibir ping provisório.
            routeMap.selectRegion(selectedContext.regionId)
            routeMap.updateSelectedMs(null)
            val restRtts = mutableListOf<Double>()
            var cachedRestBaseline: Screen.RestBaselineSummary? = null
            var wifiStageStatus = if (env.isWiFi) WifiStageStatus.MEASURING else WifiStageStatus.NOT_WIFI
            var wifiReadingState: CheckReadingResult? = null
            fun computeRestBaseline(): Screen.RestBaselineSummary? = synchronized(restRtts) {
                if (restRtts.size < 2) return@synchronized null
                val sorted = restRtts.sorted()
                val mid = sorted.size / 2
                val p50 = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
                val jitter = restRtts.zipWithNext { a, b -> kotlin.math.abs(b - a) }.average()
                Screen.RestBaselineSummary(p50Ms = p50, jitterMs = jitter)
            }
            fun measuring(ratio: Float, ping: Double?, rest: Boolean) {
                // Eventos tardios de um check já cancelado não podem sobrescrever a tela atual.
                if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                    if (!rest && cachedRestBaseline == null) {
                        cachedRestBaseline = computeRestBaseline()
                    }
                    _currentScreen.value = Screen.Measurement(
                        game = targetGame, platform = platform, connectionType = connectionType,
                        progressRatio = ratio.coerceIn(0.04f, 1f), currentPingMs = ping, isPhaseRest = rest,
                        isCancelled = false, showMobileDataConsent = false, destinationName = destinationLabel,
                        routeRegionId = selectedContext.regionId,
                        restBaseline = if (rest) null else cachedRestBaseline,
                        mode = CheckMode.COMPLETE,
                        wifiStageStatus = wifiStageStatus,
                        wifiReading = wifiReadingState
                    )
                }
            }

            measuring(0.04f, null, true)
            val regionLabel = payload.regions.firstOrNull { it.id == selectedContext.regionId }
                ?.label?.get(readinessLanguage().catalogLabelKey())?.takeIf { it.isNotBlank() && it != selectedContext.regionId } ?: referenceRegionLabel()
            destinationLabel = if (selectedContext.routeKind == com.lagcheck.catalog.RouteKind.GAME_OWNED) gameServerLabel() else regionLabel

            try {
                startAnalyticsMeasurement(
                    gameId = targetGame.id,
                    platform = analyticsPlatform(platform),
                    networkType = analyticsNetworkType(radioSnapshot),
                    regionId = selectedContext.regionId,
                    isRetest = isRetest
                )
                var lastPing: Double? = null
                val result = orchestrator.run(
                    context = selectedContext,
                    env = env,
                    onLocalMeasured = { reading ->
                        wifiReadingState = reading
                        wifiStageStatus = WifiStageStatus.COMPLETED
                        measuring(0.06f, lastPing, true)
                    }
                ) { p ->
                    if (env.isWiFi && wifiStageStatus == WifiStageStatus.MEASURING) {
                        wifiStageStatus = WifiStageStatus.COMPLETED
                    }
                    // CheckProgress com RTT é uma resposta válida já correlacionada (`ProbeProgress.Received`).
                    val ping = p.latestPingMs
                    if (ping != null) {
                        lastPing = ping
                        val restMedian = if (p.phase == CheckPhase.REST) {
                            synchronized(restRtts) { restRtts.add(ping); restRtts.sorted() }.let { sorted ->
                                val mid = sorted.size / 2
                                if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
                            }
                        } else null
                        // Como no site: cada resposta real sai de "Você", chega e volta; o rótulo mostra a mediana do repouso.
                        onRouteMapThread {
                            if (measurementGeneration.get() == sessionGen) {
                                probe(ping)
                                if (restMedian != null) updateSelectedMs(restMedian)
                            }
                        }
                    }
                    measuring(p.ratio, lastPing, p.phase == CheckPhase.REST)
                }

                // Conexão que caiu no meio (watchdog) é cancelamento por integridade, não veredito.
                if (result.abortReason != null) {
                    if (WidgetCompletionPolicy.decide(CheckMode.COMPLETE, hasAbortReason = true, threwError = false, verdict = null, pingMs = null) == WidgetTerminalAction.CLEAR) {
                        withContext(Dispatchers.IO) { WidgetSnapshotStore(getApplication()).clear() }
                    }
                    trackInconclusive("insufficient_responses")
                    cancelledScreen(CancelReason.POOR_QUALITY)
                    return@launch
                }

                // Decisão 160 (achado do Camillo/Renan): quando o jogo é ambíguo, o veredito
                // já saiu da régua mais rigorosa (evaluateConservative, no CheckOrchestrator).
                // As métricas de detalhe/histórico precisam vir da MESMA régua, não sempre do
                // perfil "principal" — senão a manchete é conservadora mas o número técnico
                // salvo no histórico conta a história do perfil mais leniente.
                val metricsProfileId = selectedContext.candidateProfileIds
                    ?.firstOrNull { candidate ->
                        com.lagcheck.domain.rules.GameReadinessEvaluator.evaluate(
                            result.restSamples, result.loadSamples, candidate
                        ).verdict == result.assessment.verdict
                    }
                    ?: selectedContext.profileId
                val deepCheckResult = com.lagcheck.domain.rules.DeepCheckEvaluator.evaluate(
                    restSamples = result.restSamples,
                    loadSamples = result.loadSamples,
                    profile = metricsProfileId
                )
                val completedDeepCheck = deepCheckResult as? com.lagcheck.domain.rules.DeepCheckEvaluation.Completed
                val metrics = completedDeepCheck?.result?.metrics

                val evaluation = ReadinessPresenter.present(
                    assessment = result.assessment,
                    language = readinessLanguage(),
                    platform = platform,
                    connectionType = connectionType,
                    declaredExternalLink = declaredExternalLink,
                    destinationName = if (selectedContext.routeKind == com.lagcheck.catalog.RouteKind.GAME_OWNED) {
                        gameServerLabel()
                    } else if (selectedContext.regionScopeVersion != null) {
                        trf("%s · região do jogo (estimativa)", regionLabel)
                    } else trf("%s · rota regional de referência", regionLabel),
                    confidence = selectedContext.confidence,
                    latencySeries = result.latencySeries,
                    radio = radioSnapshot,
                    regionLabel = regionLabel,
                    regionIsGameScope = selectedContext.regionScopeVersion != null,
                    // Onde a fase sob carga começa na série. Sem carga medida, não há trecho "sob carga" para rotular.
                    loadStartIndex = if (result.loadMeasured) result.restSamples.count { it.isValidResponse } else null,
                    metrics = metrics
                )

                // Um resultado final, inclusive inconclusivo por amostra insuficiente,
                // entra no ritual. Cancelamentos e troca de rede retornam antes daqui.
                historyRepository.recordCheck(
                    game = targetGame,
                    evaluation = evaluation,
                    profileRuleVersion = selectedContext.profileRuleVersion,
                    regionId = selectedContext.regionId,
                    observedNetwork = radioSnapshot?.transportType?.name,
                    validResponseCount = result.restSamples.count { it.isValidResponse }
                )
                // O widget só recebe um Teste Completo conclusivo com p50 real; miniatura leve é gravada em IO.
                withContext(Dispatchers.IO) {
                    val widgetStore = WidgetSnapshotStore(getApplication())
                    val action = WidgetCompletionPolicy.decide(
                        mode = CheckMode.COMPLETE,
                        hasAbortReason = false,
                        threwError = false,
                        verdict = evaluation.verdict,
                        pingMs = evaluation.pingMs
                    )
                    if (action == WidgetTerminalAction.SAVE) {
                        historyRepository.history.value.firstOrNull()?.let { item ->
                            widgetStore.save(targetGame, item, regionLabel)
                        }
                    } else if (action == WidgetTerminalAction.CLEAR) {
                        widgetStore.clear()
                    }
                }

                // Decisão 77: Sistema Unificado de Avaliação In-App (Google Play In-App Review)
                // Disparo de delight oportuno: estritamente veredito READY, 3 checks acumulados e cancelável se sair da tela/background
                if (evaluation.verdict == GameReadinessVerdict.READY) {
                    val shouldPrompt = reviewPromptCoordinator.recordMeasurementCompleted(GameReadinessVerdict.READY)
                    if (shouldPrompt) {
                        reviewPromptJob?.cancel()
                        reviewPromptJob = viewModelScope.launch {
                            kotlinx.coroutines.delay(1500)
                            if (_currentScreen.value is Screen.Verdict) {
                                reviewPromptCoordinator.recordPromptPresented()
                                _reviewPromptTrigger.send(Unit)
                            }
                        }
                    }
                }

                if (evaluation.verdict == GameReadinessVerdict.INCONCLUSIVE) {
                    trackInconclusive("insufficient_samples")
                } else {
                    completedDeepCheck?.result?.restResult?.resultClass?.analyticsValue()
                        ?.let(::trackCompletion)
                        ?: trackInconclusive("missing_result_class")
                }
                telemetry.verdictViewed(targetGame.id, platformEnum, evaluation.verdict)
                val duelChallenger = activeDuelChallenger
                if (duelChallenger != null && evaluation.verdict != GameReadinessVerdict.INCONCLUSIVE) {
                    val myNick = preferencesRepository.getGamerNick()
                    val opponent = HostDuelPayload(
                        gameId = targetGame.id,
                        regionId = selectedContext.regionId,
                        p50Ms = evaluation.pingMs ?: 0.0,
                        packetLossPercent = evaluation.packetLossPercentage ?: 0.0,
                        jitterMs = evaluation.jitterMs ?: 0.0,
                        verdict = evaluation.verdict,
                        challengerNick = myNick
                    )
                    _lastDuelResolution.value = duelChallenger to opponent
                    activeDuelChallenger = null
                    _currentScreen.value = Screen.HostDuelVersus(duelChallenger, opponent, targetGame.name,
                        measured = targetGame to evaluation)
                } else {
                    activeDuelChallenger = null
                    _currentScreen.value = Screen.Verdict(
                        game = targetGame,
                        evaluation = evaluation,
                        platform = platform,
                        routeRegionId = selectedContext.regionId,
                        validResponseCount = result.restSamples.count { it.isValidResponse },
                        totalResponseCount = result.restSamples.size.takeIf { it > 0 },
                        wifiReading = result.wifiReading,
                        isWiFiConnection = env.isWiFi
                    )
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (WidgetCompletionPolicy.decide(CheckMode.COMPLETE, hasAbortReason = false, threwError = true, verdict = null, pingMs = null) == WidgetTerminalAction.CLEAR) {
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                        runCatching { WidgetSnapshotStore(getApplication()).clear() }
                    }
                }
                trackInconclusive("measurement_error")
                cancelledScreen(CancelReason.UNAVAILABLE)
            } finally {
                if (measurementGeneration.get() == sessionGen) {
                    pathWatcher.stop()
                }
            }
        }
    }

    /**
     * Leitura rápida de 20 s (Decisão 168): orçamento monotônico desde o início autorizado incluindo preparo
     * regional, apenas UDP real em repouso, sem carga, sem veredito Ranked/score, sem histórico/ads/analytics.
     */
    private fun executeQuickCheck(
        sessionGen: Int,
        targetGame: CatalogGame,
        platform: String,
        connectionType: String,
        radioSnapshot: RadioTelemetrySnapshot?,
        isRetest: Boolean
    ) {
        val startedAtNanos = System.nanoTime()
        val env = environmentOf(radioSnapshot)
        _currentScreen.value = Screen.RegionalSelection(targetGame, platform, connectionType, isConfirming = true, mode = CheckMode.QUICK)
        routeMap.reset()
        resolveRouteUser()

        measurementJob = viewModelScope.launch {
            val job = this.coroutineContext[Job]
            fun cancelledScreen(reason: CancelReason) {
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.Measurement(
                        game = targetGame,
                        platform = platform,
                        connectionType = connectionType,
                        isCancelled = true,
                        showMobileDataConsent = false,
                        cancelReason = reason,
                        mode = CheckMode.QUICK
                    )
                }
            }

            pathWatcher.start {
                viewModelScope.launch {
                    if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                        val wasSelectingRegion = _currentScreen.value is Screen.RegionalSelection
                        measurementGeneration.incrementAndGet()
                        trackCancellation("network_changed")
                        job.cancel()
                        pathWatcher.stop()
                        if (wasSelectingRegion) {
                            _currentScreen.value = Screen.Home
                        } else {
                            _currentScreen.value = Screen.Measurement(
                                game = targetGame,
                                platform = platform,
                                connectionType = connectionType,
                                isCancelled = true,
                                showMobileDataConsent = false,
                                cancelReason = CancelReason.NETWORK_CHANGED,
                                mode = CheckMode.QUICK
                            )
                        }
                    }
                }
            }

            var setupFailure: RegionalFailureReason? = null
            var resolvedRegionLabel = referenceRegionLabel()
            var destinationLabel = ""
            var selectedRegionId: String? = null
            val quickRtts = mutableListOf<Double>()
            var lastPing: Double? = null

            try {
                val quickResult = quickOrchestrator.run(
                    env = env,
                    startedAtNanos = startedAtNanos,
                    prepareRegional = prepare@{
                        val payload = currentCatalog()
                        if (payload == null) {
                            setupFailure = RegionalFailureReason.CATALOG_UNAVAILABLE
                            return@prepare null
                        }
                        val isGameOwnedRoute = false
                        val regionalSnapshot = regionDecision(payload, targetGame)?.takeIf { !it.ask }?.let { decision ->
                            regionSelection = regionSelectionFor(payload, targetGame, decision.source)
                            MeasurementPlanner.planRegional(
                                payload, targetGame.id, platform, regionIds = decision.regionIds.toSet(),
                                regionScopeVersion = com.lagcheck.domain.catalog.RemoteRegionRule.VERSION
                                    .takeIf { decision.source == "confirmed" }
                            )
                        }
                        if (regionalSnapshot == null || regionalSnapshot.candidates.isEmpty()) {
                            setupFailure = RegionalFailureReason.NO_CANDIDATES
                            return@prepare null
                        }
                        val decision = try {
                            regionalPreReadCoordinator.select(regionalSnapshot, null)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive(
                                com.lagcheck.domain.rules.RegionalSelectionInconclusiveReason.NO_VIABLE_REGIONAL_CANDIDATE
                            )
                        }
                        if (decision is com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive) {
                            trackCheckSetupInconclusive(targetGame, platform, "regional_selection_inconclusive")
                            return@prepare null
                        }
                        val selectedContext = (decision as com.lagcheck.domain.rules.RegionalSelectionDecision.Selected).result.selected.resolvedContext
                        selectedRegionId = selectedContext.regionId
                        resolvedRegionLabel = payload.regions.firstOrNull { it.id == selectedContext.regionId }
                            ?.label?.get(readinessLanguage().catalogLabelKey())
                            ?.takeIf { it.isNotBlank() && it != selectedContext.regionId }
                            ?: referenceRegionLabel()
                        destinationLabel = if (selectedContext.routeKind == com.lagcheck.catalog.RouteKind.GAME_OWNED) {
                            gameServerLabel()
                        } else {
                            resolvedRegionLabel
                        }
                        routeMap.selectRegion(selectedContext.regionId)
                        routeMap.updateSelectedMs(null)
                        if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                            _currentScreen.value = Screen.Measurement(
                                game = targetGame,
                                platform = platform,
                                connectionType = connectionType,
                                progressRatio = 0.04f,
                                currentPingMs = null,
                                isPhaseRest = true,
                                isCancelled = false,
                                showMobileDataConsent = false,
                                destinationName = destinationLabel,
                                routeRegionId = selectedContext.regionId,
                                mode = CheckMode.QUICK,
                                wifiStageStatus = if (env.isWiFi) WifiStageStatus.MEASURING else WifiStageStatus.NOT_WIFI
                            )
                        }
                        startAnalyticsMeasurement(
                            gameId = targetGame.id,
                            platform = analyticsPlatform(platform),
                            networkType = analyticsNetworkType(radioSnapshot),
                            regionId = selectedContext.regionId,
                            isRetest = isRetest,
                            mode = "quick"
                        )
                        selectedContext
                    }
                ) { p ->
                    if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                        val ping = p.latestPingMs
                        if (ping != null) {
                            lastPing = ping
                            val median = synchronized(quickRtts) {
                                quickRtts.add(ping)
                                val sorted = quickRtts.sorted()
                                val mid = sorted.size / 2
                                if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
                            }
                            onRouteMapThread {
                                if (measurementGeneration.get() == sessionGen) {
                                    probe(ping)
                                    updateSelectedMs(median)
                                }
                            }
                        }
                        val wifiDone = !env.isWiFi || p.stage != QuickCheckStage.WIFI
                        _currentScreen.value = Screen.Measurement(
                            game = targetGame,
                            platform = platform,
                            connectionType = connectionType,
                            progressRatio = p.ratio.coerceIn(0.04f, 1f),
                            currentPingMs = lastPing,
                            isPhaseRest = true,
                            isCancelled = false,
                            showMobileDataConsent = false,
                            destinationName = destinationLabel,
                            routeRegionId = p.regionId ?: selectedRegionId,
                            mode = CheckMode.QUICK,
                            wifiStageStatus = when {
                                !env.isWiFi -> WifiStageStatus.NOT_WIFI
                                wifiDone -> WifiStageStatus.COMPLETED
                                else -> WifiStageStatus.MEASURING
                            },
                            wifiReading = p.wifiReading
                        )
                    }
                }

                if (measurementGeneration.get() != sessionGen) return@launch
                val failure = setupFailure
                if (failure != null) {
                    trackCheckSetupInconclusive(targetGame, platform, failure.name.lowercase())
                    _currentScreen.value = Screen.RegionalSelection(
                        game = targetGame,
                        platform = platform,
                        connectionType = connectionType,
                        isConfirming = false,
                        failureReason = failure
                    )
                    return@launch
                }

                if (quickResult.routeReading != null) trackCompletion("quick_reading")
                else trackInconclusive("no_samples")

                _currentScreen.value = Screen.QuickResult(
                    game = targetGame,
                    platform = platform,
                    connectionType = connectionType,
                    routeRegionId = quickResult.context?.regionId ?: selectedRegionId,
                    regionLabel = resolvedRegionLabel,
                    routeReading = quickResult.routeReading,
                    wifiReading = quickResult.wifiReading,
                    isWiFi = env.isWiFi,
                    regionIsGameScope = quickResult.context?.regionScopeVersion != null,
                )
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (WidgetCompletionPolicy.decide(CheckMode.COMPLETE, hasAbortReason = false, threwError = true, verdict = null, pingMs = null) == WidgetTerminalAction.CLEAR) {
                    withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                        runCatching { WidgetSnapshotStore(getApplication()).clear() }
                    }
                }
                trackInconclusive("measurement_error")
                cancelledScreen(CancelReason.UNAVAILABLE)
            } finally {
                if (measurementGeneration.get() == sessionGen) {
                    pathWatcher.stop()
                }
            }
        }
    }

    private fun readinessLanguage(): ReadinessLanguage = language.value.toAppLanguage()

    /** Nome da região no idioma do app, para os rótulos do mapa de medição (sem expor identificadores internos). */
    fun routeRegionName(regionId: String): String =
        _catalogPayload.value?.regions?.firstOrNull { it.id == regionId }
            ?.label?.get(readinessLanguage().catalogLabelKey())?.takeIf { it.isNotBlank() && it != regionId }
            ?: referenceRegionLabel()

    private fun referenceRegionLabel(): String = when (readinessLanguage()) {
        ReadinessLanguage.PT_BR -> "Região de referência"
        ReadinessLanguage.EN -> "Reference region"
        ReadinessLanguage.ES -> "Región de referencia"
    }

    /** Sem host/porta na UI: só a distinção entre servidor de jogo (rota própria validada) e referência regional. */
    private fun gameServerLabel(): String = when (readinessLanguage()) {
        ReadinessLanguage.PT_BR -> "Servidor de jogo"
        ReadinessLanguage.EN -> "Game server"
        ReadinessLanguage.ES -> "Servidor de juego"
    }

    /** Chave do idioma nos rótulos de região do catálogo (`pt-BR`, `en`, `es`). */
    private fun ReadinessLanguage.catalogLabelKey(): String = when (this) {
        ReadinessLanguage.PT_BR -> "pt-BR"
        ReadinessLanguage.EN -> "en"
        ReadinessLanguage.ES -> "es"
    }

    /** Fechar o app ou ir para segundo plano durante a medição descarta o resultado parcial. */
    fun onAppBackgrounded() {
        reviewPromptJob?.cancel()
        reviewPromptJob = null
        val screen = _currentScreen.value
        if (activeAnalyticsMeasurement != null) trackCancellation("background")
        if (screen is Screen.Measurement && !screen.isCancelled && !screen.showMobileDataConsent) {
            cancelActiveSession()
            _currentScreen.value = screen.copy(isCancelled = true, cancelReason = CancelReason.BACKGROUND)
        } else if (screen is Screen.RegionalSelection && screen.isConfirming) {
            cancelActiveSession()
            _currentScreen.value = Screen.Home
        } else if (screen is Screen.Diagnostics && _diagnosticsState.value.isRunning) {
            cancelDiagnosticsSession(trackCancelled = true)
            _diagnosticsState.value = _diagnosticsState.value.copy(
                isRunning = false,
                stage = DiagnosticsStageLabel.IDLE,
                cancelledMessage = true
            )
        }
    }

    fun cancelCheck() {
        val screen = _currentScreen.value
        if (screen is Screen.Measurement && screen.showMobileDataConsent) {
            productAnalytics.track(
                ProductAnalyticsEvent.MobileDataConsentAction(
                    screen.game.id,
                    analyticsPlatform(screen.platform),
                    "declined"
                )
            )
        }
        trackCancellation("user_cancelled")
        cancelActiveSession()
        _currentScreen.value = Screen.Home
    }

    fun retryCheck() {
        val mode = when (val screen = _currentScreen.value) {
            is Screen.Measurement -> screen.mode
            is Screen.QuickResult -> CheckMode.QUICK
            else -> defaultCheckMode.value
        }
        // Depois de um resultado, o reteste aponta para ele; depois de um cancelamento, para a tentativa atual.
        retestedAttempt = resultAttempt.takeIf { _currentScreen.value is Screen.Verdict || _currentScreen.value is Screen.QuickResult }
        startCheck(_selectedGame.value, _selectedPlatform.value, _selectedConnectionType.value, _declaredExternalLink.value,
            mode = mode, origin = EntryOrigin.RETEST)
    }

    fun onQuickResultViewed(game: CatalogGame, platform: String, hasReading: Boolean) {
        productAnalytics.track(ProductAnalyticsEvent.ResultViewed(
            gameId = game.id,
            gamePlatform = analyticsPlatform(platform),
            resultClass = if (hasReading) "quick_reading" else "inconclusive"
        ))
    }

    /** Chamado pela tela já composta: não confunde navegar com resultado visto. */
    fun onResultViewed(game: CatalogGame, evaluation: GameReadinessEvaluation) {
        AnalyticsJourney.shared.resume(resultAttempt)
        productAnalytics.track(
            ProductAnalyticsEvent.ResultViewed(
                gameId = game.id,
                gamePlatform = analyticsPlatform(_selectedPlatform.value),
                resultClass = evaluation.verdict.name.lowercase()
            )
        )
    }

    private fun startAnalyticsMeasurement(
        gameId: String,
        platform: String,
        networkType: String,
        regionId: String,
        isRetest: Boolean,
        mode: String = "complete"
    ) {
        val measurement = ActiveAnalyticsMeasurement(gameId, platform, networkType, regionId, SystemClock.elapsedRealtime())
        activeAnalyticsMeasurement = measurement
        // Antes do início: o reteste aponta para a tentativa que está sendo repetida.
        if (isRetest) {
            AnalyticsJourney.shared.resume(retestedAttempt)
            productAnalytics.track(ProductAnalyticsEvent.RetestStarted(gameId, platform))
        }
        retestedAttempt = null
        productAnalytics.track(ProductAnalyticsEvent.LagcheckStarted(
            gameId, platform, networkType, regionId, mode, regionSelection, entryOrigin.value
        ))
    }

    private fun trackCompletion(resultClass: String) {
        val measurement = activeAnalyticsMeasurement ?: return
        activeAnalyticsMeasurement = null
        productAnalytics.track(
            ProductAnalyticsEvent.LagcheckCompleted(
                measurement.gameId,
                measurement.gamePlatform,
                measurement.networkType,
                measurement.regionId,
                resultClass,
                (SystemClock.elapsedRealtime() - measurement.startedAtElapsedRealtime) / 1_000
            )
        )
        resultAttempt = AnalyticsJourney.shared.currentCheck()
    }

    private fun trackInconclusive(reason: String) {
        val measurement = activeAnalyticsMeasurement ?: return
        activeAnalyticsMeasurement = null
        productAnalytics.track(ProductAnalyticsEvent.LagcheckInconclusive(
            measurement.gameId, measurement.gamePlatform, measurement.networkType, measurement.regionId, reason
        ))
        resultAttempt = AnalyticsJourney.shared.currentCheck()
    }

    private fun trackCheckSetupInconclusive(game: CatalogGame, platform: String, reason: String) {
        // Sem tentativa nova: o próximo reteste não pode apontar para o resultado anterior.
        resultAttempt = null
        productAnalytics.track(
            ProductAnalyticsEvent.CheckSetupInconclusive(game.id, analyticsPlatform(platform), reason, entryOrigin.value)
        )
    }

    private fun currentCancellationStage(): String = when (val s = _currentScreen.value) {
        is Screen.RegionalSelection -> "preread"
        is Screen.Measurement -> when {
            s.showMobileDataConsent -> "consent"
            s.isPhaseRest -> "rest"
            else -> "load"
        }
        else -> "unknown"
    }

    private fun trackCancellation(reason: String, stage: String = currentCancellationStage()) {
        val measurement = activeAnalyticsMeasurement ?: return
        activeAnalyticsMeasurement = null
        productAnalytics.track(ProductAnalyticsEvent.LagcheckCancelled(
            measurement.gameId, measurement.gamePlatform, measurement.networkType, measurement.regionId, reason, stage
        ))
    }

    fun onDetailsViewed(game: CatalogGame, evaluation: GameReadinessEvaluation) {
        val platform = analyticsPlatform(evaluation.platform)
        AnalyticsJourney.shared.resume(resultAttempt)
        productAnalytics.track(
            ProductAnalyticsEvent.DetailsViewed(game.id, platform, evaluation.verdict.name.lowercase())
        )
        if (evaluation.recommendations.isNotEmpty()) {
            productAnalytics.track(
                ProductAnalyticsEvent.RecommendationsViewed(game.id, platform, evaluation.recommendations.size)
            )
        }
    }

    fun onShare(gameId: String, platform: String, attempt: ShareAttempt, signal: ShareSignal) {
        AnalyticsJourney.shared.resume(resultAttempt)
        attempt.events(signal, gameId, analyticsPlatform(platform)).forEach(productAnalytics::track)
    }

    fun onReviewPromptRequested() {
        productAnalytics.track(ProductAnalyticsEvent.ReviewPromptRequested)
    }

    fun onReviewPromptLaunched() {
        productAnalytics.track(ProductAnalyticsEvent.ReviewPromptLaunched)
    }

    private fun analyticsNetworkType(radio: RadioTelemetrySnapshot?): String = when (radio?.transportType) {
        RadioTelemetrySnapshot.TransportType.WIFI -> "wifi"
        RadioTelemetrySnapshot.TransportType.CELLULAR -> "cellular"
        RadioTelemetrySnapshot.TransportType.ETHERNET -> "other"
        else -> "other"
    }

    private fun analyticsPlatform(platform: String): String =
        com.lagcheck.android.analytics.analyticsGamePlatform(platform)

    private fun languageCodeForAnalytics(language: String): String = when (language.toAppLanguage()) {
        ReadinessLanguage.PT_BR -> "pt_br"
        ReadinessLanguage.EN -> "en"
        ReadinessLanguage.ES -> "es"
    }

    private fun com.lagcheck.domain.model.ResultClass.analyticsValue(): String = when (this) {
        com.lagcheck.domain.model.ResultClass.EXCELLENT -> "excellent"
        com.lagcheck.domain.model.ResultClass.GREAT -> "great"
        com.lagcheck.domain.model.ResultClass.UNSTABLE -> "unstable"
        com.lagcheck.domain.model.ResultClass.LAG_RISK -> "lagRisk"
    }

    override fun onCleared() {
        cancelDiagnosticsSession(trackCancelled = false)
        pathWatcher.stop()
        super.onCleared()
    }

    // region Diagnostics Core (Decisão 178)

    fun openDiagnostics() {
        cancelActiveSession()
        cancelDiagnosticsSession(trackCancelled = false)
        refreshDiagnosticsNetworkSnapshot()
        _diagnosticsState.value = _diagnosticsState.value.copy(
            cancelledMessage = false,
            validationError = null,
            dnsFailed = false
        )
        navigateTo(Screen.Diagnostics)
    }

    fun openDiagnosticsTab() {
        // Tocar de novo na aba não pode cancelar a medição em curso.
        if (_currentScreen.value is Screen.Diagnostics) return
        productAnalytics.track(ProductAnalyticsEvent.NavigationTabSelected("diagnostics"))
        openDiagnostics()
    }

    fun closeDiagnostics() {
        cancelDiagnosticsSession(trackCancelled = true)
        navigateTo(Screen.Home)
    }

    fun selectDiagnosticsTab(tab: DiagnosticsTab) {
        if (_diagnosticsState.value.activeTab == tab) return
        cancelDiagnosticsSession(trackCancelled = true)
        refreshDiagnosticsNetworkSnapshot()
        _diagnosticsState.value = _diagnosticsState.value.copy(
            activeTab = tab,
            isRunning = false,
            stage = DiagnosticsStageLabel.IDLE,
            cancelledMessage = false,
            validationError = null,
            dnsFailed = false
        )
    }

    fun refreshDiagnosticsNetwork() {
        refreshDiagnosticsNetworkSnapshot()
    }

    fun cancelActiveDiagnostics() {
        cancelDiagnosticsSession(trackCancelled = true)
        _diagnosticsState.value = _diagnosticsState.value.copy(
            isRunning = false,
            stage = DiagnosticsStageLabel.IDLE,
            cancelledMessage = true
        )
    }

    fun startMyNetworkDiagnostics() {
        cancelActiveSession()
        cancelDiagnosticsSession(trackCancelled = false)
        refreshDiagnosticsNetworkSnapshot()

        val radio = _liveRadioTelemetry.value
        val transport = radio?.transportType ?: RadioTelemetrySnapshot.TransportType.OTHER
        if (transport != RadioTelemetrySnapshot.TransportType.WIFI &&
            transport != RadioTelemetrySnapshot.TransportType.CELLULAR
        ) {
            _diagnosticsState.value = _diagnosticsState.value.copy(
                isRunning = false,
                stage = DiagnosticsStageLabel.IDLE,
                localUnsupportedTransport = true,
                localReading = null,
                cancelledMessage = false
            )
            return
        }

        val gen = dxGeneration.incrementAndGet()
        val networkType = analyticsNetworkType(radio)
        startDxAnalytics(targetKind = "my_network", protocol = "udp_dns_local", networkType = networkType)
        _diagnosticsState.value = _diagnosticsState.value.copy(
            isRunning = true,
            stage = DiagnosticsStageLabel.PROBING_LOCAL_DNS,
            progressCompleted = 0,
            progressPlanned = if (transport == RadioTelemetrySnapshot.TransportType.WIFI && radio?.gatewayAddress != null) 5 else 0,
            latestPingMs = null,
            cancelledMessage = false,
            localUnsupportedTransport = false,
            localReading = null
        )

        dxJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            pathWatcher.start {
                viewModelScope.launch {
                    if (dxGeneration.get() == gen && job?.isActive == true) {
                        cancelDiagnosticsSession(trackCancelled = true)
                        _diagnosticsState.value = _diagnosticsState.value.copy(
                            isRunning = false,
                            stage = DiagnosticsStageLabel.IDLE,
                            cancelledMessage = true
                        )
                    }
                }
            }

            try {
                when (val result = diagnosticsProber.probeLocalNetwork(transport, radio?.gatewayAddress)) {
                    is LocalNetworkProbeResult.UnsupportedTransport -> {
                        if (dxGeneration.get() != gen) return@launch
                        completeDxAnalytics("none", "unobservable")
                        _diagnosticsState.value = _diagnosticsState.value.copy(
                            isRunning = false,
                            stage = DiagnosticsStageLabel.IDLE,
                            localUnsupportedTransport = true,
                            localReading = null
                        )
                    }
                    is LocalNetworkProbeResult.Supported -> {
                        if (dxGeneration.get() != gen) return@launch
                        completeDxAnalytics(
                            protocol = result.reading.protocol.analyticsDxProtocol(),
                            outcomeStatus = result.reading.status.analyticsDxOutcome()
                        )
                        _diagnosticsState.value = _diagnosticsState.value.copy(
                            isRunning = false,
                            stage = DiagnosticsStageLabel.IDLE,
                            localUnsupportedTransport = false,
                            localReading = result.reading
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (dxGeneration.get() == gen) {
                    completeDxAnalytics("udp_dns_local", "unobservable")
                    _diagnosticsState.value = _diagnosticsState.value.copy(
                        isRunning = false,
                        stage = DiagnosticsStageLabel.IDLE
                    )
                }
            } finally {
                if (dxGeneration.get() == gen) {
                    pathWatcher.stop()
                }
            }
        }
    }

    fun selectInternetDiagnosticsRegion(regionId: String) {
        if (_diagnosticsState.value.isRunning) {
            cancelDiagnosticsSession(trackCancelled = true)
        }
        _diagnosticsState.value = _diagnosticsState.value.copy(
            selectedInternetRegion = regionId,
            resolvedInternetRegionId = null,
            internetReading = null,
            isRunning = false,
            stage = DiagnosticsStageLabel.IDLE,
            cancelledMessage = false
        )
    }

    fun startInternetDiagnostics() {
        cancelActiveSession()
        cancelDiagnosticsSession(trackCancelled = false)
        refreshDiagnosticsNetworkSnapshot()

        val radio = _liveRadioTelemetry.value
        val networkType = analyticsNetworkType(radio)
        val selectedOption = _diagnosticsState.value.selectedInternetRegion
        val isClosest = selectedOption == DiagnosticsInternetCoordinator.CLOSEST_OPTION_ID
        val gen = dxGeneration.incrementAndGet()
        val availableRegionIds = _catalogPayload.value?.regions
            ?.map { it.id }
            ?.filter { it in GlobalProbeRegions.allowedRegionIds }
            ?.takeIf { it.isNotEmpty() }
            ?: DiagnosticsInternetPresets.FIXED_REGION_IDS

        startDxAnalytics(targetKind = "internet_reference", protocol = "udp_gamelift", networkType = networkType)
        _diagnosticsState.value = _diagnosticsState.value.copy(
            isRunning = true,
            stage = if (isClosest) DiagnosticsStageLabel.SELECTING_CLOSEST_REGION else DiagnosticsStageLabel.PROBING_UDP_GAMELIFT,
            progressCompleted = 0,
            progressPlanned = DiagnosticsInternetPresets.INTERNET_PROBE_PLAN.count,
            latestPingMs = null,
            cancelledMessage = false,
            resolvedInternetRegionId = if (isClosest) null else selectedOption,
            internetReading = null
        )

        dxJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            pathWatcher.start {
                viewModelScope.launch {
                    if (dxGeneration.get() == gen && job?.isActive == true) {
                        cancelDiagnosticsSession(trackCancelled = true)
                        _diagnosticsState.value = _diagnosticsState.value.copy(
                            isRunning = false,
                            stage = DiagnosticsStageLabel.IDLE,
                            cancelledMessage = true
                        )
                    }
                }
            }

            try {
                val result = diagnosticsInternetCoordinator.probe(
                    selectedRegionOrClosest = selectedOption,
                    availableRegionIds = availableRegionIds,
                    onRegionResolved = { resolvedId ->
                        if (dxGeneration.get() == gen) {
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                stage = DiagnosticsStageLabel.PROBING_UDP_GAMELIFT,
                                resolvedInternetRegionId = resolvedId
                            )
                        }
                    },
                    onProgress = { completed, planned, latestPingMs ->
                        if (dxGeneration.get() == gen) {
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                progressCompleted = completed,
                                progressPlanned = planned,
                                latestPingMs = latestPingMs
                            )
                        }
                    }
                )
                if (dxGeneration.get() != gen) return@launch
                completeDxAnalytics(
                    protocol = result.reading.protocol.analyticsDxProtocol(),
                    outcomeStatus = result.reading.status.analyticsDxOutcome()
                )
                _diagnosticsState.value = _diagnosticsState.value.copy(
                    isRunning = false,
                    stage = DiagnosticsStageLabel.IDLE,
                    resolvedInternetRegionId = result.regionId,
                    internetReading = result.reading
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (dxGeneration.get() == gen) {
                    completeDxAnalytics("udp_gamelift", "no_response")
                    _diagnosticsState.value = _diagnosticsState.value.copy(
                        isRunning = false,
                        stage = DiagnosticsStageLabel.IDLE
                    )
                }
            } finally {
                if (dxGeneration.get() == gen) {
                    pathWatcher.stop()
                }
            }
        }
    }

    fun updateDiagnosticsServerHost(host: String) {
        _diagnosticsState.value = _diagnosticsState.value.copy(
            serverHostInput = host,
            validationError = null,
            dnsFailed = false
        )
    }

    fun updateDiagnosticsServerPort(port: String) {
        _diagnosticsState.value = _diagnosticsState.value.copy(
            serverPortInput = port,
            validationError = null
        )
    }

    fun selectDiagnosticsServerTarget(host: String, port: Int) {
        if (_diagnosticsState.value.isRunning) return
        _diagnosticsState.value = _diagnosticsState.value.copy(
            serverHostInput = host,
            serverPortInput = port.toString(),
            validationError = null,
            dnsFailed = false
        )
    }

    fun saveDiagnosticsServerTarget() {
        val current = _diagnosticsState.value
        val validation = DiagnosticsTargetValidator.validate(
            rawHost = current.serverHostInput,
            rawPort = current.serverPortInput,
            defaultPort = DiagnosticsTargetValidator.suggestedPort(current.serverHostInput)
        )
        val target = validation.target
        if (!validation.valid || target == null) {
            _diagnosticsState.value = current.copy(
                validationError = validation.error ?: DiagnosticsTargetError.INVALID_HOST
            )
            return
        }

        _diagnosticsState.value = current.copy(validationError = null)
        diagnosticsRepository.saveTarget(target)

        refreshDiagnosticsNetworkSnapshot()
        val lastEntry = diagnosticsRepository.historyForTarget(target.toTargetKey()).firstOrNull()
        val protocol = lastEntry?.protocol?.analyticsDxProtocol() ?: "none"
        val networkType = analyticsNetworkType(_liveRadioTelemetry.value)
        productAnalytics.track(
            ProductAnalyticsEvent.DxTargetSaved(
                targetKind = target.kind.analyticsDxTargetKind(),
                protocol = protocol,
                networkType = networkType
            )
        )
    }

    fun removeDiagnosticsSavedTarget(targetKey: String) {
        diagnosticsRepository.removeTarget(targetKey)
    }

    fun clearDiagnosticsHistory() {
        diagnosticsRepository.clearHistory()
    }

    fun startServerDiagnostics() {
        val current = _diagnosticsState.value
        val validation = DiagnosticsTargetValidator.validate(
            rawHost = current.serverHostInput,
            rawPort = current.serverPortInput,
            defaultPort = DiagnosticsTargetValidator.suggestedPort(current.serverHostInput)
        )
        val target = validation.target
        if (!validation.valid || target == null) {
            _diagnosticsState.value = current.copy(
                validationError = validation.error ?: DiagnosticsTargetError.INVALID_HOST,
                dnsFailed = false
            )
            return
        }

        cancelActiveSession()
        cancelDiagnosticsSession(trackCancelled = false)
        refreshDiagnosticsNetworkSnapshot()

        val radio = _liveRadioTelemetry.value
        val networkType = analyticsNetworkType(radio)
        val targetKind = target.kind.analyticsDxTargetKind()
        val gen = dxGeneration.incrementAndGet()

        startDxAnalytics(targetKind = targetKind, protocol = "udp_steam_a2s", networkType = networkType)
        _diagnosticsState.value = _diagnosticsState.value.copy(
            serverHostInput = target.host,
            serverPortInput = target.port.toString(),
            validationError = null,
            dnsFailed = false,
            cancelledMessage = false,
            isRunning = true,
            stage = DiagnosticsStageLabel.RESOLVING_ADDRESS,
            progressCompleted = 0,
            progressPlanned = 20,
            latestPingMs = null,
            resolvedIps = emptyList(),
            usedIp = null,
            serverReading = null
        )

        dxJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            pathWatcher.start {
                viewModelScope.launch {
                    if (dxGeneration.get() == gen && job?.isActive == true) {
                        cancelDiagnosticsSession(trackCancelled = true)
                        _diagnosticsState.value = _diagnosticsState.value.copy(
                            isRunning = false,
                            stage = DiagnosticsStageLabel.IDLE,
                            cancelledMessage = true
                        )
                    }
                }
            }

            try {
                val resolvedIps = diagnosticsProber.resolveTargetAddresses(target)
                if (dxGeneration.get() != gen) return@launch
                if (resolvedIps.isEmpty()) {
                    completeDxAnalytics(protocol = "none", outcomeStatus = "dns_failed")
                    _diagnosticsState.value = _diagnosticsState.value.copy(
                        isRunning = false,
                        stage = DiagnosticsStageLabel.IDLE,
                        dnsFailed = true,
                        resolvedIps = emptyList(),
                        usedIp = null
                    )
                    return@launch
                }

                _diagnosticsState.value = _diagnosticsState.value.copy(
                    resolvedIps = resolvedIps,
                    stage = DiagnosticsStageLabel.PROBING_UDP_STEAM_A2S
                )

                val probeResult = diagnosticsProber.probeCustomServer(
                    target = target,
                    resolvedIps = resolvedIps,
                    onStage = { stage ->
                        if (dxGeneration.get() == gen) {
                            val uiStage = when (stage) {
                                Stage.UDP_STEAM_A2S -> DiagnosticsStageLabel.PROBING_UDP_STEAM_A2S
                                Stage.TCP_FALLBACK -> DiagnosticsStageLabel.FALLBACK_TCP_CONNECT
                            }
                            activeDxAnalytics = activeDxAnalytics?.copy(
                                protocol = if (stage == Stage.TCP_FALLBACK) "tcp_connect" else "udp_steam_a2s"
                            )
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                stage = uiStage,
                                progressCompleted = 0,
                                progressPlanned = 20
                            )
                        }
                    },
                    onProgress = { completed, planned, latestPingMs ->
                        if (dxGeneration.get() == gen) {
                            _diagnosticsState.value = _diagnosticsState.value.copy(
                                progressCompleted = completed,
                                progressPlanned = planned,
                                latestPingMs = latestPingMs
                            )
                        }
                    }
                )
                if (dxGeneration.get() != gen) return@launch

                diagnosticsRepository.recordResult(
                    target = target,
                    reading = probeResult.reading,
                    usedIp = probeResult.usedIp?.address,
                    resolvedIps = probeResult.resolvedIps.map { it.address },
                    networkType = networkType
                )
                completeDxAnalytics(
                    protocol = probeResult.reading.protocol.analyticsDxProtocol(),
                    outcomeStatus = probeResult.reading.status.analyticsDxOutcome()
                )
                _diagnosticsState.value = _diagnosticsState.value.copy(
                    isRunning = false,
                    stage = DiagnosticsStageLabel.IDLE,
                    resolvedIps = probeResult.resolvedIps,
                    usedIp = probeResult.usedIp,
                    serverReading = probeResult.reading
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                if (dxGeneration.get() == gen) {
                    completeDxAnalytics(
                        protocol = activeDxAnalytics?.protocol ?: "none",
                        outcomeStatus = "no_response"
                    )
                    _diagnosticsState.value = _diagnosticsState.value.copy(
                        isRunning = false,
                        stage = DiagnosticsStageLabel.IDLE
                    )
                }
            } finally {
                if (dxGeneration.get() == gen) {
                    pathWatcher.stop()
                }
            }
        }
    }

    fun diagnosticsRegionName(regionId: String): String = when (regionId) {
        "sa-east-1" -> com.lagcheck.domain.presentation.UiStrings.translate("São Paulo", readinessLanguage())
        "us-east-1" -> com.lagcheck.domain.presentation.UiStrings.translate("Virgínia", readinessLanguage())
        "eu-central-1" -> com.lagcheck.domain.presentation.UiStrings.translate("Frankfurt", readinessLanguage())
        "ap-northeast-1" -> com.lagcheck.domain.presentation.UiStrings.translate("Tóquio", readinessLanguage())
        else -> routeRegionName(regionId)
    }

    private fun refreshDiagnosticsNetworkSnapshot() {
        refreshRadioTelemetry()
        val radio = _liveRadioTelemetry.value
        val vpnActive = isVpnActiveNow()
        _diagnosticsState.value = _diagnosticsState.value.copy(
            transportType = radio?.transportType ?: RadioTelemetrySnapshot.TransportType.OTHER,
            isVpnActive = vpnActive,
            gatewayAddress = radio?.gatewayAddress
        )
    }

    private fun isVpnActiveNow(): Boolean {
        val cm = getApplication<Application>().getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)
    }

    private fun cancelDiagnosticsSession(trackCancelled: Boolean) {
        dxGeneration.incrementAndGet()
        dxJob?.cancel()
        dxJob = null
        pathWatcher.stop()
        if (trackCancelled) {
            completeDxAnalytics(
                protocol = activeDxAnalytics?.protocol ?: "none",
                outcomeStatus = "cancelled"
            )
        } else {
            activeDxAnalytics = null
        }
    }

    private fun startDxAnalytics(targetKind: String, protocol: String, networkType: String) {
        activeDxAnalytics = ActiveDxAnalytics(targetKind = targetKind, protocol = protocol, networkType = networkType)
        productAnalytics.track(
            ProductAnalyticsEvent.DxCheckStarted(
                targetKind = targetKind,
                protocol = protocol,
                networkType = networkType
            )
        )
    }

    private fun completeDxAnalytics(protocol: String, outcomeStatus: String) {
        val active = activeDxAnalytics ?: return
        activeDxAnalytics = null
        productAnalytics.track(
            ProductAnalyticsEvent.DxCheckCompleted(
                targetKind = active.targetKind,
                protocol = protocol,
                networkType = active.networkType,
                outcomeStatus = outcomeStatus
            )
        )
    }

    private fun DiagnosticsHostKind.analyticsDxTargetKind(): String = when (this) {
        DiagnosticsHostKind.IPV4 -> "custom_ipv4"
        DiagnosticsHostKind.IPV6 -> "custom_ipv6"
        DiagnosticsHostKind.HOSTNAME -> "custom_hostname"
    }

    private fun DiagnosticsProtocol.analyticsDxProtocol(): String = when (this) {
        DiagnosticsProtocol.UDP_GAMELIFT -> "udp_gamelift"
        DiagnosticsProtocol.UDP_STEAM_A2S -> "udp_steam_a2s"
        DiagnosticsProtocol.UDP_DNS_LOCAL -> "udp_dns_local"
        DiagnosticsProtocol.TCP_CONNECT -> "tcp_connect"
    }

    private fun DiagnosticsReadingStatus.analyticsDxOutcome(): String = when (this) {
        DiagnosticsReadingStatus.COMPLETED -> "completed"
        DiagnosticsReadingStatus.INSUFFICIENT_SAMPLES -> "insufficient_samples"
        DiagnosticsReadingStatus.NO_RESPONSE -> "no_response"
        DiagnosticsReadingStatus.UNOBSERVABLE -> "unobservable"
    }

    // endregion

    fun openLatestResult() {
        val check = latestCheck.value ?: return
        productAnalytics.track(
            ProductAnalyticsEvent.HistoryCheckOpened(
                check.gameId,
                analyticsPlatform(check.platform),
                check.verdict.name.lowercase()
            )
        )
        _currentScreen.value = Screen.HistoryDetails(check, fromHome = true)
    }

    fun openCheckDetails(check: CheckHistoryItem) {
        productAnalytics.track(
            ProductAnalyticsEvent.HistoryCheckOpened(
                check.gameId,
                analyticsPlatform(check.platform),
                check.verdict.name.lowercase()
            )
        )
        _currentScreen.value = Screen.HistoryDetails(check)
    }

    private companion object { const val SEARCH_DEBOUNCE_MILLIS = 350L }
}
