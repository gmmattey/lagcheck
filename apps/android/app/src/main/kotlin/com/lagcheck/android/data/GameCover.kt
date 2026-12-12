package com.lagcheck.android.data

import com.lagcheck.domain.model.CatalogGame

/** A capa vem do catálogo remoto (Decisão 177); o app não guarda lista de capas. */
internal object GameCover {
    fun url(game: CatalogGame): String? =
        game.artworkUrl?.takeIf { game.id != "generic-gaming" && it.startsWith("https://images.igdb.com/igdb/image/upload/") }

    /** Arte própria que acompanha o app, quando existe, para o widget e o cartão. Sem ela, vale a miniatura neutra. */
    fun localArtName(gameId: String): String = aliases[gameId] ?: "game_${gameId.replace('-', '_')}"

    private val aliases = mapOf(
        "call-of-duty-mobile" to "game_codm", "eafc" to "game_ea_fc", "pubg-mobile" to "game_pubg"
    )
}
