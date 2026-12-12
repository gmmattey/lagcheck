package com.lagcheck.domain.model

/**
 * Representação de jogo do catálogo do Lagcheck (Decisões 18, 31, 56 e 66).
 * Alinhado 1:1 com o protótipo de alta fidelidade Open Design.
 */
data class CatalogGame(
    val id: String,
    val name: String,
    val category: String,
    val platforms: List<String> = listOf("PC"),
    val primaryRegion: String = "São Paulo (sa-east-1)",
    val drawableResName: String,
    val artworkUrl: String? = null,
    val artworkRevision: String = ""
) {
    val platformsFormatted: String
        get() = platforms.joinToString(" · ")
}

/**
 * Decisão 177: não existe lista de jogos no app nem no motor; o catálogo vem da rota remota.
 * Aqui fica só a referência neutra, que não é um jogo.
 */
object OfficialGameCatalog {
    /** Jogo neutro de referência regional (Decisões 49, 112 e 113). */
    val genericGaming = CatalogGame(
        id = "generic-gaming",
        name = "Conexão Geral",
        category = "Referência Regional",
        platforms = listOf("Mobile"),
        primaryRegion = "São Paulo (sa-east-1)",
        drawableResName = ""
    )
}
