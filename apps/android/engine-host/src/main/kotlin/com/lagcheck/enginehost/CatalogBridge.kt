package com.lagcheck.enginehost

import com.lagcheck.catalog.CatalogPayload
import com.lagcheck.catalog.CatalogRegion
import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.catalog.HttpUrlConnectionRemoteCatalogTransport
import com.lagcheck.catalog.LagcheckCatalogMapping
import com.lagcheck.catalog.RemoteCatalogClient
import com.lagcheck.catalog.RemoteCatalogTransport
import com.lagcheck.desktop.library.network.CatalogGame
import com.lagcheck.desktop.library.network.TitleKey
import com.lagcheck.domain.catalog.CatalogCacheV2
import com.lagcheck.domain.catalog.CatalogGameV2
import com.lagcheck.domain.catalog.RegionArea
import com.lagcheck.domain.catalog.RemoteCatalogV2
import com.lagcheck.domain.catalog.RemoteRegionRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/**
 * Mantém o catálogo remoto completo (`/v2/catalog`, Decisões 177 e 193) em cache local (`catalog-v2.json`)
 * sem travar o laço de comandos e reclassifica a biblioteca quando o catálogo chega ou muda.
 */
internal class CatalogBridge(
    cacheFile: File,
    baseUrl: String = RemoteCatalogClient.DEFAULT_URL,
    transport: RemoteCatalogTransport = HttpUrlConnectionRemoteCatalogTransport(),
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
    private val firstLoadTimeoutMs: Long = 15_000L,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val scope: CoroutineScope,
    private val onCatalogChanged: () -> Unit = {},
) {
    data class CatalogState(
        val cache: CatalogCacheV2,
        val payload: CatalogPayload,
        val gamesById: Map<String, CatalogGameV2>,
        val regionsById: Map<String, CatalogRegion>,
    ) {
        val signature: List<CatalogGameV2> get() = cache.page.games
    }

    sealed interface RefreshOutcome {
        data class Fresh(val state: CatalogState) : RefreshOutcome
        data class Updated(val state: CatalogState) : RefreshOutcome
        data class Failed(val existing: CatalogState?, val message: String) : RefreshOutcome
    }

    data class SearchOutcome(
        val total: Int,
        val fromServer: Boolean,
        val games: List<JsonObject>,
    )

    private val client = RemoteCatalogClient.fullCatalog(
        cacheFile = cacheFile,
        baseUrl = baseUrl,
        transport = transport,
        nowSeconds = nowSeconds,
    )
    private val refreshLock = Any()
    private val stateLock = Any()

    @Volatile private var currentState: CatalogState? = null
    @Volatile private var lastRefreshError: String? = null
    private var inFlightRefresh: Deferred<RefreshOutcome>? = null

    init {
        val initial = client.cached()?.takeIf { it.page.nextCursor == null }
        if (initial != null) {
            runCatching { buildState(initial) }.getOrNull()?.let { currentState = it }
        }
    }

    fun current(): CatalogState? = currentState

    fun startBackgroundRefresh() {
        launchRefresh(force = false)
    }

    suspend fun currentOrAwait(timeoutMs: Long = firstLoadTimeoutMs): CatalogState? {
        currentState?.let { return it }
        val refresh = launchRefresh(force = false)
        withTimeoutOrNull(timeoutMs) { refresh.await() }
        return currentState
    }

    suspend fun refreshNow(force: Boolean): RefreshOutcome =
        launchRefresh(force = force).await()

    fun catalogGames(): List<CatalogGame> =
        currentState?.cache?.page?.games?.map { CatalogGame(it.id, it.name) }.orEmpty()

    /**
     * A região que o teste de hoje realmente mede (a rota de referência do mapeamento). Enquanto a escolha de servidor
     * não existe no Windows (etapa 2), anunciar a região oficial do jogo seria dizer que mediu onde não mediu.
     */
    fun representativeRegionId(gameId: String, state: CatalogState? = currentState): String? {
        val s = state ?: return null
        if (gameId !in s.gamesById) return null
        return s.payload.games.firstOrNull { it.id == gameId }?.contexts?.firstOrNull()?.routes?.firstOrNull()?.regionId
    }

    fun regionLabel(gameId: String, language: String = "pt-BR", state: CatalogState? = currentState): String? {
        val s = state ?: return null
        val regionId = representativeRegionId(gameId, s) ?: return null
        return regionLabelForId(regionId, language, s)
    }

    /**
     * Devolve o ID da região que será medida sem ambiguidade para [gameId], seguindo a precedência de
     * [RemoteRegionRule]: região manual nos Ajustes -> região confirmada única -> escolha lembrada (exceto "suggested").
     * Quando houver várias candidatas ou necessidade de escolha, devolve `null`.
     */
    fun decidedRegionId(
        gameId: String,
        manualRegionId: String?,
        rememberedRegionId: String?,
        state: CatalogState? = currentState,
    ): String? {
        val s = state ?: return null
        val game = s.gamesById[gameId] ?: return null
        manualRegionId?.trim()?.takeIf { it in s.regionsById }?.let { return it }
        val validConfirmed = game.confirmedRegions.filter { it in s.regionsById }.distinct()
        if (validConfirmed.size == 1) return validConfirmed.single()
        if (validConfirmed.size > 1) return null
        rememberedRegionId?.trim()
            ?.takeIf { it != RemoteRegionRule.SUGGESTED && it in s.regionsById }
            ?.let { return it }
        return null
    }

    fun decidedRegionLabel(
        gameId: String,
        manualRegionId: String?,
        rememberedRegionId: String?,
        language: String = "pt-BR",
        state: CatalogState? = currentState,
    ): String? {
        val s = state ?: return null
        val regionId = decidedRegionId(gameId, manualRegionId, rememberedRegionId, s) ?: return null
        return regionLabelForId(regionId, language, s)
    }

    fun regionLabelForId(regionId: String, language: String = "pt-BR", state: CatalogState? = currentState): String =
        state?.regionsById?.get(regionId)?.label?.get(language)
            ?: GlobalProbeRegions.label(regionId, language)

    fun snapshotV2Json(
        requestId: String?,
        offset: Int,
        limit: Int,
        language: String,
        artworkCache: CatalogArtworkCache,
        forceStale: Boolean = false,
    ): JsonObject {
        val state = currentState
        if (state == null) {
            return HostJson.message("catalog.snapshot", requestId) {
                put("status", "missing")
                put("totalGames", 0)
                put("offset", offset)
                put("games", buildJsonArray { })
                put("regions", buildJsonArray { })
                lastRefreshError?.let { put("errorMessage", it) }
            }
        }
        val age = (nowSeconds() - state.cache.fetchedAt).coerceAtLeast(0L)
        val isExpired = age >= RemoteCatalogV2.REFRESH_SECONDS
        val status = if (forceStale || isExpired || lastRefreshError != null) "stale" else "ready"
        val allGames = state.cache.page.games
        val paged = if (offset >= allGames.size) emptyList() else allGames.drop(offset).take(limit)
        return HostJson.message("catalog.snapshot", requestId) {
            put("status", status)
            put("revision", state.cache.page.revision)
            put("fetchedAtEpochMs", state.cache.fetchedAt * 1000L)
            put("ageSeconds", age)
            put("totalGames", allGames.size)
            put("offset", offset)
            put("games", buildJsonArray { paged.forEach { add(gameJsonV2(it, artworkCache)) } })
            put("regions", regionsJsonV2(state, language))
            if (status == "stale") {
                lastRefreshError?.let { put("errorMessage", it) }
            }
        }
    }

    suspend fun searchV2(
        query: String,
        platformKey: String?,
        onlyInstalled: Boolean,
        sort: String,
        offset: Int,
        limit: Int,
        installedCatalogIds: Set<String>,
        lastTestedByGameId: Map<String, Long>,
        artworkCache: CatalogArtworkCache,
    ): SearchOutcome? {
        var state = currentOrAwait() ?: return null
        val trimmed = query.trim()
        var fromServer = false
        val localPre = filterGames(state.cache.page.games, trimmed, platformKey, onlyInstalled, installedCatalogIds)
        if (!onlyInstalled && trimmed.length >= 2 && (state.cache.page.nextCursor != null || localPre.isEmpty())) {
            val serverUpdated = withContext(ioDispatcher) { client.search(trimmed) }
            if (serverUpdated != null) {
                val nextState = buildState(serverUpdated)
                var changed = false
                synchronized(stateLock) {
                    val previous = currentState
                    currentState = nextState
                    changed = previous == null || previous.signature != nextState.signature
                }
                state = nextState
                fromServer = true
                if (changed) onCatalogChanged()
            }
        }
        val matched = filterGames(state.cache.page.games, trimmed, platformKey, onlyInstalled, installedCatalogIds)
        val sorted = when (sort) {
            "za" -> matched.sortedWith(compareByDescending<CatalogGameV2> { it.name.lowercase() }.thenBy { it.id })
            "last_tested" -> matched.sortedWith(
                compareByDescending<CatalogGameV2> { lastTestedByGameId[it.id] ?: Long.MIN_VALUE }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.id }
            )
            else -> matched.sortedWith(compareBy<CatalogGameV2> { it.name.lowercase() }.thenBy { it.id })
        }
        val paged = if (offset >= sorted.size) emptyList() else sorted.drop(offset).take(limit)
        return SearchOutcome(
            total = sorted.size,
            fromServer = fromServer,
            games = paged.map { gameJsonV2(it, artworkCache) },
        )
    }

    fun gameJsonV2(game: CatalogGameV2, artworkCache: CatalogArtworkCache): JsonObject = buildJsonObject {
        put("id", game.id)
        put("igdbId", game.igdbId)
        put("name", game.name)
        put("category", game.category)
        put("platformKeys", buildJsonArray { game.platformKeys.forEach { add(JsonPrimitive(it)) } })
        artworkCache.cachedCoverPath(game.id, game.coverUrl)?.let { put("coverPath", it) }
        artworkCache.cachedWidePath(game.id, game.wideUrl)?.let { put("widePath", it) }
        put("coverCredit", "IGDB")
        put("confirmedRegions", buildJsonArray { game.confirmedRegions.forEach { add(JsonPrimitive(it)) } })
        put("suggestedRegions", buildJsonArray { game.suggestedRegions.forEach { add(JsonPrimitive(it)) } })
        put("manualRegion", game.manualRegion)
        put("isPcNative", game.platformKeys.any { it.equals("pc", ignoreCase = true) })
    }

    fun regionsJsonV2(state: CatalogState, language: String): JsonArray = buildJsonArray {
        state.payload.regions.forEach { region ->
            val coords = RegionArea.coordinatesOf(region.id)
            add(buildJsonObject {
                put("id", region.id)
                put("area", RegionArea.of(region.id))
                put("label", regionLabelForId(region.id, language, state))
                coords?.let { (lat, lon) ->
                    put("lat", lat)
                    put("lon", lon)
                }
            })
        }
    }

    private fun filterGames(
        games: List<CatalogGameV2>,
        query: String,
        platformKey: String?,
        onlyInstalled: Boolean,
        installedCatalogIds: Set<String>,
    ): List<CatalogGameV2> {
        val normalizedQuery = TitleKey.of(query)
        return games.filter { game ->
            val matchesQuery = query.isEmpty() ||
                game.name.contains(query, ignoreCase = true) ||
                game.id.contains(query, ignoreCase = true) ||
                (normalizedQuery.isNotEmpty() && TitleKey.of(game.name).contains(normalizedQuery))
            val matchesPlat = matchesPlatform(game, platformKey)
            val matchesInstalled = !onlyInstalled || game.id in installedCatalogIds
            matchesQuery && matchesPlat && matchesInstalled
        }
    }

    private fun matchesPlatform(game: CatalogGameV2, platformKey: String?): Boolean {
        val key = platformKey?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return true
        return when (key) {
            "all", "todas" -> true
            "mobile" -> game.platformKeys.any { it == "iphone" || it == "android" }
            "pc_consoles" -> game.platformKeys.any { it in setOf("pc", "playstation", "xbox", "nintendo") }
            else -> game.platformKeys.any { it.equals(key, ignoreCase = true) }
        }
    }

    private fun launchRefresh(force: Boolean): Deferred<RefreshOutcome> {
        val deferred = CompletableDeferred<RefreshOutcome>()
        synchronized(refreshLock) {
            val existing = inFlightRefresh
            if (existing != null && !existing.isCompleted && !force) return existing
            inFlightRefresh = deferred
        }
        scope.launch(ioDispatcher) {
            try {
                val existingState = currentState
                val freshEnough = existingState != null &&
                    existingState.cache.page.nextCursor == null &&
                    nowSeconds() - existingState.cache.fetchedAt < RemoteCatalogV2.REFRESH_SECONDS
                if (!force && freshEnough) {
                    lastRefreshError = null
                    deferred.complete(RefreshOutcome.Fresh(existingState!!))
                    return@launch
                }

                val updated = client.refresh(pinned = emptySet(), force = force)
                if (updated != null) {
                    val nextState = buildState(updated)
                    var changed = false
                    synchronized(stateLock) {
                        val previous = currentState
                        currentState = nextState
                        changed = previous == null || previous.signature != nextState.signature
                    }
                    lastRefreshError = null
                    deferred.complete(RefreshOutcome.Updated(nextState))
                    if (changed) onCatalogChanged()
                } else {
                    val message = "Não foi possível atualizar o catálogo."
                    lastRefreshError = message
                    deferred.complete(RefreshOutcome.Failed(currentState, message))
                }
            } catch (t: Throwable) {
                if (t is CancellationException) {
                    deferred.cancel(t)
                    throw t
                }
                val message = "Não foi possível atualizar o catálogo."
                lastRefreshError = message
                deferred.complete(RefreshOutcome.Failed(currentState, message))
            } finally {
                synchronized(refreshLock) {
                    if (inFlightRefresh === deferred) inFlightRefresh = null
                }
            }
        }
        return deferred
    }

    private fun buildState(cache: CatalogCacheV2): CatalogState {
        val payload = LagcheckCatalogMapping.payload(cache.page)
        return CatalogState(
            cache = cache,
            payload = payload,
            gamesById = cache.page.games.associateBy { it.id },
            regionsById = payload.regions.associateBy { it.id },
        )
    }
}
