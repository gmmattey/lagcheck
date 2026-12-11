package com.lagcheck.domain.rules

/**
 * Decisão 175: onde o servidor do jogo roda para quem joga a partir do Brasil.
 *
 * Só entra jogo com FONTE OFICIAL conferida (`sourceUrl` + `checkedOn`). Sem fonte, sem entrada: o jogo segue
 * medido contra a referência regional e a tela nunca diz que aquela região é o servidor do jogo.
 * Quando o jogo não publica a cidade exata, `regionIds` traz o grupo da região (ex.: América do Norte) e a
 * pré-leitura (`regional-selection-1`) escolhe a mais próxima do grupo.
 *
 * Não altera score, veredito, thresholds nem `regional-selection-1`: só reduz as regiões candidatas.
 * Espelho: `GameRegionScope.swift` (iOS) e `game-region-scope.ts` (site). Os três usam os mesmos vetores.
 */
data class GameRegionScopeEntry(
    val gameId: String,
    /** Ids AWS homologados que representam onde o jogo roda para o jogador no Brasil. */
    val regionIds: List<String>,
    val sourceUrl: String,
    /** Data (AAAA-MM-DD) em que a fonte oficial foi conferida. */
    val checkedOn: String
)

/** Candidatos já filtrados. `scoped` só é verdadeiro quando o escopo do jogo de fato restringiu a lista. */
data class ScopedCandidates<T>(val candidates: List<T>, val scoped: Boolean)

object GameRegionScope {
    const val VERSION = "game-region-scope-1"

    private val northAmerica = listOf("us-east-1", "us-east-2", "us-west-1", "us-west-2")

    val entries: List<GameRegionScopeEntry> = listOf(
        GameRegionScopeEntry(
            gameId = "fortnite",
            regionIds = listOf("sa-east-1"),
            sourceUrl = "https://www.epicgames.com/help/en-US/c-Category_Fortnite/c-Fortnite_Gameplay/where-are-fortnite-s-servers-located-a000084976",
            checkedOn = "2026-12-11"
        ),
        GameRegionScopeEntry(
            gameId = "valorant",
            regionIds = listOf("sa-east-1"),
            sourceUrl = "https://support-valorant.riotgames.com/hc/en-us/articles/360055678634-Server-Select",
            checkedOn = "2026-12-11"
        ),
        GameRegionScopeEntry(
            gameId = "league-of-legends",
            regionIds = listOf("sa-east-1"),
            sourceUrl = "https://technology.riotgames.com/news/leveling-networking-multi-game-future",
            checkedOn = "2026-12-11"
        ),
        // Servidores oficiais: América, Europa, Ásia e TW/HK/MO. Nenhum na América do Sul, e a cidade da América não
        // é publicada: grupo América do Norte, a mais próxima do grupo vence.
        GameRegionScopeEntry(
            gameId = "genshin-impact",
            regionIds = northAmerica,
            sourceUrl = "https://www.hoyolab.com/article/149534",
            checkedOn = "2026-12-11"
        )
    )

    /** As listas valem para o jogador no Brasil. Outro mercado nunca herda o escopo (ex.: jogador dos EUA). */
    const val MARKET = "BR"

    fun entryFor(gameId: String): GameRegionScopeEntry? = entries.firstOrNull { it.gameId == gameId }

    /**
     * Mantém só os candidatos das regiões do escopo do jogo. Sem escopo, ou se o escopo não cruzar com nenhum
     * candidato, devolve a lista inteira com `scoped = false` (nunca esvazia a medição nem inventa região).
     */
    fun <T> restrict(gameId: String, market: String, candidates: List<T>, regionOf: (T) -> String): ScopedCandidates<T> {
        if (market != MARKET) return ScopedCandidates(candidates, false)
        val entry = entryFor(gameId) ?: return ScopedCandidates(candidates, false)
        val kept = candidates.filter { regionOf(it) in entry.regionIds }
        return if (kept.isEmpty()) ScopedCandidates(candidates, false) else ScopedCandidates(kept, true)
    }
}
