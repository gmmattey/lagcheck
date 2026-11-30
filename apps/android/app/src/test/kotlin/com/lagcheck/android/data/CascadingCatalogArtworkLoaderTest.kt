package com.lagcheck.android.data

import com.lagcheck.catalog.CatalogArtworkCandidate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * Decisão 159 (só Android e iOS): cascata IGDB → Steam → Apple, com fallback
 * silencioso para o próximo candidato e cache local com TTL. A arte autoral
 * final nunca é decidida aqui — isso é responsabilidade da UI.
 */
class CascadingCatalogArtworkLoaderTest {

    @Test
    fun `usa o primeiro candidato valido e ignora os seguintes`() {
        val transport = FakeArtworkTransport(
            mapOf("https://images.igdb.com/a.jpg" to ArtworkHttpResponse(200, "image/jpeg", byteArrayOf(1, 2, 3)))
        )
        val loader = CascadingCatalogArtworkLoader(tempDir(), transport)
        val result = loader.load(
            listOf(
                CatalogArtworkCandidate("igdb", "https://images.igdb.com/a.jpg"),
                CatalogArtworkCandidate("steam", "https://cdn.steamstatic.com/b.jpg")
            )
        )
        assertTrue(result is ArtworkFetchResult.Loaded)
        assertEquals("igdb", (result as ArtworkFetchResult.Loaded).source)
        assertArrayEquals(byteArrayOf(1, 2, 3), result.bytes)
        assertEquals("steam nunca deveria ser chamado", 0, transport.callsFor("https://cdn.steamstatic.com/b.jpg"))
    }

    @Test
    fun `cai para o proximo candidato quando o primeiro falha, silenciosamente`() {
        val transport = FakeArtworkTransport(
            mapOf(
                "https://images.igdb.com/missing.jpg" to null,
                "https://cdn.steamstatic.com/b.jpg" to ArtworkHttpResponse(200, "image/png", byteArrayOf(9, 9))
            )
        )
        val loader = CascadingCatalogArtworkLoader(tempDir(), transport)
        val result = loader.load(
            listOf(
                CatalogArtworkCandidate("igdb", "https://images.igdb.com/missing.jpg"),
                CatalogArtworkCandidate("steam", "https://cdn.steamstatic.com/b.jpg")
            )
        )
        assertTrue(result is ArtworkFetchResult.Loaded)
        assertEquals("steam", (result as ArtworkFetchResult.Loaded).source)
    }

    @Test
    fun `lista vazia ou todos os candidatos invalidos retornam Unavailable, nunca lancam`() {
        val loader = CascadingCatalogArtworkLoader(tempDir(), FakeArtworkTransport(emptyMap()))
        assertEquals(ArtworkFetchResult.Unavailable, loader.load(emptyList()))
        assertEquals(
            ArtworkFetchResult.Unavailable,
            loader.load(listOf(CatalogArtworkCandidate("igdb", "https://images.igdb.com/404.jpg")))
        )
    }

    @Test
    fun `rejeita URL nao https e mime type fora da allowlist sem cachear`() {
        val transport = FakeArtworkTransport(
            mapOf("https://images.igdb.com/html.jpg" to ArtworkHttpResponse(200, "text/html", byteArrayOf(1)))
        )
        val loader = CascadingCatalogArtworkLoader(tempDir(), transport)
        val result = loader.load(
            listOf(
                CatalogArtworkCandidate("igdb", "http://images.igdb.com/plain.jpg"),
                CatalogArtworkCandidate("igdb", "https://images.igdb.com/html.jpg")
            )
        )
        assertEquals(ArtworkFetchResult.Unavailable, result)
    }

    @Test
    fun `cache local evita nova chamada de rede dentro do TTL`() {
        val url = "https://images.igdb.com/cached.jpg"
        val transport = FakeArtworkTransport(mapOf(url to ArtworkHttpResponse(200, "image/jpeg", byteArrayOf(5))))
        val dir = tempDir()
        val loader = CascadingCatalogArtworkLoader(dir, transport)

        loader.load(listOf(CatalogArtworkCandidate("igdb", url)))
        assertEquals(1, transport.callsFor(url))

        loader.load(listOf(CatalogArtworkCandidate("igdb", url)))
        assertEquals("segunda chamada deveria usar o cache local", 1, transport.callsFor(url))
    }

    private fun tempDir() = Files.createTempDirectory("artwork-cache-test").toFile().also { it.deleteOnExit() }
}

private class FakeArtworkTransport(
    private val responses: Map<String, ArtworkHttpResponse?>
) : ArtworkHttpTransport {
    private val calls = mutableMapOf<String, Int>()

    override fun fetch(url: String): ArtworkHttpResponse? {
        calls[url] = (calls[url] ?: 0) + 1
        return responses[url]
    }

    fun callsFor(url: String): Int = calls[url] ?: 0
}
