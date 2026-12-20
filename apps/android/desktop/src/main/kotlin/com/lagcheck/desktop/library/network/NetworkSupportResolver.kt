package com.lagcheck.desktop.library.network

import com.lagcheck.desktop.library.model.GameInfo
import com.lagcheck.desktop.library.model.GameModes
import com.lagcheck.desktop.library.model.GameNetworkSupport
import com.lagcheck.desktop.library.model.PcGame

/** Jogo do catálogo remoto disponível para o Check no PC. */
data class CatalogGame(val id: String, val name: String)

/**
 * Decide que tipo de diagnóstico um jogo recebe. Nada é adivinhado por trecho de título nem por tabela
 * fixa em código (Decisão 193): ou o jogo casa pelo nome normalizado com o catálogo remoto,
 * ou usa os modos de jogo declarados pela própria loja para reconhecer jogos exclusivamente solo,
 * ou recebe só o diagnóstico geral.
 */
class NetworkSupportResolver(
    private val catalog: () -> List<CatalogGame>,
    private val regionLabel: (String) -> String? = { null },
) {
    fun resolve(game: PcGame, info: GameInfo? = null): GameNetworkSupport {
        val titleKey = TitleKey.of(game.title)
        if (titleKey.isNotEmpty()) {
            val match = catalog().firstOrNull { TitleKey.of(it.name) == titleKey }
            if (match != null) {
                return GameNetworkSupport.LagcheckSupported(match.id, regionLabel(match.id))
            }
        }
        if (info != null && isStrictlyOffline(info)) {
            return GameNetworkSupport.OfflineSingleplayer("Jogo solo, sem servidor para medir")
        }
        return GameNetworkSupport.GeneralConnectionOnly("Só conexão geral")
    }

    private fun isStrictlyOffline(info: GameInfo): Boolean =
        GameModes.SINGLEPLAYER in info.modes &&
            !info.isOnline &&
            GameModes.MULTIPLAYER !in info.modes &&
            GameModes.COOP !in info.modes

    companion object {
        /** Tudo vira conexão geral: usado quando não há catálogo carregado. */
        val NONE = NetworkSupportResolver(catalog = { emptyList() })
    }
}

/** Normaliza título para comparação: sem símbolos, acentos de marca registrada, espaços ou caixa. */
object TitleKey {
    fun of(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }
}
