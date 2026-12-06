package com.lagcheck.android.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ExpandedIgdbCatalogRepositoryTest {
    private val valid = """
        {"schemaVersion":1,"revision":1,"results":[{
          "igdbId":72,"slug":"portal-2","name":"Portal 2","category":"Online",
          "isBaseGame":true,"networkMultiplayer":true,"allowlisted":false,
          "platforms":["pc (microsoft windows)"],
          "artworkCandidates":[{"source":"igdb","url":"https://images.igdb.com/igdb/image/upload/t_cover_big/co1rs4.jpg"}],
          "classification":{"onlineMax":2,"onlineCoop":true,"genres":["puzzle"],"themes":[],"keywords":[],"gameModes":["multiplayer"],"playerPerspectives":[],"franchises":[]}
        }]}
    """.trimIndent()

    @Test fun `aceita somente entrada elegivel e mantem a classificacao local`() {
        val catalog = IgdbCatalogClient().parseExpandedPayload(valid)
        assertThat(catalog?.entries).hasSize(1)
        assertThat(catalog?.entries?.single()?.classification?.eligible).isTrue()
        assertThat(catalog?.entries?.single()?.classification?.candidateProfiles).isNotEmpty()
    }

    @Test fun `rejeita arte fora da origem e multiplayer sem prova`() {
        assertThat(IgdbCatalogClient().parseExpandedPayload(valid.replace("images.igdb.com", "example.com"))).isNull()
        assertThat(IgdbCatalogClient().parseExpandedPayload(valid.replace("\"onlineMax\":2", "\"onlineMax\":null").replace("\"onlineCoop\":true", "\"onlineCoop\":null"))).isNull()
    }

    @Test fun `classifica o recurso real e resolve os IDs antigos sem uma busca`() {
        val data = File("src/main/assets/expanded-v1.json").readText()
        val catalog = requireNotNull(IgdbCatalogClient().parseExpandedPayload(data))
        assertThat(catalog.entries.size).isAtLeast(89)
        assertThat(catalog.entries.all { it.classification.eligible }).isTrue()
        assertThat(catalog.legacyIds["igdb-portal-2"]).isEqualTo("igdb-72")
        assertThat(catalog.byId["igdb-72"]?.platforms).containsExactly("pc (microsoft windows)")
        assertThat(catalog.byId["igdb-55044"]?.platforms).containsExactly("android", "ios")
    }

    @Test fun `falha remota nao remove copia valida ou gera nova tentativa imediata`() {
        val dir = Files.createTempDirectory("expanded-offline").toFile()
        try {
            val cache = File(dir, "expanded.json").apply { writeText(valid) }
            var requests = 0
            val repo = ExpandedIgdbCatalogRepository(
                bundled = { valid.replace("\"revision\":1", "\"revision\":2").toByteArray() },
                cacheFile = cache,
                transport = object : IgdbCatalogHttpTransport {
                    override fun fetch(url: String): IgdbCatalogHttpResponse {
                        requests++
                        return IgdbCatalogHttpResponse(200, """{"schemaVersion":1,"revision":3,"results":[]}""")
                    }
                }
            )
            repeat(2) { assertThat(repo.syncIfNeeded(repo.loadLocal())).isNull() }
            assertThat(requests).isEqualTo(1)
            assertThat(repo.loadLocal()?.revision).isEqualTo(2)
            assertThat(cache.readText()).isEqualTo(valid)
            assertThat(IgdbCatalogClient().parseExpandedPayload(valid.replace("pc (microsoft windows)", "not-windows"))).isNull()
        } finally { dir.deleteRecursively() }
    }

    @Test fun `bundle mais novo prevalece sobre cache e cache novo pode atualizar`() {
        val dir = Files.createTempDirectory("expanded-igdb").toFile()
        try {
            val cache = File(dir, "expanded.json").apply { writeText(valid.replace("\"revision\":1", "\"revision\":2")) }
            val repo = ExpandedIgdbCatalogRepository(
                bundled = { valid.toByteArray() }, cacheFile = cache,
                transport = FixedExpandedTransport(200, valid.replace("\"revision\":1", "\"revision\":3"))
            )
            assertThat(repo.loadLocal()?.revision).isEqualTo(2)
            assertThat(repo.syncIfNeeded(repo.loadLocal())?.revision).isEqualTo(3)
            assertThat(repo.loadLocal()?.revision).isEqualTo(3)
        } finally { dir.deleteRecursively() }
    }
}

private class FixedExpandedTransport(private val status: Int, private val body: String) : IgdbCatalogHttpTransport {
    override fun fetch(url: String) = IgdbCatalogHttpResponse(status, body)
}
