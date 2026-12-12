package com.lagcheck.domain.rules

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Decisão 177 (refina a 175), regra `game-region-scope-2`: em quais REGIÕES o jogo tem servidor.
 *
 * Todo jogo online tem servidor. O mapa é por região (nunca servidor exato da partida nem IP) e vem da fonte única
 * `shared/catalog/game-server-regions.json`, copiada byte a byte para Android, iOS e site. O Check e o Rápido só
 * sondam as regiões do jogo e vale a mais próxima do jogador entre elas (`regional-selection-1`).
 *
 *  - `official`: o jogo/publisher publica as regiões (`sourceUrl` + `checkedOn`). `exact` é verdadeiro quando a fonte
 *    nomeia a cidade ou o país.
 *  - `publisher-group`: sem fonte pública, vale o grupo da macrorregião da infra do publisher; a mais próxima do grupo
 *    vence e a tela diz "estimativa".
 *
 * A escolha manual de região em Ajustes continua sendo override (Decisão 22) e não passa por aqui.
 * Não altera score, veredito, thresholds nem `regional-selection-1`: só reduz as regiões candidatas.
 */
enum class RegionBasis(val wire: String) {
    OFFICIAL("official"),
    PUBLISHER_GROUP("publisher-group");

    companion object {
        fun fromWire(value: String): RegionBasis = entries.firstOrNull { it.wire == value }
            ?: error("basis desconhecido: $value")
    }
}

@Serializable
data class GameRegionEntry(
    val gameId: String,
    val name: String = "",
    val regionIds: List<String>,
    val exact: Boolean = false,
    val basis: String,
    val groupLabel: String? = null,
    val publisher: String? = null,
    val sourceUrl: String? = null,
    val checkedOn: String = "",
    val evidence: String? = null,
    val note: String? = null
) {
    val regionBasis: RegionBasis get() = RegionBasis.fromWire(basis)
}

@Serializable
data class GameRegionFallback(val basis: String, val groupLabel: String, val macros: List<String>)

@Serializable
data class GameRegionTable(
    val schemaVersion: Int,
    val ruleVersion: String,
    val checkedOn: String = "",
    val regions: List<String>,
    val macros: Map<String, List<String>>,
    val fallbackForUnlistedGames: GameRegionFallback,
    val aliases: Map<String, String> = emptyMap(),
    val games: List<GameRegionEntry>
) {
    private val byId: Map<String, GameRegionEntry> by lazy { games.associateBy { it.gameId } }

    /** Regiões do grupo de reserva, só para jogo fora da tabela (ex.: IGDB novo). Ordem = ordem de `regions`. */
    val fallbackRegionIds: List<String> by lazy {
        val ids = fallbackForUnlistedGames.macros.flatMap { macros[it].orEmpty() }.toSet()
        regions.filter { it in ids }
    }

    fun entryFor(gameId: String): GameRegionEntry? = byId[aliases[gameId] ?: gameId]

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): GameRegionTable = json.decodeFromString(serializer(), text)
    }
}

/** Resultado da consulta. `listed = false` quando o jogo não está na tabela e vale o grupo de reserva. */
data class GameRegionResolution(
    val gameId: String,
    val regionIds: List<String>,
    val basis: RegionBasis,
    val exact: Boolean,
    val listed: Boolean
)

/** Candidatos já filtrados pelas regiões do jogo. */
data class ScopedCandidates<T>(val candidates: List<T>, val resolution: GameRegionResolution)

object GameRegionScope {
    const val VERSION = "game-region-scope-2"

    @kotlin.concurrent.Volatile
    private var installed: GameRegionTable? = null

    /** O app instala a tabela embarcada (JSON copiado do `shared/catalog`) antes de planejar qualquer medição. */
    fun install(table: GameRegionTable) {
        installed = table
    }

    val table: GameRegionTable? get() = installed

    fun resolve(gameId: String): GameRegionResolution? {
        val t = installed ?: return null
        val entry = t.entryFor(gameId)
        return if (entry != null) {
            GameRegionResolution(gameId, entry.regionIds, entry.regionBasis, entry.exact, listed = true)
        } else {
            GameRegionResolution(gameId, t.fallbackRegionIds, RegionBasis.PUBLISHER_GROUP, exact = false, listed = false)
        }
    }

    /**
     * Mantém só os candidatos das regiões do jogo. Não há "jogo sem escopo": escopo sem cruzamento com as regiões
     * candidatas devolve lista vazia (o plano não sai e o Check fica inconclusivo), nunca a lista inteira. Sem tabela
     * instalada devolve `null`. O teste de dados garante que todo escopo cruza com as 21 regiões homologadas.
     */
    fun <T> restrict(gameId: String, candidates: List<T>, regionOf: (T) -> String): ScopedCandidates<T>? {
        val resolution = resolve(gameId) ?: return null
        val kept = candidates.filter { regionOf(it) in resolution.regionIds }
        return ScopedCandidates(kept, resolution)
    }
}
