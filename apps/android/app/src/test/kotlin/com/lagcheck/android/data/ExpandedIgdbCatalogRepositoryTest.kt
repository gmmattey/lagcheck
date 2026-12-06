package com.lagcheck.android.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlinx.serialization.json.*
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

    @Test fun `novos jogos persistem ao reabrir offline sem alterar o aplicativo`() {
        val dir = Files.createTempDirectory("catalog-update").toFile()
        try {
            val remote = File("src/main/assets/expanded-v1.json").readText()
            val root = Json.parseToJsonElement(remote).jsonObject
            val games = root.getValue("results").jsonArray
            val count = games.size
            assertThat(count).isGreaterThan(89)
            val priorIds = setOf(
                72, 124, 333, 527, 1369, 1381, 1879, 1881, 1907, 2165,
                2903, 3019, 3042, 3225, 3278, 5551, 5574, 5587, 5973, 6292,
                7046, 7291, 7504, 7878, 8255, 8372, 9527, 9667, 11064, 11247,
                13205, 14758, 17000, 18158, 18853, 19554, 21623, 23975, 25076, 27082,
                27789, 28512, 28552, 55044, 55189, 65503, 65832, 90099, 101006, 103020,
                103301, 103341, 103380, 104967, 105049, 107215, 107262, 110474, 110846, 113108,
                113598, 117199, 125166, 127346, 127918, 130475, 133307, 133604, 133748, 134584,
                136993, 138590, 138592, 141547, 143613, 144465, 152061, 174897, 185258, 200165,
                202956, 228535, 248643, 294041, 317407, 325591, 338067, 348330, 349524
            )
            val old = JsonObject(root + mapOf(
                "revision" to JsonPrimitive(root.getValue("revision").jsonPrimitive.int - 1),
                "results" to JsonArray(games.filter { it.jsonObject.getValue("igdbId").jsonPrimitive.int in priorIds })
            ))
            val bundled = old.toString().toByteArray()
            fun repo(status: Int, body: String) = ExpandedIgdbCatalogRepository(
                bundled = { bundled }, cacheFile = File(dir, "catalog.json"),
                transport = FixedExpandedTransport(status, body)
            )
            val first = repo(200, remote)
            val local = requireNotNull(first.loadLocal())
            assertThat(local.entries).hasSize(89)
            val updated = requireNotNull(first.syncIfNeeded(local))
            assertThat(updated.entries).hasSize(count)
            assertThat(updated.byId.keys).containsAtLeastElementsIn(local.byId.keys)
            for (offline in listOf(repo(503, ""), repo(200, "{}"), repo(200, old.toString()))) {
                assertThat(offline.loadLocal()?.byId?.keys).isEqualTo(updated.byId.keys)
                assertThat(offline.syncIfNeeded(offline.loadLocal())).isNull()
                assertThat(offline.loadLocal()?.byId?.keys).isEqualTo(updated.byId.keys)
            }
        } finally { dir.deleteRecursively() }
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
