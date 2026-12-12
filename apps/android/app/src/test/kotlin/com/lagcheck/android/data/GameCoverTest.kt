package com.lagcheck.android.data

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.CatalogGame
import java.io.File
import org.junit.Test

class GameCoverTest {
    private fun game(id: String) = CatalogGame(id, id, "Online", drawableResName = "")

    @Test fun sameGameAndAliasesUseTheSameIgdbImageAsIos() {
        val registry = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .map { it.resolve("apps/ios/Sources/NolaggyInfrastructure/SiteIgdbCoverRegistry.swift") }
            .first { it.isFile }.readText()
        val (catalog, aliases) = registry.split("private static let aliases:")
        fun entries(text: String) = Regex(""""([^"]+)": "([^"]+)"""").findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
        val covers = entries(catalog)
        assertThat(covers).containsKey("fortnite")
        val expected = covers + entries(aliases).mapValues { covers.getValue(it.value) }
        for ((id, image) in expected) {
            assertThat(GameCover.url(game(id))).isEqualTo("https://images.igdb.com/igdb/image/upload/t_cover_big/$image.jpg")
        }
    }

    @Test fun genericAndUnknownGamesNeverBorrowSomeoneElsesArt() {
        assertThat(GameCover.url(game("generic-gaming"))).isNull()
        assertThat(GameCover.url(game("unknown"))).isNull()
        val url = "https://images.igdb.com/igdb/image/upload/t_cover_big/coexample.jpg"
        assertThat(GameCover.url(game("igdb-42").copy(artworkUrl = url))).isEqualTo(url)
    }
}
