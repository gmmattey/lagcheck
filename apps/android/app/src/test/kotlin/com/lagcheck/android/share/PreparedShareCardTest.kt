package com.lagcheck.android.share

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PreparedShareCardTest {
    @Test
    fun cacheKeyIsStableForTheSameSnapshotAndDistinctForARetest() {
        val first = snapshot("18")
        assertThat(snapshot("18").cacheKey).isEqualTo(first.cacheKey)
        assertThat(snapshot("19").cacheKey).isNotEqualTo(first.cacheKey)
        assertThat(snapshot("18", locale = "en", identity = "1001").cacheKey).isNotEqualTo(first.cacheKey)
        assertThat(PreparedShareCard.digest(snapshot("18").cacheKey)).isEqualTo(PreparedShareCard.digest(first.cacheKey))
    }

    @Test fun coverAndRevisionChangeTheFileIdentity() {
        val original = snapshot("18")
        val cover = original.copy(artworkUrl = "https://images.igdb.com/igdb/image/upload/t_cover_big/cod8u8.jpg")
        assertThat(cover.scene().artworkUrl).isEqualTo(cover.artworkUrl)
        assertThat(cover.cacheKey).isNotEqualTo(original.cacheKey)
        assertThat(cover.copy(artworkRevision = "next").cacheKey).isNotEqualTo(cover.cacheKey)
    }

    private fun snapshot(ping: String, locale: String = "pt-BR", identity: String = "1000") = PreparedShareCardSnapshot(
        gameName = "Valorant", artDrawableName = "game_valorant", tone = ShareTone.READY,
        headline = "PRONTO PARA RANKED", regionName = "São Paulo",
        metrics = listOf(ShareMetric(ShareMetricKind.PING, ping, "ms", ping.toDouble())), localeTag = locale, measurementIdentity = identity
    )
}
