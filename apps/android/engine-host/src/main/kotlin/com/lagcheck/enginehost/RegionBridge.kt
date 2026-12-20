package com.lagcheck.enginehost

import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.domain.catalog.RegionArea
import com.lagcheck.domain.catalog.RemoteRegionRule
import com.lagcheck.session.PlatformLabels
import com.lagcheck.session.RegionalPreReadCoordinator
import com.lagcheck.session.RemoteRegionDecisionCoordinator
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class RegionBridge(
    private val catalog: CatalogBridge,
    private val settings: SettingsBridge,
    private val location: LocationBridge,
    preReadCoordinator: RegionalPreReadCoordinator,
) {
    val coordinator = RemoteRegionDecisionCoordinator(
        manualRegionId = settings::manualRegionId,
        rememberedRegion = settings::rememberedRegion,
        rememberRegion = { gameId, choiceId -> settings.setRememberedRegion(gameId, choiceId) },
        nearArea = { location.nearArea() },
        preReadCoordinator = preReadCoordinator,
    )

    suspend fun decide(requestId: String?, rawGameId: String?): JsonObject {
        val state = catalog.currentOrAwait()
            ?: return errorJson(requestId, ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento.")
        if (state.cache.page.games.isEmpty()) {
            return errorJson(requestId, ErrorCodes.CATALOG_STALE_EMPTY, "Catálogo vazio.")
        }

        val cleanGameId = rawGameId?.takeIf { it.isNotBlank() }
        val isGeneric = cleanGameId == null || PlatformLabels.isGenericGameId(cleanGameId)
        val game = if (isGeneric) null else state.gamesById[cleanGameId]
        if (!isGeneric && game == null) {
            return errorJson(requestId, ErrorCodes.UNSUPPORTED_GAME, "Jogo indisponível para medição")
        }

        val decision = coordinator.decide(state.payload, game, cleanGameId)
            ?: return errorJson(requestId, ErrorCodes.UNSUPPORTED_GAME, "Jogo indisponível para medição")

        val language = settings.language()
        val availableIds = state.payload.regions.map { it.id }
        val groups = coordinator.regionGroups(availableIds, language)

        return HostJson.message("region.decide", requestId) {
            put("gameId", decision.gameId)
            put("ask", decision.ask)
            put("source", decision.source)
            put("regionIds", buildJsonArray { decision.regionIds.forEach { add(JsonPrimitive(it)) } })
            put("manualRegion", decision.manualRegion)
            put("suggestedOption", decision.suggestedOption)
            put("groups", buildJsonArray {
                groups.forEach { group ->
                    add(buildJsonObject {
                        put("area", group.area)
                        put("name", group.name)
                        put("regions", buildJsonArray {
                            group.regionIds.forEach { regionId ->
                                val coords = RegionArea.coordinatesOf(regionId)
                                add(buildJsonObject {
                                    put("id", regionId)
                                    put("label", catalog.regionLabelForId(regionId, language, state))
                                    coords?.let { (lat, lon) ->
                                        put("lat", lat)
                                        put("lon", lon)
                                    }
                                })
                            }
                        })
                    })
                }
            })
        }
    }

    suspend fun remember(requestId: String?, rawGameId: String?, choiceId: String?): JsonObject {
        val gameId = rawGameId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "gameId é obrigatório")
        if (PlatformLabels.isGenericGameId(gameId)) {
            return errorJson(requestId, ErrorCodes.UNSUPPORTED_GAME, "Teste geral não fixa região por jogo")
        }
        val choice = choiceId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REGION_CHOICE, "choiceId é obrigatório")

        val state = catalog.currentOrAwait()
        if (state != null) {
            val game = state.gamesById[gameId]
                ?: return errorJson(requestId, ErrorCodes.UNSUPPORTED_GAME, "Jogo indisponível para medição")
            val validChoice = if (choice == RemoteRegionRule.SUGGESTED) {
                !game.manualRegion && game.suggestedRegions.any { it in state.regionsById }
            } else {
                choice in state.regionsById
            }
            if (!validChoice) {
                return errorJson(requestId, ErrorCodes.INVALID_REGION_CHOICE, "Região inválida para este jogo")
            }
        } else if (choice != RemoteRegionRule.SUGGESTED && choice !in GlobalProbeRegions.allowedRegionIds) {
            return errorJson(requestId, ErrorCodes.INVALID_REGION_CHOICE, "Região inválida")
        }

        coordinator.chooseRegion(gameId, choice)
        return HostJson.message("region.remember", requestId) {
            put("gameId", gameId)
            put("choiceId", choice)
        }
    }

    private fun errorJson(requestId: String?, code: String, message: String): JsonObject =
        HostJson.message("error", requestId) {
            put("code", code)
            put("message", message)
        }
}
