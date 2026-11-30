package com.lagcheck.android.data

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.QualityProfileId
import org.junit.Test

/**
 * Decisão 159 (só Android e iOS): cliente da rota `/v1/catalog/igdb` do
 * Worker `lagcheck-site`. Cobre o shape real observado no teste de fumaça em
 * produção (busca "fortnite"), além de falhas de rede/servidor silenciosas.
 */
class IgdbCatalogClientTest {

    private val realSearchResponseBody = """
        {
            "ok": true,
            "query": "fortnite",
            "count": 1,
            "results": [
                {
                    "igdbId": 1905,
                    "slug": "fortnite",
                    "name": "Fortnite",
                    "category": "Battle Royale",
                    "isBaseGame": true,
                    "networkMultiplayer": true,
                    "allowlisted": true,
                    "platforms": ["Xbox Series X|S", "PlayStation 5", "PC (Microsoft Windows)"],
                    "artworkCandidates": [
                        {"source": "igdb", "url": "https://images.igdb.com/igdb/image/upload/t_cover_big/coda0c.jpg"}
                    ],
                    "source": "igdb"
                }
            ]
        }
    """.trimIndent()

    @Test
    fun `search parseia o shape real retornado pelo Worker em producao`() {
        val transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=fortnite" to IgdbCatalogHttpResponse(200, realSearchResponseBody)
        ))
        val client = IgdbCatalogClient(transport = transport)

        val results = client.search("fortnite")

        assertThat(results).hasSize(1)
        val entry = results.single()
        assertThat(entry.igdbId).isEqualTo(1905)
        assertThat(entry.slug).isEqualTo("fortnite")
        assertThat(entry.category).isEqualTo("Battle Royale")
        assertThat(entry.isBaseGame).isTrue()
        assertThat(entry.networkMultiplayer).isTrue()
        assertThat(entry.allowlisted).isTrue()
        assertThat(entry.platforms).contains("PlayStation 5")
        assertThat(entry.artworkCandidates).hasSize(1)
        assertThat(entry.artworkCandidates[0].source).isEqualTo("igdb")
    }

    @Test
    fun `getGame parseia a resposta de detalhe`() {
        val gameBody = """{"ok": true, "game": {"igdbId": 1905, "name": "Fortnite", "category": "Battle Royale", "isBaseGame": true, "networkMultiplayer": true, "allowlisted": true, "platforms": [], "artworkCandidates": []}}"""
        val transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/game/1905" to IgdbCatalogHttpResponse(200, gameBody)
        ))
        val client = IgdbCatalogClient(transport = transport)

        val entry = client.getGame(1905)

        assertThat(entry).isNotNull()
        assertThat(entry?.name).isEqualTo("Fortnite")
    }

    @Test
    fun `falha de rede, 503, 429 e payload malformado nunca lancam, so retornam vazio`() {
        val networkDown = IgdbCatalogClient(transport = FakeIgdbTransport(emptyMap()))
        assertThat(networkDown.search("fortnite")).isEmpty()
        assertThat(networkDown.getGame(1)).isNull()

        val serviceUnconfigured = IgdbCatalogClient(transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=x" to IgdbCatalogHttpResponse(503, """{"ok":false}""")
        )))
        assertThat(serviceUnconfigured.search("x")).isEmpty()

        val rateLimited = IgdbCatalogClient(transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=x" to IgdbCatalogHttpResponse(429, """{"ok":false}""")
        )))
        assertThat(rateLimited.search("x")).isEmpty()

        val malformed = IgdbCatalogClient(transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=x" to IgdbCatalogHttpResponse(200, "isso nao e json")
        )))
        assertThat(malformed.search("x")).isEmpty()
    }

    // Decisão 160: o Worker nunca classifica, só repassa os sinais; o cliente roda o
    // AutomaticProfileClassifier v1 localmente a partir deles.
    @Test
    fun `search classifica localmente a partir do bloco classification do Worker`() {
        val bodyWithClassification = """
            {
                "ok": true,
                "results": [
                    {
                        "igdbId": 242408,
                        "slug": "counter-strike-2",
                        "name": "Counter-Strike 2",
                        "category": "Shooter",
                        "isBaseGame": true,
                        "networkMultiplayer": true,
                        "allowlisted": true,
                        "platforms": ["PC (Microsoft Windows)"],
                        "artworkCandidates": [],
                        "classification": {
                            "genres": ["Shooter", "Tactical"],
                            "themes": ["Action", "Warfare"],
                            "keywords": ["competitive"],
                            "gameModes": ["Multiplayer"],
                            "playerPerspectives": ["First person"],
                            "franchises": [],
                            "onlineMax": 10,
                            "onlineCoop": true
                        },
                        "source": "igdb"
                    }
                ]
            }
        """.trimIndent()
        val transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=cs2" to IgdbCatalogHttpResponse(200, bodyWithClassification)
        ))
        val client = IgdbCatalogClient(transport = transport)

        val entry = client.search("cs2").single()

        assertThat(entry.classification.eligible).isTrue()
        assertThat(entry.classification.candidateProfiles).contains(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
    }

    // Achado do Camillo/Renan: platforms vem fora do bloco classification (é sinal de
    // apresentação desde a Decisão 159), mas também precisa chegar ao classificador — senão
    // o +10 de plataforma do AutomaticProfileClassifier nunca dispara em aparelho real.
    @Test
    fun `platforms do nivel do jogo chega ao classificador, nao so a lista de apresentacao`() {
        // Tactical (+50) + shooter/warfare (+25) = 75 sem plataforma nenhuma; adicionar uma
        // plataforma competitiva soma +10 a mais e muda a confiança reportada.
        val withoutPlatformBody = """
            {"ok": true, "results": [{"igdbId": 1, "name": "X", "category": "Shooter", "isBaseGame": true, "networkMultiplayer": true, "allowlisted": false, "platforms": [], "artworkCandidates": [],
                "classification": {"genres": ["tactical", "shooter"], "themes": ["warfare"], "keywords": [], "gameModes": [], "playerPerspectives": [], "franchises": [], "onlineMax": 10, "onlineCoop": true}}]}
        """.trimIndent()
        val withPlatformBody = """
            {"ok": true, "results": [{"igdbId": 2, "name": "X", "category": "Shooter", "isBaseGame": true, "networkMultiplayer": true, "allowlisted": false, "platforms": ["PlayStation 5"], "artworkCandidates": [],
                "classification": {"genres": ["tactical", "shooter"], "themes": ["warfare"], "keywords": [], "gameModes": [], "playerPerspectives": [], "franchises": [], "onlineMax": 10, "onlineCoop": true}}]}
        """.trimIndent()
        val without = IgdbCatalogClient(transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=a" to IgdbCatalogHttpResponse(200, withoutPlatformBody)
        ))).search("a").single()
        val with = IgdbCatalogClient(transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=b" to IgdbCatalogHttpResponse(200, withPlatformBody)
        ))).search("b").single()

        assertThat(without.classification.confidence).isEqualTo(75)
        assertThat(with.classification.confidence).isEqualTo(85)
    }

    @Test
    fun `classification ausente nunca derruba o parse, so fica inelegivel`() {
        val bodyWithoutClassification = """{"ok": true, "results": [{"igdbId": 1, "name": "Jogo Antigo", "category": "Shooter", "isBaseGame": true, "networkMultiplayer": true, "allowlisted": false, "platforms": [], "artworkCandidates": []}]}"""
        val transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=antigo" to IgdbCatalogHttpResponse(200, bodyWithoutClassification)
        ))
        val client = IgdbCatalogClient(transport = transport)

        val entry = client.search("antigo").single()

        assertThat(entry.classification.eligible).isFalse()
        assertThat(entry.classification.candidateProfiles).isEmpty()
    }

    @Test
    fun `search encoda o termo de busca na URL`() {
        val transport = FakeIgdbTransport(mapOf(
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=call+of+duty" to
                IgdbCatalogHttpResponse(200, """{"ok": true, "results": []}""")
        ))
        val client = IgdbCatalogClient(transport = transport)

        client.search("call of duty")

        assertThat(transport.requestedUrls).contains("https://lagcheck.signallq.com/v1/catalog/igdb/search?q=call+of+duty")
    }
}

private class FakeIgdbTransport(
    private val responses: Map<String, IgdbCatalogHttpResponse>
) : IgdbCatalogHttpTransport {
    val requestedUrls = mutableListOf<String>()

    override fun fetch(url: String): IgdbCatalogHttpResponse? {
        requestedUrls.add(url)
        return responses[url]
    }
}
