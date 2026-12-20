package com.lagcheck.enginehost

import com.lagcheck.desktop.library.artwork.ArtworkDiskCache
import com.lagcheck.desktop.library.artwork.ArtworkFetcher
import com.lagcheck.desktop.library.artwork.ArtworkResult
import com.lagcheck.desktop.library.artwork.ArtworkType
import com.lagcheck.desktop.library.artwork.EpicCatalogSource
import com.lagcheck.desktop.library.artwork.GameArtworkResolver
import com.lagcheck.desktop.library.artwork.SteamCdnSource
import com.lagcheck.desktop.library.artwork.SteamLibraryCacheSource
import com.lagcheck.desktop.library.artwork.StoreCatalogArtSource
import com.lagcheck.desktop.library.artwork.XboxPackageArtSource
import com.lagcheck.desktop.library.info.GameInfoService
import com.lagcheck.desktop.library.info.InfoFetcher
import com.lagcheck.desktop.library.launcher.GameLaunchResult
import com.lagcheck.desktop.library.model.GameInfo
import com.lagcheck.desktop.library.model.GameNetworkSupport
import com.lagcheck.desktop.library.model.GamePlatform
import com.lagcheck.desktop.library.model.PcGame
import com.lagcheck.desktop.library.network.NetworkSupportResolver
import com.lagcheck.desktop.library.repository.LibraryRepository
import com.lagcheck.desktop.library.repository.LibraryStore
import com.lagcheck.desktop.library.scanner.EpicScanner
import com.lagcheck.desktop.library.scanner.GameScreenshot
import com.lagcheck.desktop.library.scanner.LibraryScanner
import com.lagcheck.desktop.library.scanner.SteamScanner
import com.lagcheck.desktop.library.scanner.SteamScreenshots
import com.lagcheck.desktop.library.scanner.StoreCatalog
import com.lagcheck.desktop.library.scanner.XboxScanner
import com.lagcheck.domain.presentation.ReadinessLanguage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

internal sealed interface LibraryAction {
    data object Done : LibraryAction
    data object NotFound : LibraryAction
}

internal sealed interface LaunchAction {
    data class Done(val started: Boolean, val message: String) : LaunchAction
    data object NotFound : LaunchAction
}

internal sealed interface ArtworkAction {
    data class Done(val coverPath: String?, val heroPath: String?, val logoPath: String? = null) : ArtworkAction
    data object NotFound : ArtworkAction
}

internal data class ArtworkPaths(val cover: String?, val hero: String?, val logo: String? = null)

internal class LibraryBridge(
    dataDir: Path,
    private val catalog: CatalogBridge,
    private val catalogArtwork: CatalogArtworkCache,
    artworkEnabled: () -> Boolean,
    artworkFetcher: ArtworkFetcher,
    infoFetcher: InfoFetcher,
    scannersOverride: List<LibraryScanner>?,
    ioDispatcher: CoroutineDispatcher,
    private val manualRegionId: () -> String? = { null },
    private val rememberedRegion: (String) -> String? = { null },
    private val languageProvider: () -> String = { "pt-BR" },
) {
    private val scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    private val storeCatalog = StoreCatalog(dataDir.resolve("store-catalog.json").toFile(), enabled = artworkEnabled)
    private val epicSource = EpicCatalogSource()
    private val infoService = GameInfoService(
        cacheDir = dataDir.resolve("info-cache").toFile(),
        enabled = artworkEnabled,
        epic = epicSource,
        store = storeCatalog,
        fetcher = infoFetcher,
    )
    private val steamRoot: File? by lazy { runCatching { SteamScanner().detectSteamRoot() }.getOrNull() }
    private val artworkResolver = GameArtworkResolver(
        localSources = listOf(SteamLibraryCacheSource { steamRoot }, XboxPackageArtSource()),
        remoteSources = listOf(SteamCdnSource(), epicSource, StoreCatalogArtSource(storeCatalog)),
        cache = ArtworkDiskCache(dataDir.resolve("artwork-cache")),
        fetcher = artworkFetcher,
        remoteEnabled = artworkEnabled,
        ioDispatcher = ioDispatcher,
    )
    private val networkResolver = NetworkSupportResolver(
        catalog = { catalog.catalogGames() },
        regionLabel = { gameId ->
            catalog.decidedRegionLabel(
                gameId = gameId,
                manualRegionId = manualRegionId(),
                rememberedRegionId = rememberedRegion(gameId),
                language = languageProvider(),
            )
        },
    )
    private val repository = LibraryRepository(
        scope = scope,
        scanners = scannersOverride ?: listOf(SteamScanner(), EpicScanner(), XboxScanner(store = storeCatalog)),
        store = LibraryStore(dataDir.resolve("library-state.properties")),
        networkResolver = networkResolver,
        kindSource = infoService,
        ioDispatcher = ioDispatcher,
        autoScan = false,
    )
    private val artwork = ConcurrentHashMap<String, ArtworkPaths>()
    private val info = ConcurrentHashMap<String, GameInfo>()
    private val steamScreenshots = SteamScreenshots(steamRoot = { steamRoot })

    fun rescan(): Job = repository.rescan()
    fun reclassify() = repository.refreshNetworkSupport()
    fun close() {
        artworkResolver.close()
        scope.cancel()
    }

    fun setFavorite(id: String, favorite: Boolean): LibraryAction {
        val game = find(id) ?: return LibraryAction.NotFound
        if (game.isFavorite != favorite) repository.toggleFavorite(game)
        return LibraryAction.Done
    }

    fun select(id: String): LibraryAction {
        val game = find(id) ?: return LibraryAction.NotFound
        repository.selectGame(game)
        return LibraryAction.Done
    }

    fun launch(id: String): LaunchAction {
        val game = find(id) ?: return LaunchAction.NotFound
        return when (val result = repository.launch(game)) {
            is GameLaunchResult.Success -> LaunchAction.Done(true, result.message)
            is GameLaunchResult.Failure -> LaunchAction.Done(false, result.reason)
        }
    }

    fun hasGame(id: String): Boolean = find(id) != null

    fun installedCatalogIds(): Set<String> =
        repository.games.mapNotNull { it.diagnosticGameId() }.toSet()

    /** Respeita a preferência existente de download e devolve apenas caminhos locais do cache. */
    suspend fun refreshArtwork(id: String): ArtworkAction {
        val game = find(id) ?: return ArtworkAction.NotFound
        artworkResolver.refresh(game)
        return resolveArtwork(game)
    }

    /** Cache e fontes do launcher primeiro; acesso remoto só ocorre se a preferência existente autorizar. */
    suspend fun resolveArtwork(id: String): ArtworkAction {
        val game = find(id) ?: return ArtworkAction.NotFound
        return resolveArtwork(game)
    }

    private suspend fun resolveArtwork(game: PcGame): ArtworkAction {
        val cover = artworkResolver.resolve(game, ArtworkType.COVER).pathOrNull()
        val hero = artworkResolver.resolve(game, ArtworkType.HERO).pathOrNull()
        val logo = artworkResolver.resolve(game, ArtworkType.LOGO).pathOrNull()
        artwork[game.id] = ArtworkPaths(cover, hero, logo)
        // Informações de catálogo vão junto: mesma tela, mesma regra de rede, e a falha nunca derruba a arte.
        runCatching { infoService.resolve(game) }.getOrNull()?.let {
            info[game.id] = it
            repository.refreshNetworkSupport()
        }
        return ArtworkAction.Done(cover, hero, logo)
    }

    fun snapshot(version: ProtocolVersion = ProtocolVersion.V1, language: String = "pt-BR"): JsonObject {
        val catalogState = catalog.current()
        val readinessLang = toReadinessLanguage(language)
        return buildJsonObject {
            put("isScanning", repository.isScanning)
            put("hasScanned", repository.hasScanned)
            repository.selectedGame?.id?.let { put("heroGameId", it); put("selectedGameId", it) }
            put("games", buildJsonArray {
                repository.games.forEach { game ->
                    val cachedInfo = info[game.id] ?: infoService.cachedInfo(game)
                    val shots = screenshotsOf(game)
                    if (version == ProtocolVersion.V1) {
                        add(
                            game.toJsonV1(
                                artwork = artwork[game.id],
                                info = cachedInfo,
                                screenshots = shots,
                                catalogState = catalogState,
                                catalog = catalog,
                                language = language,
                                readinessLang = readinessLang,
                                manualRegionId = manualRegionId(),
                                rememberedRegion = rememberedRegion,
                            )
                        )
                    } else {
                        add(
                            game.toJsonV2(
                                artwork = artwork[game.id],
                                info = cachedInfo,
                                screenshots = shots,
                                catalogState = catalogState,
                                catalog = catalog,
                                catalogArtwork = catalogArtwork,
                                language = language,
                                readinessLang = readinessLang,
                                manualRegionId = manualRegionId(),
                                rememberedRegion = rememberedRegion,
                            )
                        )
                    }
                }
            })
        }
    }

    private fun screenshotsOf(game: PcGame): List<GameScreenshot> {
        if (game.platform != GamePlatform.STEAM) return emptyList()
        val appId = game.id.removePrefix("steam_").takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: return emptyList()
        return runCatching { steamScreenshots.forApp(appId) }.getOrDefault(emptyList())
    }

    private fun find(id: String): PcGame? = repository.games.firstOrNull { it.id == id || id in it.alsoIds }
}

private fun PcGame.toJsonV1(
    artwork: ArtworkPaths?,
    info: GameInfo? = null,
    screenshots: List<GameScreenshot> = emptyList(),
    catalogState: CatalogBridge.CatalogState?,
    catalog: CatalogBridge,
    language: String,
    readinessLang: ReadinessLanguage,
    manualRegionId: String?,
    rememberedRegion: (String) -> String?,
): JsonObject = buildJsonObject {
    putCommonFields(this@toJsonV1, artwork, info, screenshots)
    (artwork?.cover ?: localArtworkRes)?.let { put("coverArtworkPath", it) }
    (artwork?.hero ?: localArtworkRes)?.let { put("heroArtworkPath", it) }
    artwork?.logo?.let { put("logoArtworkPath", it) }
    put("networkKind", networkSupport.kind())
    put(
        "networkLabel",
        networkSupport.localizedLabel(
            catalogId = diagnosticGameId(),
            catalog = catalog,
            catalogState = catalogState,
            language = language,
            readinessLang = readinessLang,
            manualRegionId = manualRegionId,
            rememberedRegion = rememberedRegion,
            matchMeasuredV1 = true,
        )
    )
}

private fun PcGame.toJsonV2(
    artwork: ArtworkPaths?,
    info: GameInfo? = null,
    screenshots: List<GameScreenshot> = emptyList(),
    catalogState: CatalogBridge.CatalogState?,
    catalog: CatalogBridge,
    catalogArtwork: CatalogArtworkCache,
    language: String,
    readinessLang: ReadinessLanguage,
    manualRegionId: String?,
    rememberedRegion: (String) -> String?,
): JsonObject = buildJsonObject {
    putCommonFields(this@toJsonV2, artwork, info, screenshots)
    val catalogId = diagnosticGameId()
    val catalogGame = catalogId?.let { catalogState?.gamesById?.get(it) }
    val igdbCover = catalogGame?.let { catalogArtwork.cachedCoverPath(it.id, it.coverUrl) }
    val igdbWide = catalogGame?.let { catalogArtwork.cachedWidePath(it.id, it.wideUrl) }

    val coverPath = igdbCover ?: artwork?.cover ?: localArtworkRes
    val heroPath = igdbWide ?: artwork?.hero ?: localArtworkRes
    coverPath?.let { put("coverArtworkPath", it) }
    heroPath?.let { put("heroArtworkPath", it) }
    artwork?.logo?.let { put("logoArtworkPath", it) }
    if (igdbCover != null || igdbWide != null) {
        put("coverCredit", "IGDB")
    }

    put("networkKind", networkSupport.kind())
    put(
        "networkLabel",
        networkSupport.localizedLabel(
            catalogId = catalogId,
            catalog = catalog,
            catalogState = catalogState,
            language = language,
            readinessLang = readinessLang,
            manualRegionId = manualRegionId,
            rememberedRegion = rememberedRegion,
            matchMeasuredV1 = false,
        )
    )
    put("supportCase", networkSupport.supportCase())
    val isEstimate = catalogGame != null && !catalogGame.platformKeys.any { it.equals("pc", ignoreCase = true) }
    put("isEstimate", isEstimate)
}

private fun kotlinx.serialization.json.JsonObjectBuilder.putCommonFields(
    game: PcGame,
    artwork: ArtworkPaths?,
    info: GameInfo?,
    screenshots: List<GameScreenshot>,
) {
    put("id", game.id)
    put("title", game.title)
    put("platform", game.platform.name.lowercase())
    put("isInstalled", game.isInstalled)
    put("isFavorite", game.isFavorite)
    put("isLaunchable", !game.launchUri.isNullOrBlank() || !game.executablePath.isNullOrBlank())
    if (game.playTimeMinutes > 0L) put("playTimeMinutes", game.playTimeMinutes)
    game.sizeOnDiskBytes?.let { put("sizeOnDiskBytes", it) }
    put("updateState", game.updateState.wireValue)
    game.downloadBytesCompleted?.let { put("downloadBytesCompleted", it) }
    game.downloadBytesTotal?.let { put("downloadBytesTotal", it) }
    game.lastPlayedEpochMs?.let { put("lastPlayedEpochMs", it) }
    game.lastLaunchedEpochMs?.let { put("lastLaunchedEpochMs", it) }
    game.installedAtEpochMs?.let { put("installedAtEpochMs", it) }
    game.diagnosticGameId()?.let { put("diagnosticGameId", it) }
    put("tags", buildJsonArray { game.tags.forEach { add(JsonPrimitive(it)) } })
    (info?.description ?: game.description)?.let { put("description", it) }
    info?.takeUnless { it.isEmpty }?.let { details ->
        put("info", buildJsonObject {
            details.description?.let { put("description", it) }
            details.developer?.let { put("developer", it) }
            details.publisher?.let { put("publisher", it) }
            details.releaseDate?.let { put("releaseDate", it) }
            put("genres", buildJsonArray { details.genres.forEach { add(JsonPrimitive(it)) } })
            put("modes", buildJsonArray { details.modes.forEach { add(JsonPrimitive(it)) } })
            details.controllerSupport?.let { put("controllerSupport", it) }
            details.metacriticScore?.let { put("metacriticScore", it) }
            details.recommendationsTotal?.let { put("recommendationsTotal", it) }
            if (details.hasCloudSaves) put("hasCloudSaves", true)
            details.antiCheat?.let { put("antiCheat", it) }
            details.hasPtBr?.let { put("hasPtBr", it) }
            details.pcMinimumRequirements?.let { put("pcMinimumRequirements", it) }
            if (details.storeScreenshots.isNotEmpty()) {
                put("storeScreenshots", buildJsonArray { details.storeScreenshots.forEach { add(JsonPrimitive(it)) } })
            }
        })
    }
    put("alsoIds", buildJsonArray { game.alsoIds.forEach { add(JsonPrimitive(it)) } })
    if (screenshots.isNotEmpty()) {
        put("screenshots", buildJsonArray {
            screenshots.forEach { shot ->
                add(buildJsonObject {
                    put("path", shot.path)
                    shot.thumbnailPath?.let { put("thumbnailPath", it) }
                    shot.createdEpochMs?.let { put("createdEpochMs", it) }
                    shot.width?.let { put("width", it) }
                    shot.height?.let { put("height", it) }
                })
            }
        })
    }
}

/** O identificador da loja nunca entra no motor: só o catálogo homologado pode contextualizar o Check. */
internal fun PcGame.diagnosticGameId(): String? =
    (networkSupport as? GameNetworkSupport.LagcheckSupported)?.catalogId?.takeIf { it.isNotBlank() }

private fun GameNetworkSupport.kind() = when (this) {
    is GameNetworkSupport.LagcheckSupported -> "lagcheckSupported"
    is GameNetworkSupport.GeneralConnectionOnly -> "generalConnectionOnly"
    is GameNetworkSupport.OfflineSingleplayer -> "offlineSingleplayer"
}

private fun GameNetworkSupport.supportCase() = when (this) {
    is GameNetworkSupport.LagcheckSupported -> "catalog"
    is GameNetworkSupport.GeneralConnectionOnly -> "general"
    is GameNetworkSupport.OfflineSingleplayer -> "solo"
}

private fun GameNetworkSupport.localizedLabel(
    catalogId: String?,
    catalog: CatalogBridge,
    catalogState: CatalogBridge.CatalogState?,
    language: String,
    readinessLang: ReadinessLanguage,
    manualRegionId: String?,
    rememberedRegion: (String) -> String?,
    matchMeasuredV1: Boolean,
): String = when (this) {
    is GameNetworkSupport.LagcheckSupported -> {
        val label = catalogId?.let { id ->
            val decidedId = catalog.decidedRegionId(
                gameId = id,
                manualRegionId = manualRegionId,
                rememberedRegionId = rememberedRegion(id),
                state = catalogState,
            )
            val effectiveId = if (matchMeasuredV1) {
                decidedId?.takeIf { it == catalog.representativeRegionId(id, catalogState) }
            } else {
                decidedId
            }
            effectiveId?.let { catalog.regionLabelForId(it, language, catalogState) }
        }
        label ?: when (readinessLang) {
            ReadinessLanguage.PT_BR -> "Medição disponível"
            ReadinessLanguage.EN -> "Test available"
            ReadinessLanguage.ES -> "Medición disponible"
        }
    }
    is GameNetworkSupport.GeneralConnectionOnly -> when (readinessLang) {
        ReadinessLanguage.PT_BR -> "Só conexão geral"
        ReadinessLanguage.EN -> "General connection only"
        ReadinessLanguage.ES -> "Solo conexión general"
    }
    is GameNetworkSupport.OfflineSingleplayer -> when (readinessLang) {
        ReadinessLanguage.PT_BR -> "Jogo solo, sem servidor para medir"
        ReadinessLanguage.EN -> "Solo game, no server to measure"
        ReadinessLanguage.ES -> "Juego individual, sin servidor para medir"
    }
}

private fun ArtworkResult.pathOrNull(): String? = (this as? ArtworkResult.Available)?.path?.toAbsolutePath()?.toString()
