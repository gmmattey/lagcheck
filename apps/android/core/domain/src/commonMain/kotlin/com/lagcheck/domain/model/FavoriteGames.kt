package com.lagcheck.domain.model

/** Acesso Rápido em ordem de inclusão. Uma nova escolha nunca substitui outra automaticamente. */
class FavoriteGames private constructor(val ids: List<String>) {
    operator fun contains(id: String) = id in ids

    fun toggle(id: String): FavoriteGames =
        when {
            id in ids -> FavoriteGames(ids - id)
            id.isBlank() || id == "generic-gaming" || ids.size >= MAX -> this
            else -> FavoriteGames(listOf(id) + ids)
        }

    /** Favoritos que ainda existem na prateleira, na ordem salva. */
    fun resolve(shelf: List<CatalogGame>): List<CatalogGame> {
        val byId = shelf.associateBy { it.id }
        return ids.mapNotNull(byId::get)
    }

    fun serialize(): String = ids.joinToString(SEPARATOR)

    companion object {
        const val MAX = 3
        private const val SEPARATOR = ","
        val EMPTY = FavoriteGames(emptyList())

        fun parse(raw: String?): FavoriteGames =
            FavoriteGames(raw.orEmpty().split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() && it != "generic-gaming" }.distinct().take(MAX))
    }
}
