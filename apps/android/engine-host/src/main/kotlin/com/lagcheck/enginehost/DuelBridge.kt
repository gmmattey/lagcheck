package com.lagcheck.enginehost

import com.lagcheck.catalog.GameContext
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.HostDuelPayload
import com.lagcheck.domain.model.HostDuelResolver
import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.domain.presentation.UiStrings
import com.lagcheck.session.PlatformLabels
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class DuelBridge(
    private val catalog: CatalogBridge,
    private val history: HistoryV2Store,
    private val settings: SettingsBridge,
    private val clockMillis: () -> Long,
) {
    suspend fun create(command: JsonObject, requestId: String?): JsonObject {
        if (command.containsKey("sessionId") && !command.isExplicitNull("sessionId") && command.strictString("sessionId") == null) {
            return errorJson(requestId, ErrorCodes.INVALID_SESSION_ID, "sessionId inválido")
        }
        val sessionId = command.strictString("sessionId")?.takeIf { it.isValidId() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_SESSION_ID, "sessionId é obrigatório")

        if (command.containsKey("challengerNick") && !command.isExplicitNull("challengerNick") && command.strictString("challengerNick") == null) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "challengerNick inválido")
        }
        val nick = (command.strictString("challengerNick") ?: settings.gamerNick()).trim().take(16)

        val entry = history.findBySessionId(sessionId)
            ?: return errorJson(requestId, ErrorCodes.HISTORY_ENTRY_NOT_FOUND, "Medição não encontrada no histórico")

        val verdictEnum = HistoryV2Store.parseWireVerdict(entry.verdict)
        val pingMs = entry.pingMs
        val jitterMs = entry.jitterMs
        val lossPct = entry.packetLossPercentage
        val regionId = entry.regionId?.trim()?.takeIf { it.isNotEmpty() }
        if (verdictEnum == null ||
            verdictEnum == GameReadinessVerdict.INCONCLUSIVE ||
            pingMs == null ||
            jitterMs == null ||
            lossPct == null ||
            regionId == null
        ) {
            return errorJson(requestId, ErrorCodes.DUEL_INCONCLUSIVE_SOURCE, "Medição inconclusiva ou incompleta não pode criar duelo")
        }

        val readinessLang = settings.readinessLanguage()
        val (canonicalGameId, gameTitle) = resolveDuelGame(entry.gameId, readinessLang)
            ?: return handleMissingGameError(entry.gameId, requestId)

        val payload = HostDuelPayload(
            gameId = canonicalGameId,
            regionId = regionId,
            p50Ms = pingMs,
            packetLossPercent = lossPct,
            jitterMs = jitterMs,
            verdict = verdictEnum,
            timestamp = clockMillis() / 1000L,
            challengerNick = nick,
        )
        val expiresAtEpochMs = (payload.timestamp + payload.ttlSeconds) * 1000L
        val webUrl = payload.toWebUrl()
        val qr = QrCodeGenerator.encode(webUrl)

        return HostJson.message("duel.create", requestId) {
            put("webUrl", webUrl)
            put("customSchemeUrl", payload.toCustomSchemeUrl())
            put("discordText", payload.generateDiscordShareText(gameTitle = gameTitle, language = readinessLang))
            put("expiresAtEpochMs", expiresAtEpochMs)
            put("qr", QrCodeGenerator.toJson(qr))
        }
    }

    suspend fun parse(command: JsonObject, requestId: String?): JsonObject {
        if (!command.containsKey("uri") || command.isExplicitNull("uri")) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "uri é obrigatório")
        }
        val uri = command.strictString("uri")?.trim()
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "uri inválido")
        if (uri.isEmpty()) {
            return errorJson(requestId, ErrorCodes.DUEL_INVALID_URI, "Link de duelo inválido")
        }

        val parsed = parseStrictDuelPayload(uri)
            ?: return errorJson(requestId, ErrorCodes.DUEL_INVALID_URI, "Link de duelo inválido")

        val state = catalog.currentOrAwait()
        if (!isValidDuelGame(parsed.gameId, state)) {
            return if (state == null) {
                errorJson(requestId, ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento.")
            } else {
                errorJson(requestId, ErrorCodes.DUEL_UNSUPPORTED_GAME, "Jogo do duelo não está no catálogo")
            }
        }

        val nowMs = clockMillis()
        val language = settings.language()
        val readinessLang = settings.readinessLanguage()

        return HostJson.message("duel.parse", requestId) {
            put("challenger", participantJson(parsed, state, language, readinessLang))
            put("expired", parsed.isExpired(nowMs))
            put("remainingSeconds", parsed.remainingSeconds(nowMs))
        }
    }

    suspend fun resolve(command: JsonObject, requestId: String?): JsonObject {
        if (!command.containsKey("challengerUri") || command.isExplicitNull("challengerUri")) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "challengerUri é obrigatório")
        }
        val challengerUri = command.strictString("challengerUri")?.trim()
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "challengerUri inválido")
        if (challengerUri.isEmpty()) {
            return errorJson(requestId, ErrorCodes.DUEL_INVALID_URI, "Link de duelo inválido")
        }

        if (command.containsKey("opponentSessionId") && !command.isExplicitNull("opponentSessionId") && command.strictString("opponentSessionId") == null) {
            return errorJson(requestId, ErrorCodes.INVALID_SESSION_ID, "opponentSessionId inválido")
        }
        val opponentSessionId = command.strictString("opponentSessionId")?.takeIf { it.isValidId() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_SESSION_ID, "opponentSessionId é obrigatório")

        val challenger = parseStrictDuelPayload(challengerUri)
            ?: return errorJson(requestId, ErrorCodes.DUEL_INVALID_URI, "Link de duelo inválido")

        val state = catalog.currentOrAwait()
        if (!isValidDuelGame(challenger.gameId, state)) {
            return if (state == null) {
                errorJson(requestId, ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento.")
            } else {
                errorJson(requestId, ErrorCodes.DUEL_UNSUPPORTED_GAME, "Jogo do duelo não está no catálogo")
            }
        }

        val nowMs = clockMillis()
        if (challenger.isExpired(nowMs)) {
            return errorJson(requestId, ErrorCodes.DUEL_EXPIRED, "Este duelo expirou (limite de 30 minutos)")
        }
        if (challenger.verdict == GameReadinessVerdict.INCONCLUSIVE) {
            return errorJson(requestId, ErrorCodes.DUEL_INCONCLUSIVE_SOURCE, "O resultado do desafiante é inconclusivo")
        }

        val opponentEntry = history.findBySessionId(opponentSessionId)
            ?: return errorJson(requestId, ErrorCodes.HISTORY_ENTRY_NOT_FOUND, "Medição do oponente não encontrada no histórico")

        val opponentVerdict = HistoryV2Store.parseWireVerdict(opponentEntry.verdict)
        val oppPing = opponentEntry.pingMs
        val oppJitter = opponentEntry.jitterMs
        val oppLoss = opponentEntry.packetLossPercentage
        val oppRegion = opponentEntry.regionId?.trim()?.takeIf { it.isNotEmpty() }
        if (opponentVerdict == null ||
            opponentVerdict == GameReadinessVerdict.INCONCLUSIVE ||
            oppPing == null ||
            oppJitter == null ||
            oppLoss == null ||
            oppRegion == null
        ) {
            return errorJson(requestId, ErrorCodes.DUEL_INCONCLUSIVE_SOURCE, "Medição inconclusiva ou incompleta não pode resolver duelo")
        }

        val readinessLang = settings.readinessLanguage()
        val (oppCanonicalGameId, _) = resolveDuelGame(opponentEntry.gameId, readinessLang, state)
            ?: return handleMissingGameError(opponentEntry.gameId, requestId)

        val opponent = HostDuelPayload(
            gameId = oppCanonicalGameId,
            regionId = oppRegion,
            p50Ms = oppPing,
            packetLossPercent = oppLoss,
            jitterMs = oppJitter,
            verdict = opponentVerdict,
            timestamp = opponentEntry.capturedAtEpochMs / 1000L,
            challengerNick = settings.gamerNick().trim().take(16),
        )

        val resolution = HostDuelResolver.resolve(
            challenger = challenger,
            opponent = opponent,
            language = readinessLang,
        )
        val language = settings.language()

        return HostJson.message("duel.resolve", requestId) {
            put("winner", resolution.winner.name)
            put("deltaMs", resolution.deltaMs)
            put("headline", resolution.headline)
            put("subheadline", resolution.subheadline)
            put("challengerLead", resolution.challengerLead)
            put("challenger", participantJson(challenger, state, language, readinessLang))
            put("opponent", participantJson(opponent, state, language, readinessLang))
        }
    }

    private fun parseStrictDuelPayload(uri: String): HostDuelPayload? {
        val parsed = HostDuelPayload.parse(uri) ?: return null
        if (!parsed.p50Ms.isFinite() ||
            !parsed.packetLossPercent.isFinite() ||
            !parsed.jitterMs.isFinite() ||
            parsed.timestamp <= 0L
        ) {
            return null
        }
        return parsed
    }

    private suspend fun resolveDuelGame(
        rawGameId: String?,
        readinessLang: ReadinessLanguage,
        preloadedState: CatalogBridge.CatalogState? = null,
    ): Pair<String, String>? {
        val trimmed = rawGameId?.trim()?.takeIf { it.isNotEmpty() }
        val isGeneric = trimmed == null || PlatformLabels.isGenericGameId(trimmed) || trimmed.equals("general", ignoreCase = true)
        if (isGeneric) {
            return GameContext.GENERIC_GAMING_ID to UiStrings.translate("Conexão Geral", readinessLang)
        }
        val state = preloadedState ?: catalog.currentOrAwait() ?: return null
        val game = state.gamesById[trimmed] ?: state.gamesById[trimmed.lowercase()] ?: return null
        return game.id to game.name
    }

    private suspend fun handleMissingGameError(rawGameId: String?, requestId: String?): JsonObject {
        val state = catalog.currentOrAwait()
        return if (state == null && !rawGameId.isNullOrBlank()) {
            errorJson(requestId, ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento.")
        } else {
            errorJson(requestId, ErrorCodes.DUEL_UNSUPPORTED_GAME, "Apenas jogos do catálogo ou Conexão Geral podem participar do duelo")
        }
    }

    private fun isValidDuelGame(gameId: String, state: CatalogBridge.CatalogState?): Boolean {
        if (PlatformLabels.isGenericGameId(gameId)) return true
        return state?.gamesById?.containsKey(gameId) == true ||
            state?.gamesById?.containsKey(gameId.lowercase()) == true
    }

    private fun participantJson(
        payload: HostDuelPayload,
        state: CatalogBridge.CatalogState?,
        language: String,
        readinessLang: ReadinessLanguage,
    ): JsonObject {
        val canonicalId = if (PlatformLabels.isGenericGameId(payload.gameId)) GameContext.GENERIC_GAMING_ID else payload.gameId
        val gameName = if (canonicalId == GameContext.GENERIC_GAMING_ID) {
            UiStrings.translate("Conexão Geral", readinessLang)
        } else {
            state?.gamesById?.get(canonicalId)?.name
                ?: state?.gamesById?.get(canonicalId.lowercase())?.name
                ?: canonicalId
        }
        val regionLabel = catalog.regionLabelForId(payload.regionId, language, state)
        return buildJsonObject {
            put("gameId", canonicalId)
            put("gameName", gameName)
            put("regionId", payload.regionId)
            put("regionLabel", regionLabel)
            put("p50Ms", payload.p50Ms)
            put("packetLossPercent", payload.packetLossPercent)
            put("jitterMs", payload.jitterMs)
            put("verdict", payload.verdict.toV2Wire())
            put("timestamp", payload.timestamp)
            put("challengerNick", payload.challengerNick)
        }
    }

    private fun errorJson(requestId: String?, code: String, message: String): JsonObject =
        HostJson.message("error", requestId) {
            put("code", code)
            put("message", message)
        }
}
