package com.lagcheck.android.data

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.CatalogGame
import org.junit.Test

class GameCoverTest {
    private fun game(id: String, url: String? = null) =
        CatalogGame(id, id, "Online", drawableResName = "", artworkUrl = url)

    @Test fun onlyTheRemoteIgdbArtIsUsed() {
        val url = "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/coexample.jpg"
        assertThat(GameCover.url(game("fortnite", url))).isEqualTo(url)
        assertThat(GameCover.url(game("fortnite"))).isNull()
        assertThat(GameCover.url(game("fortnite", "https://exemplo.com/x.jpg"))).isNull()
        assertThat(GameCover.url(game("generic-gaming", url))).isNull()
    }
}
