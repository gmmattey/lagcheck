package com.lagcheck.session.ads

/** Superfícies Android autorizadas para Native Advanced (Decisão 96). */
enum class AdPlacement { HOME, HISTORY, GAMES, RESULT, XRAY }

/** Contexto avaliado pela política de anúncios. JVM puro: não conhece SDK nem UI. */
data class AdContext(
    /** Chave de build de publicidade. */
    val enabled: Boolean,
    /** `null` para Check, Detalhes, Configurações e demais telas excluídas. */
    val placement: AdPlacement?,
    /** Resultado do consentimento (UMP): sem isso não há requisição de anúncio. */
    val canRequestAds: Boolean,
    /** Há um check em andamento (pré-leitura, repouso, carga ou consentimento de dados móveis). */
    val measuring: Boolean
)

/** Native Advanced só nas cinco superfícies autorizadas, nunca durante Check ou sem UMP. */
object AdPolicy {
    fun shouldShowNative(context: AdContext): Boolean =
        context.enabled && context.placement != null && context.canRequestAds && !context.measuring
}

/** Uma janela por posição durante a vida do processo. O chamador fornece
 * tempo monotônico em milissegundos, nunca a data configurada no telefone. */
class NativeAdFrequency {
    private val lastRequest = mutableMapOf<AdPlacement, Long>()

    @Synchronized
    fun claim(placement: AdPlacement, nowMillis: Long): Boolean {
        val previous = lastRequest[placement]
        if (previous != null && nowMillis - previous < 5 * 60_000L) return false
        lastRequest[placement] = nowMillis
        return true
    }
}
