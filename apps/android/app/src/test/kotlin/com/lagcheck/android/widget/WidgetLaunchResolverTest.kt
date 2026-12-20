package com.lagcheck.android.widget

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.ExternalEquipmentLink
import com.lagcheck.domain.model.OfficialGameCatalog
import com.lagcheck.session.CheckMode
import org.junit.Test

class WidgetLaunchResolverTest {

    private val remoteGame = CatalogGame(
        id = "remote-game",
        name = "Remote Game",
        category = "Online",
        platforms = listOf("PC", "PlayStation"),
        drawableResName = "game_remote_game",
        artworkUrl = "https://images.igdb.com/igdb/image/upload/t_cover_big/abc.jpg",
        artworkRevision = "999"
    )

    @Test
    fun `populated widget resolves generic gaming with console platform in complete mode`() {
        val resolution = WidgetLaunchResolver.resolvePopulated(
            gameId = OfficialGameCatalog.genericGaming.id,
            platform = "PlayStation",
            declaredExternalLink = ExternalEquipmentLink.ETHERNET.name,
            availableGames = listOf(remoteGame),
            catalogLoaded = true
        )

        assertThat(resolution).isEqualTo(
            WidgetLaunchResolution.Start(
                game = OfficialGameCatalog.genericGaming,
                platform = "PlayStation",
                declaredExternalLink = ExternalEquipmentLink.ETHERNET,
                mode = CheckMode.COMPLETE
            )
        )
    }

    @Test
    fun `populated widget forces complete mode and detects missing catalog or removed game`() {
        val ok = WidgetLaunchResolver.resolvePopulated(
            gameId = remoteGame.id,
            platform = "PC",
            declaredExternalLink = null,
            availableGames = listOf(remoteGame),
            catalogLoaded = true
        )
        assertThat((ok as WidgetLaunchResolution.Start).mode).isEqualTo(CheckMode.COMPLETE)

        val unavailable = WidgetLaunchResolver.resolvePopulated(
            gameId = remoteGame.id,
            platform = "PC",
            declaredExternalLink = null,
            availableGames = emptyList(),
            catalogLoaded = false
        )
        assertThat(unavailable).isEqualTo(WidgetLaunchResolution.CatalogUnavailable)

        val removed = WidgetLaunchResolver.resolvePopulated(
            gameId = "deleted-game",
            platform = "PC",
            declaredExternalLink = null,
            availableGames = listOf(remoteGame),
            catalogLoaded = true
        )
        assertThat(removed).isEqualTo(WidgetLaunchResolution.GameRemovedFromCatalog)
    }

    @Test
    fun `default widget launch respects defaultCheckMode and falls back to generic gaming`() {
        val quickDefault = WidgetLaunchResolver.resolveDefault(
            availableGames = emptyList(),
            selectedGameId = null,
            selectedPlatform = null,
            declaredExternalLink = null,
            defaultCheckMode = CheckMode.QUICK,
            preferredPlatformOf = { "PC" }
        )
        assertThat(quickDefault.game).isEqualTo(OfficialGameCatalog.genericGaming)
        assertThat(quickDefault.platform).isEqualTo("Mobile")
        assertThat(quickDefault.mode).isEqualTo(CheckMode.QUICK)

        val selectedGame = WidgetLaunchResolver.resolveDefault(
            availableGames = listOf(remoteGame),
            selectedGameId = remoteGame.id,
            selectedPlatform = "Xbox",
            declaredExternalLink = ExternalEquipmentLink.WIFI,
            defaultCheckMode = CheckMode.COMPLETE,
            preferredPlatformOf = { "PC" }
        )
        assertThat(selectedGame.game).isEqualTo(remoteGame)
        assertThat(selectedGame.platform).isEqualTo("PC")
        assertThat(selectedGame.mode).isEqualTo(CheckMode.COMPLETE)
    }
}
