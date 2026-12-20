package com.lagcheck.android.widget

import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.ExternalEquipmentLink
import com.lagcheck.domain.model.OfficialGameCatalog
import com.lagcheck.session.CheckMode
import com.lagcheck.session.PlatformLabels

internal sealed interface WidgetLaunchResolution {
    data class Start(
        val game: CatalogGame,
        val platform: String,
        val declaredExternalLink: ExternalEquipmentLink?,
        val mode: CheckMode
    ) : WidgetLaunchResolution

    data object CatalogUnavailable : WidgetLaunchResolution
    data object GameRemovedFromCatalog : WidgetLaunchResolution
    data object InvalidPlatform : WidgetLaunchResolution
}

internal object WidgetLaunchResolver {
    fun resolvePopulated(
        gameId: String,
        platform: String,
        declaredExternalLink: String?,
        availableGames: List<CatalogGame>,
        catalogLoaded: Boolean
    ): WidgetLaunchResolution {
        val link = declaredExternalLink?.let {
            runCatching { ExternalEquipmentLink.valueOf(it) }.getOrNull()
        }
        if (PlatformLabels.isGenericGameId(gameId)) {
            if (!catalogLoaded) return WidgetLaunchResolution.CatalogUnavailable
            val resolvedPlatform = platform.takeIf { it.isNotBlank() } ?: "Mobile"
            return WidgetLaunchResolution.Start(
                game = OfficialGameCatalog.genericGaming,
                platform = resolvedPlatform,
                declaredExternalLink = link,
                mode = CheckMode.COMPLETE
            )
        }
        if (!catalogLoaded || availableGames.isEmpty()) {
            return WidgetLaunchResolution.CatalogUnavailable
        }
        val game = availableGames.firstOrNull { it.id == gameId }
            ?: return WidgetLaunchResolution.GameRemovedFromCatalog
        if (game.platforms.isNotEmpty() && platform !in game.platforms) {
            return WidgetLaunchResolution.InvalidPlatform
        }
        return WidgetLaunchResolution.Start(
            game = game,
            platform = platform,
            declaredExternalLink = link,
            mode = CheckMode.COMPLETE
        )
    }

    fun resolveDefault(
        availableGames: List<CatalogGame>,
        selectedGameId: String?,
        selectedPlatform: String?,
        declaredExternalLink: ExternalEquipmentLink?,
        defaultCheckMode: CheckMode,
        preferredPlatformOf: (CatalogGame) -> String
    ): WidgetLaunchResolution.Start {
        val targetGame = selectedGameId?.let { id -> availableGames.firstOrNull { it.id == id } }
            ?: availableGames.firstOrNull()
            ?: OfficialGameCatalog.genericGaming
        val targetPlatform = if (PlatformLabels.isGenericGameId(targetGame.id)) {
            "Mobile"
        } else {
            selectedPlatform?.takeIf { it in targetGame.platforms } ?: preferredPlatformOf(targetGame)
        }
        return WidgetLaunchResolution.Start(
            game = targetGame,
            platform = targetPlatform,
            declaredExternalLink = declaredExternalLink,
            mode = defaultCheckMode
        )
    }
}
