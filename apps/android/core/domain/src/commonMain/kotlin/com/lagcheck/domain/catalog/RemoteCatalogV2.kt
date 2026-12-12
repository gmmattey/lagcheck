package com.lagcheck.domain.catalog

import com.lagcheck.domain.model.IgdbClassificationSignals
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.rules.AutomaticProfileClassifierV2
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

/**
 * Catálogo remoto v2 (Decisão 177, `shared/catalog/CONTRATO_V2.md`). Android e iOS leem a resposta por aqui: nenhum
 * app tem lista local de jogos. `beacons` e `profiles` seguem o formato do `catalog-v3` e passam adiante como estão.
 */
@Serializable
data class CatalogArtworkV2(val cover: String? = null, val wide: String? = null)

@Serializable
data class CatalogRegionsV2(
    val confirmed: List<String> = emptyList(),
    val suggested: List<String> = emptyList(),
    /** Seletor manual: a estimativa só serve para quem está lá, nunca é sugerida a quem está fora. */
    val manual: Boolean = false
)

@Serializable
data class CatalogClassificationV2(
    val genres: List<String> = emptyList(),
    val themes: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val gameModes: List<String> = emptyList(),
    val playerPerspectives: List<String> = emptyList(),
    val franchises: List<String> = emptyList(),
    val onlineMax: Int? = null,
    val onlineCoop: Boolean? = null
)

@Serializable
data class RawCatalogGameV2(
    val id: String,
    val igdbId: Long,
    val name: String,
    val platforms: List<String> = emptyList(),
    val artwork: CatalogArtworkV2 = CatalogArtworkV2(),
    val isBaseGame: Boolean = false,
    val networkMultiplayer: Boolean = false,
    val onlineProof: String? = null,
    val profiles: List<String>? = null,
    val classification: CatalogClassificationV2 = CatalogClassificationV2(),
    val regions: CatalogRegionsV2 = CatalogRegionsV2()
)

@Serializable
data class RawCatalogPageV2(
    val schemaVersion: Int,
    val revision: Long,
    val beacons: JsonArray,
    val profiles: JsonArray,
    val games: List<RawCatalogGameV2>,
    val nextCursor: String? = null
)

/** Jogo já pronto para os apps: plataformas no vocabulário do catálogo, categoria e perfis decididos. */
@Serializable
data class CatalogGameV2(
    val id: String,
    val igdbId: Long,
    val name: String,
    val category: String,
    /** "iphone", "android", "playstation", "xbox", "pc", "nintendo". */
    val platformKeys: List<String>,
    /** Nunca vazio. Com mais de um, vale o mais rigoroso (Decisão 160). */
    val profileIds: List<String>,
    val coverUrl: String? = null,
    val wideUrl: String? = null,
    val confirmedRegions: List<String> = emptyList(),
    val suggestedRegions: List<String> = emptyList(),
    val manualRegion: Boolean = false
)

@Serializable
data class CatalogPageV2(
    val revision: Long,
    val beacons: JsonArray,
    val profiles: JsonArray,
    val games: List<CatalogGameV2>,
    val nextCursor: String? = null
)

/** Cache persistido no aparelho. */
@Serializable
data class CatalogCacheV2(val fetchedAt: Long, val etag: String? = null, val page: CatalogPageV2)

object RemoteCatalogV2 {
    const val SCHEMA_VERSION = 4
    const val MINIMUM_BEACONS = 20
    const val MAXIMUM_BYTES = 5 * 1024 * 1024
    /** Renovação do cache persistido (Decisão 177). */
    const val REFRESH_SECONDS = 24L * 60 * 60

    private val json = Json { ignoreUnknownKeys = true }
    private val idPattern = Regex("[a-z0-9][a-z0-9_-]{0,99}")
    private val imagePattern = Regex("https://images\\.igdb\\.com/igdb/image/upload/t_[a-z0-9_]+/[A-Za-z0-9_-]+\\.(jpg|png|webp)")

    fun encodeCache(cache: CatalogCacheV2): String = json.encodeToString(CatalogCacheV2.serializer(), cache)

    fun decodeCache(text: String): CatalogCacheV2 = json.decodeFromString(CatalogCacheV2.serializer(), text)

    /** Lança em resposta fora do contrato: quem chama mantém o cache anterior. */
    fun parse(text: String): CatalogPageV2 {
        require(text.length <= MAXIMUM_BYTES) { "catálogo grande demais" }
        val raw = json.decodeFromString(RawCatalogPageV2.serializer(), text)
        require(raw.schemaVersion == SCHEMA_VERSION) { "schema do catálogo desconhecido" }
        require(raw.beacons.size >= MINIMUM_BEACONS) { "pontos de medição insuficientes" }
        require(raw.profiles.isNotEmpty()) { "catálogo sem perfis" }
        return CatalogPageV2(
            revision = raw.revision,
            beacons = raw.beacons,
            profiles = raw.profiles,
            games = raw.games.mapNotNull(::normalize).distinctBy { it.id },
            nextCursor = raw.nextCursor
        )
    }

    /** Jogo que não cumpre a regra ou não roda em plataforma do app fica fora; não derruba a página. */
    private fun normalize(game: RawCatalogGameV2): CatalogGameV2? {
        if (!idPattern.matches(game.id) || game.name.isBlank()) return null
        if (!game.isBaseGame || !game.networkMultiplayer) return null
        val platforms = platformKeys(game.platforms)
        if (platforms.isEmpty()) return null
        val profiles = game.profiles.orEmpty().filter { QualityProfileId.fromRaw(it) != null }.distinct()
            .ifEmpty { classify(game) ?: return null }
        return CatalogGameV2(
            id = game.id,
            igdbId = game.igdbId,
            name = game.name.trim(),
            category = category(game.classification),
            platformKeys = platforms,
            profileIds = profiles,
            coverUrl = game.artwork.cover?.takeIf(imagePattern::matches),
            wideUrl = game.artwork.wide?.takeIf(imagePattern::matches),
            confirmedRegions = game.regions.confirmed.distinct(),
            suggestedRegions = game.regions.suggested.distinct(),
            manualRegion = game.regions.manual
        )
    }

    private fun classify(game: RawCatalogGameV2): List<String>? {
        val c = game.classification
        val result = AutomaticProfileClassifierV2.classify(
            IgdbClassificationSignals(
                genres = c.genres, themes = c.themes, keywords = c.keywords, gameModes = c.gameModes,
                playerPerspectives = c.playerPerspectives,
                platforms = platformKeys(game.platforms).map { if (it == "iphone") "ios" else it },
                franchises = c.franchises, isBaseGame = game.isBaseGame,
                onlineMax = c.onlineMax, onlineCoop = c.onlineCoop, onlineProof = game.onlineProof
            )
        )
        return result.primaryProfile?.takeIf { result.eligible }?.let { listOf(it.rawValue) }
    }

    fun platformKeys(names: List<String>): List<String> = names.mapNotNull { raw ->
        val name = raw.lowercase()
        when {
            name == "android" -> "android"
            name == "ios" || "iphone" in name -> "iphone"
            "playstation" in name -> "playstation"
            "xbox" in name -> "xbox"
            "nintendo" in name || "switch" in name || name.startsWith("wii") -> "nintendo"
            name.startsWith("pc") || "windows" in name || name == "mac" || name == "linux" -> "pc"
            else -> null
        }
    }.distinct()

    /** Rótulo curto do tema ou modo principal, no vocabulário que o app já mostra. */
    fun category(c: CatalogClassificationV2): String {
        val words = (c.genres + c.themes + c.keywords + c.gameModes).map { it.lowercase() }
        fun has(vararg terms: String) = terms.any { term -> words.any { term in it } }
        return when {
            has("battle royale") -> "Battle Royale"
            has("moba") -> "MOBA"
            has("shooter") && has("tactical") -> "FPS Tático"
            has("shooter") -> "FPS"
            has("racing") -> "Corrida"
            has("sport") -> "Esportes"
            has("fighting") -> "Luta"
            has("mmo") || has("role-playing") -> "RPG"
            has("strategy") -> "Estratégia"
            has("survival") -> "Sobrevivência"
            else -> "Online"
        }
    }
}
