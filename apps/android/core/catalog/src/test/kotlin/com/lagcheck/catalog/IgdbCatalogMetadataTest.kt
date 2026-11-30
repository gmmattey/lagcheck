package com.lagcheck.catalog

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Decisão 159 (só Android e iOS): o catálogo pode ganhar um campo opcional
 * `igdb` por jogo. Estes testes garantem retrocompatibilidade total: um
 * catálogo legado (sem a chave) decodifica exatamente como antes, e um
 * catálogo malformado nesse campo nunca invalida o jogo nem o catálogo.
 */
class IgdbCatalogMetadataTest {

    @Test
    fun `catalogo legado sem a chave igdb decodifica com metadado nulo`() {
        val bytes = CatalogTestSupport.payload(games = CatalogTestSupport.defaultGame()).toByteArray()
        val payload = RemoteCatalogVerifier.decodeBundled(bytes)
        assertThat(payload.games.single().igdb).isNull()
    }

    @Test
    fun `catalogo enriquecido decodifica categoria, flags e candidatos de arte em ordem`() {
        val igdbJson = """{
            "igdbId": 1234,
            "slug": "arena-clash",
            "category": "Battle Royale",
            "isBaseGame": true,
            "networkMultiplayer": true,
            "artworkCandidates": [
                {"source": "igdb", "url": "https://images.igdb.com/igdb/image/upload/t_cover_big/abc.jpg"},
                {"source": "steam", "url": "https://cdn.akamai.steamstatic.com/steam/apps/730/library_600x900.jpg"}
            ]
        }""".trimIndent()
        val bytes = CatalogTestSupport.payload(games = CatalogTestSupport.defaultGame(igdb = igdbJson)).toByteArray()

        val igdb = requireNotNull(RemoteCatalogVerifier.decodeBundled(bytes).games.single().igdb)
        assertThat(igdb.igdbId).isEqualTo(1234)
        assertThat(igdb.slug).isEqualTo("arena-clash")
        assertThat(igdb.category).isEqualTo("Battle Royale")
        assertThat(igdb.isBaseGame).isEqualTo(true)
        assertThat(igdb.networkMultiplayer).isEqualTo(true)
        assertThat(igdb.artworkCandidates).hasSize(2)
        assertThat(igdb.artworkCandidates[0].source).isEqualTo("igdb")
        assertThat(igdb.artworkCandidates[1].source).isEqualTo("steam")
    }

    @Test
    fun `chave igdb malformada nunca invalida o jogo, so vira metadado nulo`() {
        val bytes = CatalogTestSupport.payload(
            games = CatalogTestSupport.defaultGame(igdb = """{"igdbId": "nao-e-numero"}""")
        ).toByteArray()
        val game = RemoteCatalogVerifier.decodeBundled(bytes).games.single()
        assertThat(game.igdb?.igdbId).isNull()
    }

    @Test
    fun `candidato de arte sem url ou source e descartado sem quebrar os demais`() {
        val igdbJson = """{
            "artworkCandidates": [
                {"source": "igdb"},
                {"source": "steam", "url": "https://cdn.akamai.steamstatic.com/steam/apps/730/library_600x900.jpg"}
            ]
        }""".trimIndent()
        val bytes = CatalogTestSupport.payload(games = CatalogTestSupport.defaultGame(igdb = igdbJson)).toByteArray()
        val igdb = requireNotNull(RemoteCatalogVerifier.decodeBundled(bytes).games.single().igdb)
        assertThat(igdb.artworkCandidates).hasSize(1)
        assertThat(igdb.artworkCandidates[0].source).isEqualTo("steam")
    }
}
