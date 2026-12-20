package com.lagcheck.enginehost

import com.lagcheck.session.PlatformLabels
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class QuickAccessBridge(
    private val catalog: CatalogBridge,
    private val catalogArtwork: CatalogArtworkCache,
    private val settings: SettingsBridge,
    private val history: HistoryV2Store,
) {
    private val lock = Any()

    suspend fun list(requestId: String?): JsonObject {
        val state = catalog.currentOrAwait()
        val ids = synchronized(lock) { settings.quickAccessIds() }
        return buildListJson(requestId, ids, state)
    }

    suspend fun add(command: JsonObject, requestId: String?): JsonObject {
        val gameId = command.strictString("gameId")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "gameId é obrigatório")
        if (PlatformLabels.isGenericGameId(gameId)) {
            return errorJson(requestId, ErrorCodes.UNSUPPORTED_GAME, "Teste geral não entra no Acesso Rápido")
        }

        val state = catalog.currentOrAwait()
            ?: return errorJson(requestId, ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento.")
        val game = state.gamesById[gameId]
            ?: return errorJson(requestId, ErrorCodes.GAME_NOT_FOUND, "Jogo não encontrado no catálogo")

        val current: List<String>
        val updated: List<String>
        val full: Boolean
        synchronized(lock) {
            current = settings.quickAccessIds()
            when {
                game.id in current -> {
                    updated = current
                    full = false
                }
                current.size >= MAX_SLOTS -> {
                    updated = current
                    full = true
                }
                else -> {
                    updated = current + game.id
                    settings.setQuickAccessIds(updated)
                    full = false
                }
            }
        }

        if (full) {
            return HostJson.message("error", requestId) {
                put("code", ErrorCodes.QUICK_ACCESS_FULL)
                put("message", "Acesso Rápido cheio. Remova um jogo para adicionar outro.")
                put("items", buildItemsArray(current, state))
            }
        }
        return buildListJson(requestId, updated, state)
    }

    fun remove(command: JsonObject, requestId: String?): JsonObject {
        val gameId = command.strictString("gameId")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "gameId é obrigatório")

        val updated = synchronized(lock) {
            val current = settings.quickAccessIds()
            val next = current.filterNot { it.equals(gameId, ignoreCase = true) }
            if (next != current) settings.setQuickAccessIds(next)
            next
        }
        return buildListJson(requestId, updated, catalog.current())
    }

    suspend fun replace(command: JsonObject, requestId: String?): JsonObject {
        val removeGameId = command.strictString("removeGameId")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "removeGameId é obrigatório")
        val addGameId = command.strictString("addGameId")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "addGameId é obrigatório")
        if (PlatformLabels.isGenericGameId(addGameId)) {
            return errorJson(requestId, ErrorCodes.UNSUPPORTED_GAME, "Teste geral não entra no Acesso Rápido")
        }

        val state = catalog.currentOrAwait()
            ?: return errorJson(requestId, ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento.")
        val addGame = state.gamesById[addGameId]
            ?: return errorJson(requestId, ErrorCodes.GAME_NOT_FOUND, "Jogo não encontrado no catálogo")

        val updated: List<String>? = synchronized(lock) {
            val current = settings.quickAccessIds()
            val removeIndex = current.indexOfFirst { it.equals(removeGameId, ignoreCase = true) }
            if (removeIndex < 0) {
                null
            } else {
                val next = if (addGame.id in current && !current[removeIndex].equals(addGame.id, ignoreCase = true)) {
                    current.filterIndexed { index, _ -> index != removeIndex }
                } else {
                    current.mapIndexed { index, existing -> if (index == removeIndex) addGame.id else existing }
                }
                settings.setQuickAccessIds(next)
                next
            }
        }

        if (updated == null) {
            return errorJson(requestId, ErrorCodes.GAME_NOT_FOUND, "Jogo a substituir não está no Acesso Rápido")
        }
        return buildListJson(requestId, updated, state)
    }

    private fun buildListJson(requestId: String?, ids: List<String>, state: CatalogBridge.CatalogState?): JsonObject =
        HostJson.message("quick_access.list", requestId) {
            put("maxSlots", MAX_SLOTS)
            put("items", buildItemsArray(ids, state))
        }

    private fun buildItemsArray(ids: List<String>, state: CatalogBridge.CatalogState?): JsonArray = buildJsonArray {
        ids.forEach { id ->
            val game = state?.gamesById?.get(id)
            val latest = history.latestForGame(id)
            val coverPath = game?.let { catalogArtwork.cachedCoverPath(it.id, it.coverUrl) }
            add(buildJsonObject {
                put("gameId", id)
                put("name", game?.name ?: id)
                coverPath?.let { put("coverPath", it) }
                latest?.let { entry ->
                    put("lastVerdict", entry.verdict)
                    entry.pingMs?.let { put("lastPingMs", it) }
                    put("lastTestedEpochMs", entry.capturedAtEpochMs)
                }
            })
        }
    }

    private fun errorJson(requestId: String?, code: String, message: String): JsonObject =
        HostJson.message("error", requestId) {
            put("code", code)
            put("message", message)
        }

    companion object {
        const val MAX_SLOTS = 3
    }
}
