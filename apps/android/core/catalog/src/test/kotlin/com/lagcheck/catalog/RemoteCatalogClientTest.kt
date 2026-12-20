package com.lagcheck.catalog

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class RemoteCatalogClientTest {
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

    private class FakeTransport(
        var answer: (String, String?) -> RemoteCatalogTransport.Response?
    ) : RemoteCatalogTransport {
        val requests = mutableListOf<Pair<String, String?>>()

        override fun fetch(url: String, etag: String?): RemoteCatalogTransport.Response {
            requests += url to etag
            return answer(url, etag) ?: throw IOException("sem rede")
        }
    }

    private fun ok(body: String, code: Int = 200, etag: String? = "\"e1\"") =
        RemoteCatalogTransport.Response(code, body.toByteArray(), etag)

    private var now = 1_000_000L

    private fun androidStyleClient(
        transport: FakeTransport,
        file: File = File(folder.root, "catalog-v2.json"),
        initialPages: Int = RemoteCatalogClient.DEFAULT_INITIAL_PAGES,
        maxCachedGames: Int = RemoteCatalogClient.DEFAULT_MAXIMUM_CACHED_GAMES,
        pageFailurePolicy: PageFailurePolicy = PageFailurePolicy.ABORT_AND_KEEP_PREVIOUS
    ) = RemoteCatalogClient(
        cacheFile = file,
        baseUrl = "http://x/v2/catalog",
        transport = transport,
        initialPages = initialPages,
        maxCachedGames = maxCachedGames,
        pageFailurePolicy = pageFailurePolicy,
        nowSeconds = { now }
    )

    private fun fullClient(
        transport: FakeTransport,
        file: File = File(folder.root, "catalog-v2.json")
    ) = RemoteCatalogClient.fullCatalog(
        cacheFile = file,
        baseUrl = "http://x/v2/catalog",
        transport = transport,
        nowSeconds = { now }
    )

    @Test fun fullCatalogDownloadsAllPagesUntilNextCursorIsNullWithoutPinnedRequests() {
        val transport = FakeTransport { url, _ ->
            when {
                "cursor=c1" in url -> ok(page("p2", cursor = "c2"))
                "cursor=c2" in url -> ok(page("p3", cursor = "c3"))
                "cursor=c3" in url -> ok(page("p4", cursor = "c4"))
                "cursor=c4" in url -> ok(page("p5", cursor = "c5"))
                "cursor=c5" in url -> ok(page("p6", cursor = null))
                else -> ok(page("p1", cursor = "c1"))
            }
        }
        val client = fullClient(transport)

        val result = client.refresh(pinned = setOf("cs2", "valorant"))!!
        assertThat(result.page.games.map { it.id }).containsExactly("p1", "p2", "p3", "p4", "p5", "p6").inOrder()
        assertThat(result.page.nextCursor).isNull()
        assertThat(transport.requests.none { "/games/cs2" in it.first || "/games/valorant" in it.first }).isTrue()
        assertThat(fullClient(transport).cached()!!.page.games.map { it.id })
            .containsExactly("p1", "p2", "p3", "p4", "p5", "p6").inOrder()
    }

    @Test fun fullCatalogAbortsAndDoesNotWritePartialCacheWhenMiddlePageFails() {
        val file = File(folder.root, "nested/catalog-v2.json")
        val transport = FakeTransport { url, _ ->
            when {
                "cursor=c1" in url -> ok(page("p2", cursor = "c2"))
                "cursor=c2" in url -> null
                else -> ok(page("p1", cursor = "c1"))
            }
        }

        assertThat(fullClient(transport, file).refresh()).isNull()
        assertThat(file.exists()).isFalse()
        assertThat(fullClient(transport, file).cached()).isNull()
    }

    @Test fun fullCatalogKeepsPreviousCompleteCacheWhenAnyPageFailsOrIsInvalid() {
        val file = File(folder.root, "catalog-v2.json")
        val transport = FakeTransport { url, _ ->
            if ("cursor=c1" in url) ok(page("old2", cursor = null))
            else ok(page("old1", cursor = "c1"), etag = "\"e-old\"")
        }
        assertThat(fullClient(transport, file).refresh()!!.page.games.map { it.id })
            .containsExactly("old1", "old2").inOrder()

        now += 25 * 3600
        transport.answer = { url, _ ->
            when {
                "cursor=c1" in url -> ok(page("new2", cursor = "c2"))
                "cursor=c2" in url -> ok(page("bad", beaconJson = beacons { "evil.example.com" }))
                else -> ok(page("new1", cursor = "c1"), etag = "\"e-new\"")
            }
        }

        assertThat(fullClient(transport, file).refresh()).isNull()
        val persisted = fullClient(transport, file).cached()!!
        assertThat(persisted.page.games.map { it.id }).containsExactly("old1", "old2").inOrder()
        assertThat(persisted.etag).isEqualTo("\"e-old\"")
    }

    @Test fun fullCatalogAccepts304OnlyWhenDiskCacheIsAlreadyComplete() {
        val file = File(folder.root, "catalog-v2.json")
        val transport = FakeTransport { url, etag ->
            when {
                etag == "\"e-complete\"" -> ok("", code = 304, etag = "\"e-complete\"")
                "cursor=c1" in url -> ok(page("p2", cursor = null))
                else -> ok(page("p1", cursor = "c1"), etag = "\"e-complete\"")
            }
        }
        assertThat(fullClient(transport, file).refresh()!!.fetchedAt).isEqualTo(1_000_000L)

        now += 25 * 3600
        val refreshed = fullClient(transport, file).refresh()!!
        assertThat(refreshed.fetchedAt).isEqualTo(now)
        assertThat(refreshed.page.games.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(transport.requests.last().second).isEqualTo("\"e-complete\"")
    }

    @Test fun fullCatalogForcesReloadWithoutEtagWhenDiskCacheIsPartial() {
        val file = File(folder.root, "catalog-v2.json")
        val seedTransport = FakeTransport { _, _ -> ok(page("partial1", cursor = "c1"), etag = "\"e-partial\"") }
        androidStyleClient(seedTransport, file, initialPages = 1).refresh()!!
        assertThat(fullClient(seedTransport, file).cached()!!.page.nextCursor).isEqualTo("c1")

        // Mesmo dentro das 24 h e com servidor que responderia 304 ao ETag parcial, força carga inteira sem ETag.
        now += 60
        val reloadTransport = FakeTransport { url, etag ->
            when {
                etag != null -> ok("", code = 304, etag = etag)
                "cursor=c1" in url -> ok(page("full2", cursor = null))
                else -> ok(page("full1", cursor = "c1"), etag = "\"e-full\"")
            }
        }

        val full = fullClient(reloadTransport, file).refresh()!!
        assertThat(reloadTransport.requests.first().second).isNull()
        assertThat(full.page.nextCursor).isNull()
        assertThat(full.page.games.map { it.id }).containsExactly("full1", "full2").inOrder()
        assertThat(full.etag).isEqualTo("\"e-full\"")
    }

    @Test fun fullCatalogRejects304IfTransportIgnoresNullEtagOverPartialCache() {
        val file = File(folder.root, "catalog-v2.json")
        val seedTransport = FakeTransport { _, _ -> ok(page("partial1", cursor = "c1"), etag = "\"e-partial\"") }
        androidStyleClient(seedTransport, file, initialPages = 1).refresh()!!

        now += 60
        val broken304Transport = FakeTransport { _, _ -> ok("", code = 304, etag = "\"e-partial\"") }
        assertThat(fullClient(broken304Transport, file).refresh()).isNull()
        val cached = fullClient(broken304Transport, file).cached()!!
        assertThat(cached.fetchedAt).isEqualTo(1_000_000L)
        assertThat(cached.page.nextCursor).isEqualTo("c1")
    }

    @Test fun partialModeAccepts304AndRespectsInitialPagesPinnedAndMaxCachedGames() {
        val transport = FakeTransport { url, etag ->
            when {
                etag == "\"e1\"" -> ok("", code = 304, etag = "\"e1\"")
                "/games/cs2" in url -> ok(page("cs2"))
                "/games/gone" in url -> ok("", code = 404)
                "/search" in url -> ok(page("valorant"))
                "cursor=c1" in url -> ok(page("p2", cursor = "c2"))
                "cursor=c2" in url -> ok(page("p3", cursor = null))
                else -> ok(page("p1", cursor = "c1"), etag = "\"e1\"")
            }
        }
        val client = androidStyleClient(transport, initialPages = 2, maxCachedGames = 4)

        val first = client.refresh(pinned = setOf("cs2", "gone", "generic-gaming"))!!
        assertThat(first.page.games.map { it.id }).containsExactly("p1", "p2", "cs2").inOrder()
        assertThat(first.page.nextCursor).isEqualTo("c2")

        now += 25 * 3600
        assertThat(client.refresh()!!.fetchedAt).isEqualTo(now)
        assertThat(client.loadMore()!!.page.games.map { it.id }).containsExactly("p1", "p2", "cs2", "p3").inOrder()
        // maxCachedGames = 4 limita a inclusão adicional sem quebrar o cache.
        assertThat(client.search("valo")!!.page.games.map { it.id }).containsExactly("p1", "p2", "cs2", "p3").inOrder()
    }

    @Test fun keepCollectedPagesPolicyPreservesFetchedPagesWhenLaterPageFails() {
        val transport = FakeTransport { url, _ ->
            when {
                "cursor=c1" in url -> ok(page("p2", cursor = "c2"))
                "cursor=c2" in url -> null
                else -> ok(page("p1", cursor = "c1"))
            }
        }
        val client = androidStyleClient(
            transport = transport,
            initialPages = 4,
            pageFailurePolicy = PageFailurePolicy.KEEP_COLLECTED_PAGES
        )

        val partial = client.refresh()!!
        assertThat(partial.page.games.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(partial.page.nextCursor).isEqualTo("c2")
    }

    @Test fun repeatingCursorAbortsAndPreservesPreviousCache() {
        val file = File(folder.root, "catalog-v2.json")
        val transport = FakeTransport { _, _ -> ok(page("old", cursor = null), etag = "\"e-old\"") }
        fullClient(transport, file).refresh()!!

        now += 25 * 3600
        transport.answer = { _, _ -> ok(page("loop", cursor = "same"), etag = "\"e-loop\"") }
        assertThat(fullClient(transport, file).refresh()).isNull()
        assertThat(fullClient(transport, file).cached()!!.page.games.map { it.id }).containsExactly("old")
    }

    @Test fun fullModeWithKeepCollectedPolicyIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            RemoteCatalogClient(
                cacheFile = File(folder.root, "catalog-v2.json"),
                pageFailurePolicy = PageFailurePolicy.KEEP_COLLECTED_PAGES,
                requireCompleteCache = true
            )
        }
    }
}
