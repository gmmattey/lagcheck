package com.lagcheck.domain.model

/**
 * Decisão 160 (só Android e iOS): sinais brutos do IGDB usados para classificar
 * um jogo elegível em um ou mais `QualityProfileId` candidatos. Nunca contém
 * `profileID`, rota ou qualquer dado de medição — isso é exclusividade do
 * catálogo de medição (`catalog-v3`).
 *
 * Todos os campos de texto (`genres`, `themes`, `keywords`, `gameModes`,
 * `playerPerspectives`, `franchises`, `onlineProof`) devem chegar já normalizados em
 * minúsculas pelo chamador (Worker/cliente) — o classificador normaliza de
 * novo defensivamente antes de comparar, para nunca depender silenciosamente
 * dessa convenção (achado da revisão do Renan em 29/11/2026).
 */
data class IgdbClassificationSignals(
    val genres: List<String> = emptyList(),
    val themes: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val gameModes: List<String> = emptyList(),
    val playerPerspectives: List<String> = emptyList(),
    val platforms: List<String> = emptyList(),
    val franchises: List<String> = emptyList(),
    val isBaseGame: Boolean,
    val onlineMax: Int? = null,
    val onlineCoop: Boolean? = null,
    /**
     * Prova explícita de multiplayer online enviada pelo catálogo remoto v2
     * (ex.: `igdb_mmo_battle_royale`, `multiplayer_modes` ou categoria online
     * da Steam). Opcional: ignorada pela v1 e aceita pela v2.
     */
    val onlineProof: String? = null
)

/**
 * Resultado do `AutomaticProfileClassifier` (Decisão 160). Nunca decide
 * sozinho um perfil único sem confiança suficiente — quando `candidateProfiles`
 * tem mais de um valor, a avaliação de prontidão precisa considerar todos e
 * usar o resultado mais rigoroso (regra de segurança da Decisão 160, item 2).
 */
data class AutomaticProfileClassification(
    val eligible: Boolean,
    val candidateProfiles: Set<QualityProfileId>,
    /**
     * Palpite informativo de qual perfil é mais provável — nunca autoriza
     * ignorar os demais `candidateProfiles`. `null` quando não há nenhum
     * sinal positivo de nenhum perfil (ambiguidade total). A avaliação de
     * prontidão (próxima fatia) sempre precisa considerar TODOS os
     * `candidateProfiles`, nunca só o `primaryProfile` (achado da revisão do
     * Renan em 29/11/2026: expor isso explicitamente, sem virar atalho).
     */
    val primaryProfile: QualityProfileId?,
    val confidence: Int,
    val classifierVersion: String,
    val evidenceDigest: String
) {
    /** Perfil único só quando há exatamente um candidato — nunca inferido por "o maior score". */
    val singleProfile: QualityProfileId?
        get() = candidateProfiles.singleOrNull()
}
