package com.lagcheck.domain.rules

import com.lagcheck.domain.model.AutomaticProfileClassification
import com.lagcheck.domain.model.IgdbClassificationSignals
import com.lagcheck.domain.model.QualityProfileId

/**
 * Classificador de perfil v2 (`igdb-auto-classifier-v2`, contrato remoto v2 / Decisão 177).
 *
 * Atribui exatamente um único perfil de rede (`QualityProfileId`) para cada jogo base com
 * multiplayer online comprovado, seguindo o tema ou modo principal nesta ordem:
 * 1. Battle Royale ou shooter competitivo/tático -> `BATTLE_ROYALE_COMPETITIVE`
 * 2. MOBA ou jogo em tempo real só de iOS/Android -> `MOBILE_REALTIME`
 * 3. Demais casos (inclusive esporte, corrida, sandbox cooperativo e ausência de sinal) ->
 *    `CASUAL_REALTIME` (perfil genérico).
 *
 * Elegibilidade exige `isBaseGame == true` e prova de online via:
 * - `onlineProof` presente (ex.: `igdb_mmo_battle_royale`, `multiplayer_modes`, categoria online da Steam);
 * - `multiplayer_modes` (`onlineMax >= 2` ou `onlineCoop == true`); ou
 * - modo de jogo inerentemente online (`Battle Royale` ou `Massively Multiplayer Online (MMO)`).
 *
 * Puro e determinístico: mesma entrada, mesma saída, sem rede, sem histórico e sem alterar a v1.
 */
object AutomaticProfileClassifierV2 {
    const val VERSION = "igdb-auto-classifier-v2"

    private val ONLINE_GAME_MODE_SIGNALS = setOf(
        "battle royale",
        "massively multiplayer online (mmo)",
        "mmo"
    )
    private val BATTLE_ROYALE_SIGNALS = setOf("battle royale", "battle royales")
    private val SHOOTER_GENRES = setOf("shooter")
    private val EXPLICIT_COMPETITIVE_SHOOTER_KEYWORDS = setOf(
        "tactical shooter",
        "competitive shooter",
        "hero shooter",
        "arena shooter",
        "extraction shooter"
    )
    private val TACTICAL_SIGNALS = setOf("tactical", "tactical shooter")
    private val COMPETITIVE_SIGNALS = setOf(
        "esports",
        "e-sports",
        "competitive",
        "competitve",
        "competitive multiplayer"
    )
    private val MOBA_SIGNALS = setOf("moba", "multiplayer online battle arena")
    private val MOBILE_PLATFORMS = setOf("ios", "android")
    private val REALTIME_GENRES = setOf(
        "shooter",
        "fighting",
        "hack and slash/beat 'em up",
        "racing",
        "sport",
        "arcade",
        "platform",
        "real time strategy (rts)"
    )
    private val REALTIME_THEMES = setOf("action", "survival")
    private val REALTIME_KEYWORDS = setOf(
        "real-time",
        "real time",
        "realtime",
        "fast paced",
        "fast-paced",
        "brawler",
        "arena",
        "pvp"
    )
    private val TURN_BASED_GENRES = setOf(
        "turn-based strategy (tbs)",
        "quiz/trivia",
        "visual novel",
        "point-and-click"
    )
    private val TURN_BASED_KEYWORDS = setOf(
        "turn-based",
        "turn based",
        "turn-based combat",
        "turn-based strategy",
        "turn-based tactics",
        "asynchronous multiplayer"
    )

    /**
     * Comprova multiplayer online por `onlineProof` (incluindo categoria online da Steam),
     * `multiplayer_modes` (`onlineMax >= 2` ou `onlineCoop == true`) ou modo MMO / Battle Royale.
     * `game_modes = "Multiplayer"` sozinho nunca basta.
     */
    fun hasNetworkMultiplayer(signals: IgdbClassificationSignals): Boolean {
        if (!signals.onlineProof.isNullOrBlank()) return true
        if (signals.onlineCoop == true) return true
        if ((signals.onlineMax ?: 0) >= 2) return true
        return signals.gameModes.any { it.lowercase().trim() in ONLINE_GAME_MODE_SIGNALS }
    }

    /**
     * Classifica o jogo em um único perfil quando elegível; retorna `eligible = false`
     * e `candidateProfiles` vazio quando não for jogo base ou não houver prova de online.
     */
    fun classify(signals: IgdbClassificationSignals): AutomaticProfileClassification {
        val normalized = normalize(signals)
        val eligible = normalized.isBaseGame && hasNetworkMultiplayer(normalized)
        val evidenceDigest = digestNormalized(normalized)
        if (!eligible) {
            return AutomaticProfileClassification(
                eligible = false,
                candidateProfiles = emptySet(),
                primaryProfile = null,
                confidence = 0,
                classifierVersion = VERSION,
                evidenceDigest = evidenceDigest
            )
        }

        val profile = when {
            isBattleRoyale(normalized) || isTacticalOrCompetitiveShooter(normalized) ->
                QualityProfileId.BATTLE_ROYALE_COMPETITIVE
            isMoba(normalized) || isMobileOnlyRealtime(normalized) ->
                QualityProfileId.MOBILE_REALTIME
            else ->
                QualityProfileId.CASUAL_REALTIME
        }

        return AutomaticProfileClassification(
            eligible = true,
            candidateProfiles = setOf(profile),
            primaryProfile = profile,
            confidence = 100,
            classifierVersion = VERSION,
            evidenceDigest = evidenceDigest
        )
    }

    private fun isBattleRoyale(s: IgdbClassificationSignals): Boolean =
        s.gameModes.any { it in BATTLE_ROYALE_SIGNALS } ||
            s.themes.any { it in BATTLE_ROYALE_SIGNALS } ||
            s.keywords.any { it in BATTLE_ROYALE_SIGNALS }

    private fun isTacticalOrCompetitiveShooter(s: IgdbClassificationSignals): Boolean {
        if (s.keywords.any { it in EXPLICIT_COMPETITIVE_SHOOTER_KEYWORDS }) return true
        val isShooter = s.genres.any { it in SHOOTER_GENRES }
        if (!isShooter) return false
        val isTactical = s.genres.any { it in TACTICAL_SIGNALS } ||
            s.themes.any { it in TACTICAL_SIGNALS } ||
            s.keywords.any { it in TACTICAL_SIGNALS }
        if (isTactical) return true
        if (isMoba(s)) return false
        return s.themes.any { isCompetitiveSignal(it) } || s.keywords.any { isCompetitiveSignal(it) }
    }

    private fun isCompetitiveSignal(value: String): Boolean =
        value in COMPETITIVE_SIGNALS ||
            (value.contains("competit") && !value.contains("non-competit"))

    private fun isMoba(s: IgdbClassificationSignals): Boolean =
        s.genres.any { it in MOBA_SIGNALS } ||
            s.themes.any { it in MOBA_SIGNALS } ||
            s.keywords.any { it in MOBA_SIGNALS }

    private fun isMobileOnlyRealtime(s: IgdbClassificationSignals): Boolean {
        if (s.platforms.isEmpty() || !s.platforms.all { it in MOBILE_PLATFORMS }) return false
        if (s.genres.any { it in TURN_BASED_GENRES } || s.keywords.any { it in TURN_BASED_KEYWORDS }) {
            return false
        }
        return s.genres.any { it in REALTIME_GENRES } ||
            s.themes.any { it in REALTIME_THEMES } ||
            s.keywords.any { it in REALTIME_KEYWORDS }
    }

    /** Normaliza defensivamente — nunca depende de o chamador enviar minúsculas. */
    private fun normalize(s: IgdbClassificationSignals): IgdbClassificationSignals = s.copy(
        genres = s.genres.map { it.lowercase().trim() },
        themes = s.themes.map { it.lowercase().trim() },
        keywords = s.keywords.map { it.lowercase().trim() },
        gameModes = s.gameModes.map { it.lowercase().trim() },
        playerPerspectives = s.playerPerspectives.map { it.lowercase().trim() },
        platforms = s.platforms.map { it.lowercase().trim() },
        franchises = s.franchises.map { it.lowercase().trim() },
        onlineProof = s.onlineProof?.lowercase()?.trim()?.takeIf { it.isNotEmpty() }
    )

    /** Hash determinístico (FNV-1a 32-bit) dos sinais normalizados para invalidação de cache. */
    fun digest(signals: IgdbClassificationSignals): String = digestNormalized(normalize(signals))

    private fun digestNormalized(normalized: IgdbClassificationSignals): String {
        val sep = "\u001f"
        fun field(values: List<String>) = "${values.size}$sep${values.sorted().joinToString(sep)}"
        val canonical = listOf(
            VERSION,
            field(normalized.genres),
            field(normalized.themes),
            field(normalized.keywords),
            field(normalized.gameModes),
            field(normalized.playerPerspectives),
            field(normalized.platforms),
            field(normalized.franchises),
            normalized.isBaseGame.toString(),
            (normalized.onlineMax ?: -1).toString(),
            normalized.onlineCoop.toString(),
            normalized.onlineProof.orEmpty()
        ).joinToString(sep)

        var hash = 0x811c9dc5.toInt()
        for (byte in canonical.encodeToByteArray()) {
            hash = hash xor (byte.toInt() and 0xFF)
            hash *= 0x01000193
        }
        return hash.toUInt().toString(16).padStart(8, '0')
    }
}
