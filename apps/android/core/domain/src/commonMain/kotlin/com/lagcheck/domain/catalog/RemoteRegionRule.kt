package com.lagcheck.domain.catalog

import kotlinx.serialization.Serializable

/**
 * Decisão 177, regra `game-region-scope-4`: o teste começa sozinho com região confirmada ou quando a pessoa está
 * num continente onde o jogo tem servidor conhecido. Fora disso, ela escolhe antes. Escolha feita durante o teste
 * vale mais que Ajustes, que vale mais que as regiões do jogo.
 * Entre várias regiões candidatas continua valendo `regional-selection-1` (a mais próxima).
 */
@Serializable
data class RegionDecisionV3(
    /** `true`: mostrar o seletor antes de medir. `regionIds` é a estimativa sugerida (pode ser vazia). */
    val ask: Boolean,
    val regionIds: List<String>,
    /** "test", "settings", "confirmed", "remembered", "nearby" ou "ask". */
    val source: String
)

object RemoteRegionRule {
    const val VERSION = "game-region-scope-4"
    const val AUTOMATIC = "automatic"
    /** Valor lembrado quando a pessoa aceita a estimativa em vez de fixar uma região. */
    const val SUGGESTED = "suggested"

    fun decide(
        testChoice: String?,
        settingsRegion: String?,
        confirmed: List<String>,
        suggested: List<String>,
        remembered: String?,
        available: List<String>,
        nearArea: String? = null
    ): RegionDecisionV3 {
        val estimate = suggested.filter { it in available }
        fun fixed(choice: String?, source: String): RegionDecisionV3? = when {
            choice == null || choice == AUTOMATIC -> null
            choice == SUGGESTED -> estimate.takeIf { it.isNotEmpty() }?.let { RegionDecisionV3(false, it, source) }
            choice in available -> RegionDecisionV3(false, listOf(choice), source)
            else -> null
        }
        fixed(testChoice, "test")?.let { return it }
        fixed(settingsRegion, "settings")?.let { return it }
        val known = confirmed.filter { it in available }
        if (known.isNotEmpty()) return RegionDecisionV3(false, known, "confirmed")
        fixed(remembered, "remembered")?.let { return it }
        val here = estimate.filter { nearArea != null && RegionArea.of(it) == nearArea }
        if (here.isNotEmpty()) return RegionDecisionV3(false, here, "nearby")
        return RegionDecisionV3(true, estimate, "ask")
    }
}
