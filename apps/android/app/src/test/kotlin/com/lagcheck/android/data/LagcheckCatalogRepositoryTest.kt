package com.lagcheck.android.data

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LagcheckCatalogRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val regions = listOf(
        "af-south-1", "ap-east-1", "ap-northeast-1", "ap-northeast-2", "ap-south-1", "ap-southeast-1", "ap-southeast-2",
        "ca-central-1", "eu-central-1", "eu-north-1", "eu-south-1", "eu-west-1", "eu-west-2", "eu-west-3",
        "me-south-1", "sa-east-1", "us-east-1", "us-east-2", "us-west-1", "us-west-2", "ap-northeast-3"
    )
    private fun beacons(host: (String) -> String = { "gamelift-ping.$it.api.aws" }) = regions.joinToString(",") {
        """{"id":"$it","label":{"pt-BR":"$it"},"probe":{"host":"${host(it)}","port":7770,"protocolKind":"gameLiftPing"}}"""
    }
    private fun game(id: String) =
        """{"id":"$id","igdbId":1,"name":"$id","platforms":["pc (microsoft windows)"],"isBaseGame":true,"networkMultiplayer":true,"onlineProof":"product_approval","profiles":["CASUAL_REALTIME"]}"""
    private fun page(vararg ids: String, cursor: String? = null, beaconJson: String = beacons()) =
        """{"schemaVersion":4,"revision":1,"beacons":[$beaconJson],"profiles":[{"id":"CASUAL_REALTIME","ruleVersion":"casual-realtime-2026.09.08.1"}],"games":[${ids.joinToString(",") { game(it) }}],"nextCursor":${cursor?.let { "\"$it\"" }}}"""

    private class Fake(var answer: (String, String?) -> CatalogHttpTransport.Response?) : CatalogHttpTransport {
        val urls = mutableListOf<String>()
        override fun fetch(url: String, etag: String?): CatalogHttpTransport.Response {
            urls += url
            return answer(url, etag) ?: throw java.io.IOException("sem rede")
        }
    }
    private fun ok(body: String, code: Int = 200) = CatalogHttpTransport.Response(code, body.toByteArray(), "\"e1\"")

    private var now = 1_000_000L
    private fun repository(transport: Fake, file: File = File(folder.root, "catalog-v2.json")) =
        LagcheckCatalogRepository(file, "http://x/v2/catalog", transport) { now }

    @Test fun firstOpenWithoutNetworkHasNoCatalogAtAll() {
        val repository = repository(Fake { _, _ -> null })
        assertThat(repository.cached()).isNull()
        assertThat(repository.refresh()).isNull()
        assertThat(repository.cached()).isNull()
    }

    @Test fun cacheLasts24HoursAndSurvivesRestartAndFailures() {
        val transport = Fake { _, _ -> ok(page("fortnite")) }
        assertThat(repository(transport).refresh()!!.page.games.map { it.id }).containsExactly("fortnite")

        now += 23 * 3600
        assertThat(repository(transport).refresh()).isNull()
        assertThat(transport.urls).hasSize(1)

        now += 2 * 3600
        transport.answer = { _, _ -> null }
        val offline = repository(transport)
        assertThat(offline.refresh()).isNull()
        assertThat(offline.cached()!!.page.games.map { it.id }).containsExactly("fortnite")

        transport.answer = { _, etag -> if (etag == "\"e1\"") ok("", 304) else null }
        assertThat(repository(transport).refresh()!!.fetchedAt).isEqualTo(now)
    }

    @Test fun invalidAnswerKeepsThePreviousCache() {
        val transport = Fake { _, _ -> ok(page("fortnite")) }
        val repository = repository(transport)
        repository.refresh()
        for (bad in listOf("<html>", page("x", beaconJson = beacons { "example.com" }))) {
            transport.answer = { _, _ -> ok(bad) }
            assertThat(repository.refresh(force = true)).isNull()
            assertThat(repository.cached()!!.page.games.map { it.id }).containsExactly("fortnite")
        }
    }

    @Test fun pagesPinnedGamesSearchAndLoadMore() {
        val transport = Fake { url, _ ->
            when {
                "/games/cs2" in url -> ok(page("cs2"))
                "/games/gone" in url -> ok("", 404)
                "/search" in url -> ok(page("valorant"))
                "cursor=c4" in url -> ok(page("p5"))
                "cursor=" in url -> url.substringAfter("cursor=c").toInt().let { ok(page("p${it + 1}", cursor = "c${it + 1}")) }
                else -> ok(page("p1", cursor = "c1"))
            }
        }
        val repository = repository(transport)
        val first = repository.refresh(pinned = setOf("cs2", "gone", "generic-gaming"))!!
        assertThat(first.page.games.map { it.id }).containsExactly("p1", "p2", "p3", "p4", "cs2").inOrder()
        assertThat(repository.loadMore()!!.page.games.map { it.id }).contains("p5")
        assertThat(repository.loadMore()).isNull()
        assertThat(repository.search("valo")!!.page.games.map { it.id }).contains("valorant")
        assertThat(repository.search("v")).isNull()
    }
}
