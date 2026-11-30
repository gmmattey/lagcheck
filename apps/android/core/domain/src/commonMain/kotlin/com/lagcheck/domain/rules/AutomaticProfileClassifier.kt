package com.lagcheck.domain.rules

import com.lagcheck.domain.model.AutomaticProfileClassification
import com.lagcheck.domain.model.IgdbClassificationSignals
import com.lagcheck.domain.model.QualityProfileId

/**
 * Decisão 160 (só Android e iOS): classifica um jogo IGDB elegível em um ou
 * mais perfis de rede (`QualityProfileId`) candidatos, sem curadoria humana
 * por jogo — substitui o item 4 da Decisão 159.
 *
 * Regra de segurança (o que torna isso seguro sem pessoa no loop): perfil
 * único só é atribuído a `BATTLE_ROYALE_COMPETITIVE` ou `MOBILE_REALTIME`
 * quando a confiança e a margem da Decisão 160 são atingidas. `CASUAL_REALTIME`
 * NUNCA é um vencedor "pontuado" — ele é sempre o piso de segurança: entra
 * como candidato adicional sempre que houver qualquer ambiguidade, e só é o
 * único candidato quando vence com confiança mínima 75, margem 25 e nenhum
 * conflito forte do outro lado. Fora disso — inclusive quando não há NENHUM
 * sinal competitivo/MOBA — a resposta é sempre os três perfis existentes como
 * candidatos, confiança 0..74 e `singleProfile = null`; a próxima fatia avalia
 * todos e usa o mais rigoroso. Isso corrige dois achados da revisão do Renan
 * em 29/11/2026: (1) na primeira versão, um piso fixo + bônus de gênero deixava
 * CASUAL_REALTIME vencer sozinho via o mesmo caminho "só sobrou um score
 * positivo", sem passar pelo limiar de confiança; (2) na segunda rodada, o
 * caso "nenhum sinal" ainda devolvia CASUAL_REALTIME sozinho como exceção
 * explícita — a mesma leniência disfarçada. Não existe mais nenhum caminho em
 * que CASUAL_REALTIME seja candidato único: sem sinal classificável, ambos os
 * outros dois entram junto, mais cautelosos do que o estritamente necessário,
 * o que a própria Decisão 160 aceita.
 *
 * Puro e determinístico: mesma entrada, mesma saída, sempre. Nunca consulta
 * rede, telemetria ou histórico de medição (proibido pela Decisão 160, item 4).
 */
object AutomaticProfileClassifier {
    const val VERSION = "igdb-auto-classifier-v1"

    private const val UNIQUE_PROFILE_MINIMUM_SCORE = 75
    private const val UNIQUE_PROFILE_MINIMUM_MARGIN = 25
    private const val HARD_CONFLICT_THRESHOLD = 50

    private val BATTLE_ROYALE_SIGNAL = setOf("battle royale")
    private val TACTICAL_GENRE_SIGNAL = setOf("tactical")
    private val SHOOTER_GENRE = setOf("shooter")
    private val WARFARE_OR_ESPORTS_SIGNAL = setOf("warfare", "esports")
    private val FIRST_OR_THIRD_PERSON = setOf("first person", "third person")
    private val COMPETITIVE_PLATFORM_SIGNAL = setOf(
        "pc (microsoft windows)", "playstation 4", "playstation 5", "xbox one", "xbox series x|s"
    )
    private val MOBA_SIGNAL = setOf("moba", "multiplayer online battle arena")
    private val ARENA_GENRE_SIGNAL = setOf("fighting", "hack and slash/beat 'em up")
    private val ESPORTS_OR_COMPETITIVE_SIGNAL = setOf("esports", "e-sports", "competitive")

    /**
     * Elegibilidade exige multiplayer *online* explícito do IGDB
     * (`multiplayer_modes.onlinemax >= 2` ou `onlinecoop == true`).
     * `game_modes: "Multiplayer"` sozinho NUNCA basta — é só pista de
     * descoberta (Decisão 159/160). Achado da revisão do Renan: a versão
     * anterior aceitava `game_modes` como atalho; removido.
     */
    fun hasNetworkMultiplayer(signals: IgdbClassificationSignals): Boolean {
        if (signals.onlineCoop == true) return true
        return (signals.onlineMax ?: 0) >= 2
    }

    /**
     * Classifica os sinais em candidatos de perfil. `eligible = false` quando
     * o jogo não é base ou não tem multiplayer em rede comprovado — nesse
     * caso `candidateProfiles` vem vazio e o jogo não entra no catálogo de
     * medição (fica, no máximo, só no catálogo de descoberta).
     */
    fun classify(signals: IgdbClassificationSignals): AutomaticProfileClassification {
        val normalized = normalize(signals)
        val eligible = normalized.isBaseGame && hasNetworkMultiplayer(normalized)
        if (!eligible) {
            return AutomaticProfileClassification(
                eligible = false,
                candidateProfiles = emptySet(),
                primaryProfile = null,
                confidence = 0,
                classifierVersion = VERSION,
                evidenceDigest = digest(normalized)
            )
        }

        val battleRoyaleScore = scoreBattleRoyaleCompetitive(normalized)
        val mobileScore = scoreMobileRealtime(normalized)

        val brWinsAlone = battleRoyaleScore >= UNIQUE_PROFILE_MINIMUM_SCORE &&
            (battleRoyaleScore - mobileScore) >= UNIQUE_PROFILE_MINIMUM_MARGIN &&
            mobileScore < HARD_CONFLICT_THRESHOLD
        val mobileWinsAlone = mobileScore >= UNIQUE_PROFILE_MINIMUM_SCORE &&
            (mobileScore - battleRoyaleScore) >= UNIQUE_PROFILE_MINIMUM_MARGIN &&
            battleRoyaleScore < HARD_CONFLICT_THRESHOLD

        val candidates: Set<QualityProfileId>
        val primary: QualityProfileId?
        val confidence: Int
        when {
            brWinsAlone -> {
                candidates = setOf(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
                primary = QualityProfileId.BATTLE_ROYALE_COMPETITIVE
                confidence = battleRoyaleScore
            }
            mobileWinsAlone -> {
                candidates = setOf(QualityProfileId.MOBILE_REALTIME)
                primary = QualityProfileId.MOBILE_REALTIME
                confidence = mobileScore
            }
            else -> {
                // Ambíguo (achado do Renan, 2a rodada): nenhum caminho aqui
                // devolve CASUAL_REALTIME como único candidato, nem mesmo
                // quando os dois scores são zero. Os três perfis existentes
                // entram sempre juntos; a avaliação de prontidão usa o mais
                // rigoroso. `primary` é só um palpite informativo (qual dos
                // dois perfis pontuados é mais forte) — nunca autoriza avaliar
                // só ele.
                candidates = QualityProfileId.entries.toSet()
                primary = when {
                    battleRoyaleScore > mobileScore && battleRoyaleScore > 0 -> QualityProfileId.BATTLE_ROYALE_COMPETITIVE
                    mobileScore > battleRoyaleScore && mobileScore > 0 -> QualityProfileId.MOBILE_REALTIME
                    else -> null
                }
                confidence = maxOf(battleRoyaleScore, mobileScore)
            }
        }

        return AutomaticProfileClassification(
            eligible = true,
            candidateProfiles = candidates,
            primaryProfile = primary,
            confidence = confidence,
            classifierVersion = VERSION,
            evidenceDigest = digest(normalized)
        )
    }

    private fun scoreBattleRoyaleCompetitive(s: IgdbClassificationSignals): Int {
        var score = 0
        val explicitPool = s.themes + s.keywords + s.gameModes
        if (explicitPool.any { it in BATTLE_ROYALE_SIGNAL }) score += 50
        if (s.genres.any { it in TACTICAL_GENRE_SIGNAL }) score += 50
        val confirmingPool = s.themes + s.keywords
        if (s.genres.any { it in SHOOTER_GENRE } &&
            (confirmingPool.any { it in WARFARE_OR_ESPORTS_SIGNAL } || confirmingPool.any { it.contains("competit") })
        ) score += 25
        if (s.playerPerspectives.any { it in FIRST_OR_THIRD_PERSON } ||
            s.platforms.any { it in COMPETITIVE_PLATFORM_SIGNAL }
        ) score += 10
        return score.coerceAtMost(100)
    }

    private fun scoreMobileRealtime(s: IgdbClassificationSignals): Int {
        var score = 0
        // Sinal explícito olha SÓ `genres` — o IGDB publica "MOBA" como gênero na
        // maioria dos jogos reais (Wild Rift, Dota 2). Restringir a um único campo
        // (achado do Renan, 3a rodada) é o que garante que a confirmação de +25,
        // vindo de themes/keywords, seja sempre de um campo genuinamente
        // independente — a versão anterior deixava `keywords` contribuir tanto
        // para o explícito quanto para a confirmação (ex.: keywords = ["moba",
        // "esports"]), o que não é confirmação nenhuma, é o mesmo campo se
        // confirmando sozinho.
        val isMoba = s.genres.any { it in MOBA_SIGNAL }
        if (isMoba) score += 50
        if (s.genres.any { it in ARENA_GENRE_SIGNAL }) score += 50
        if (isMoba && (s.themes.any { it in ESPORTS_OR_COMPETITIVE_SIGNAL } ||
                s.keywords.any { it in ESPORTS_OR_COMPETITIVE_SIGNAL })
        ) score += 25
        return score.coerceAtMost(100)
    }

    /** Normaliza defensivamente — nunca confia que o chamador já mandou minúsculas. */
    private fun normalize(s: IgdbClassificationSignals): IgdbClassificationSignals = s.copy(
        genres = s.genres.map { it.lowercase().trim() },
        themes = s.themes.map { it.lowercase().trim() },
        keywords = s.keywords.map { it.lowercase().trim() },
        gameModes = s.gameModes.map { it.lowercase().trim() },
        playerPerspectives = s.playerPerspectives.map { it.lowercase().trim() },
        platforms = s.platforms.map { it.lowercase().trim() },
        franchises = s.franchises.map { it.lowercase().trim() }
    )

    /**
     * Hash determinístico (FNV-1a 32-bit) dos sinais JÁ NORMALIZADOS — portável
     * em todos os targets KMP, sem depender de crypto da plataforma. Cada campo
     * é prefixado com seu tamanho e um separador reservado (`\u001f`, não
     * esperado em texto de gênero/tema) para que listas diferentes nunca
     * colapsem na mesma string canônica. Serve só para detectar quando o IGDB
     * mudou os sinais de um jogo já classificado (Decisão 160, item 6); é uma
     * pista de invalidação, não uma garantia criptográfica.
     */
    fun digest(signals: IgdbClassificationSignals): String {
        val normalized = normalize(signals)
        val sep = "\u001f"
        fun field(values: List<String>) = "${values.size}$sep${values.sorted().joinToString(sep)}"
        val canonical = listOf(
            field(normalized.genres), field(normalized.themes), field(normalized.keywords),
            field(normalized.gameModes), field(normalized.playerPerspectives),
            field(normalized.platforms), field(normalized.franchises),
            normalized.isBaseGame.toString(), (normalized.onlineMax ?: -1).toString(),
            normalized.onlineCoop.toString()
        ).joinToString(sep)

        var hash = 0x811c9dc5.toInt()
        for (byte in canonical.encodeToByteArray()) {
            hash = hash xor (byte.toInt() and 0xFF)
            hash *= 0x01000193
        }
        return hash.toUInt().toString(16).padStart(8, '0')
    }
}
