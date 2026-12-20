package com.lagcheck.enginehost

import com.lagcheck.catalog.GameContext
import com.lagcheck.desktop.analytics.Ga4Client
import com.lagcheck.desktop.analytics.InstallationId
import com.lagcheck.desktop.analytics.ProductAnalyticsEvent
import com.lagcheck.session.PlatformLabels
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import java.nio.file.Path

internal class AnalyticsBridge(
    private val analyticsIdFile: Path,
    private val analytics: Ga4Client,
    private val settings: SettingsBridge,
    private val catalog: CatalogBridge,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
) {
    fun send(event: ProductAnalyticsEvent) {
        scope.launch(ioDispatcher) {
            analytics.send(event, settings.analyticsEnabled())
        }
    }

    fun renewId(requestId: String?): JsonObject {
        // Não devolve o identificador à interface nem a logs; só substitui o arquivo local usado pelo host.
        InstallationId.renew(analyticsIdFile)
        return HostJson.message("analytics.id_renewed", requestId)
    }

    suspend fun track(command: JsonObject, requestId: String?): JsonObject {
        val eventName = command.strictString("event")?.takeIf { it in UI_EVENTS }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "event inválido")

        if (command.containsKey("gameId") && !command.isExplicitNull("gameId") && command.strictString("gameId") == null) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "gameId inválido")
        }
        if (command.containsKey("resultClass") && !command.isExplicitNull("resultClass") && command.strictString("resultClass") == null) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "resultClass inválido")
        }
        if (command.containsKey("channel") && !command.isExplicitNull("channel") && command.strictString("channel") == null) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "channel inválido")
        }

        val rawGameId = command.strictString("gameId")?.trim()?.takeIf { it.isNotEmpty() }
        val canonicalGameId: String
        val gamePlatform: String
        if (rawGameId == null || PlatformLabels.isGenericGameId(rawGameId)) {
            canonicalGameId = GameContext.GENERIC_GAMING_ID
            gamePlatform = "pc"
        } else {
            val state = catalog.currentOrAwait()
                ?: return errorJson(requestId, ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento.")
            val game = state.gamesById[rawGameId]
                ?: return errorJson(requestId, ErrorCodes.GAME_NOT_FOUND, "Jogo não encontrado no catálogo")
            canonicalGameId = game.id
            gamePlatform = preferredPlatformFor(game.platformKeys).second
        }

        val resultClass = command.strictString("resultClass")?.trim()?.takeIf { it.isNotEmpty() }
        val channel = command.strictString("channel")?.trim()?.takeIf { it.isNotEmpty() }

        val event: ProductAnalyticsEvent = when (eventName) {
            "result_viewed" -> ProductAnalyticsEvent.ResultViewed(
                gameId = canonicalGameId,
                gamePlatform = gamePlatform,
                resultClass = resultClass ?: "unknown",
            )
            "details_viewed" -> ProductAnalyticsEvent.DetailsViewed(
                gameId = canonicalGameId,
                gamePlatform = gamePlatform,
                resultClass = resultClass,
            )
            "result_shared" -> ProductAnalyticsEvent.ResultShared(
                gameId = canonicalGameId,
                gamePlatform = gamePlatform,
                resultClass = resultClass,
                channel = channel,
            )
            "retest_started" -> ProductAnalyticsEvent.RetestStarted(
                gameId = canonicalGameId,
                gamePlatform = gamePlatform,
            )
            else -> return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "event inválido")
        }

        send(event)
        return HostJson.message("analytics.tracked", requestId) {
            put("event", eventName)
            put("gameId", canonicalGameId)
        }
    }

    private fun errorJson(requestId: String?, code: String, message: String): JsonObject =
        HostJson.message("error", requestId) {
            put("code", code)
            put("message", message)
        }

    companion object {
        private val UI_EVENTS = setOf("result_viewed", "details_viewed", "result_shared", "retest_started")
    }
}
