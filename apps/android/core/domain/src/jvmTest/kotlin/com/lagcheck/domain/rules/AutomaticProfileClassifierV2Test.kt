package com.lagcheck.domain.rules

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.IgdbClassificationSignals
import com.lagcheck.domain.model.QualityProfileId
import org.junit.Test

/**
 * Vetores determinísticos do `AutomaticProfileClassifierV2` (`igdb-auto-classifier-v2`):
 * um único perfil por jogo elegível, Casual como perfil genérico e preservação da v1.
 */
class AutomaticProfileClassifierV2Test {

    private fun signals(
        genres: List<String> = emptyList(),
        themes: List<String> = emptyList(),
        keywords: List<String> = emptyList(),
        gameModes: List<String> = emptyList(),
        playerPerspectives: List<String> = emptyList(),
        platforms: List<String> = emptyList(),
        franchises: List<String> = emptyList(),
        isBaseGame: Boolean = true,
        onlineMax: Int? = null,
        onlineCoop: Boolean? = null,
        onlineProof: String? = null
    ) = IgdbClassificationSignals(
        genres = genres,
        themes = themes,
        keywords = keywords,
        gameModes = gameModes,
        playerPerspectives = playerPerspectives,
        platforms = platforms,
        franchises = franchises,
        isBaseGame = isBaseGame,
        onlineMax = onlineMax,
        onlineCoop = onlineCoop,
        onlineProof = onlineProof
    )

    @Test
    fun battleRoyaleResolvesToSingleBattleRoyaleCompetitiveProfile() {
        val result = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Shooter", "Simulator"),
                themes = listOf("Action", "Survival", "Sandbox", "Open world"),
                keywords = listOf("basketball", "3d", "construction", "driving", "crossover", "pve"),
                gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Split screen", "Battle Royale"),
                playerPerspectives = listOf("Third person"),
                platforms = listOf("PC (Microsoft Windows)", "Android"),
                onlineProof = "igdb_mmo_battle_royale"
            )
        )

        assertThat(result.eligible).isTrue()
        assertThat(result.singleProfile).isEqualTo(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
        assertThat(result.primaryProfile).isEqualTo(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
        assertThat(result.candidateProfiles).containsExactly(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
        assertThat(result.classifierVersion).isEqualTo("igdb-auto-classifier-v2")
    }

    @Test
    fun cs2TacticalShooterSignalsResolveToBattleRoyaleCompetitive() {
        val result = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Shooter", "Tactical"),
                themes = listOf("Action", "Warfare"),
                keywords = listOf("loot boxes", "terrorists", "competitve", "bombs"),
                gameModes = listOf("Single player", "Multiplayer"),
                playerPerspectives = listOf("First person"),
                platforms = listOf("PC (Microsoft Windows)", "Linux"),
                onlineCoop = true,
                onlineMax = 99
            )
        )

        assertThat(result.eligible).isTrue()
        assertThat(result.singleProfile).isEqualTo(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
        assertThat(result.candidateProfiles).containsExactly(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
    }

    @Test
    fun valorantTacticalShooterSignalsResolveToBattleRoyaleCompetitive() {
        val result = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Shooter", "Tactical"),
                themes = listOf("Action", "Fantasy", "Science fiction"),
                keywords = listOf("class-based", "cartoon graphics", "free-to-play", "kill feed", "voice chat"),
                gameModes = listOf("Multiplayer"),
                playerPerspectives = listOf("First person"),
                platforms = listOf("PC (Microsoft Windows)", "PlayStation 5", "Xbox Series X|S"),
                onlineCoop = true,
                onlineMax = 10
            )
        )

        assertThat(result.eligible).isTrue()
        assertThat(result.singleProfile).isEqualTo(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
        assertThat(result.candidateProfiles).containsExactly(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
    }

    @Test
    fun mobaResolvesToSingleMobileRealtimeProfile() {
        val dota2 = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Strategy", "MOBA"),
                themes = listOf("Action", "Fantasy", "Warfare"),
                keywords = listOf("ghosts", "bloody", "magic", "grinding"),
                gameModes = listOf("Multiplayer", "Co-operative"),
                platforms = listOf("PC (Microsoft Windows)", "Linux"),
                onlineMax = 10
            )
        )

        assertThat(dota2.eligible).isTrue()
        assertThat(dota2.singleProfile).isEqualTo(QualityProfileId.MOBILE_REALTIME)
        assertThat(dota2.candidateProfiles).containsExactly(QualityProfileId.MOBILE_REALTIME)
    }

    @Test
    fun mobaWithShooterAndCompetitiveKeywordStillResolvesToMobileRealtime() {
        val brawlStars = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Shooter", "Strategy", "MOBA"),
                themes = listOf("Action"),
                keywords = listOf("competitive", "brawler", "twin stick"),
                gameModes = listOf("Multiplayer", "Co-operative"),
                platforms = listOf("iOS", "Android"),
                onlineMax = 6
            )
        )

        assertThat(brawlStars.eligible).isTrue()
        assertThat(brawlStars.singleProfile).isEqualTo(QualityProfileId.MOBILE_REALTIME)
    }

    @Test
    fun mobileOnlyRealtimeGameResolvesToMobileRealtime() {
        val clashRoyale = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Real Time Strategy (RTS)", "Strategy", "Tactical", "Card & Board Game"),
                themes = listOf("Action", "Fantasy"),
                keywords = listOf("tower defense", "medieval", "deck-building", "auto battler"),
                gameModes = listOf("Multiplayer"),
                platforms = listOf("iOS", "Android"),
                onlineMax = 2
            )
        )

        assertThat(clashRoyale.eligible).isTrue()
        assertThat(clashRoyale.singleProfile).isEqualTo(QualityProfileId.MOBILE_REALTIME)
        assertThat(clashRoyale.candidateProfiles).containsExactly(QualityProfileId.MOBILE_REALTIME)
    }

    @Test
    fun mobileOnlyBattleRoyaleRespectsPrecedenceOrderAndResolvesToBattleRoyaleCompetitive() {
        val freeFire = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Shooter", "Strategy"),
                themes = listOf("Action"),
                keywords = listOf("battle royales"),
                gameModes = listOf("Multiplayer", "Battle Royale"),
                platforms = listOf("iOS", "Android")
            )
        )

        assertThat(freeFire.eligible).isTrue()
        assertThat(freeFire.singleProfile).isEqualTo(QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
    }

    @Test
    fun mobileOnlyTurnBasedGameFallsBackToCasualRealtime() {
        val turnBased = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Turn-based strategy (TBS)", "Strategy"),
                themes = listOf("Fantasy"),
                platforms = listOf("iOS", "Android"),
                onlineMax = 4
            )
        )

        assertThat(turnBased.eligible).isTrue()
        assertThat(turnBased.singleProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
    }

    @Test
    fun sportGameResolvesToCasualRealtime() {
        val eaFc = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Simulator", "Sport"),
                themes = listOf("Non-fiction"),
                keywords = listOf("soccer", "football"),
                gameModes = listOf("Single player", "Multiplayer", "Co-operative"),
                platforms = listOf("PC (Microsoft Windows)", "PlayStation 5", "Xbox Series X|S"),
                onlineMax = 22
            )
        )

        assertThat(eaFc.eligible).isTrue()
        assertThat(eaFc.singleProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
        assertThat(eaFc.candidateProfiles).containsExactly(QualityProfileId.CASUAL_REALTIME)
    }

    @Test
    fun racingGameResolvesToCasualRealtime() {
        val racing = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Racing"),
                themes = listOf("Action"),
                gameModes = listOf("Single player", "Multiplayer"),
                platforms = listOf("PC (Microsoft Windows)", "Xbox Series X|S"),
                onlineMax = 12
            )
        )

        assertThat(racing.eligible).isTrue()
        assertThat(racing.singleProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
        assertThat(racing.candidateProfiles).containsExactly(QualityProfileId.CASUAL_REALTIME)
    }

    @Test
    fun cooperativeSandboxGameResolvesToCasualRealtime() {
        val minecraft = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Simulator", "Adventure", "Arcade"),
                themes = listOf("Action", "Fantasy", "Survival", "Sandbox", "Open world"),
                keywords = listOf("exploration", "crafting"),
                gameModes = listOf(
                    "Single player",
                    "Multiplayer",
                    "Co-operative",
                    "Split screen",
                    "Massively Multiplayer Online (MMO)"
                ),
                platforms = listOf("PC (Microsoft Windows)", "PlayStation 5", "Android", "iOS"),
                onlineCoop = true
            )
        )

        assertThat(minecraft.eligible).isTrue()
        assertThat(minecraft.singleProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
        assertThat(minecraft.candidateProfiles).containsExactly(QualityProfileId.CASUAL_REALTIME)
    }

    @Test
    fun gameWithoutGenreOrThemeSignalsResolvesToGenericCasualRealtime() {
        val noSignals = AutomaticProfileClassifierV2.classify(
            signals(
                onlineProof = "steam_online_category"
            )
        )

        assertThat(noSignals.eligible).isTrue()
        assertThat(noSignals.singleProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
        assertThat(noSignals.primaryProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
        assertThat(noSignals.candidateProfiles).containsExactly(QualityProfileId.CASUAL_REALTIME)
    }

    @Test
    fun onlineProofFromMmoGameModeOrSteamCategoryGrantsEligibility() {
        val mmoModeOnly = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Role-playing (RPG)"),
                gameModes = listOf("Massively Multiplayer Online (MMO)")
            )
        )
        val steamCategoryOnly = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Adventure"),
                onlineProof = "steam_online_pvp"
            )
        )

        assertThat(mmoModeOnly.eligible).isTrue()
        assertThat(mmoModeOnly.singleProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
        assertThat(steamCategoryOnly.eligible).isTrue()
        assertThat(steamCategoryOnly.singleProfile).isEqualTo(QualityProfileId.CASUAL_REALTIME)
    }

    @Test
    fun gameWithoutOnlineProofIsIneligible() {
        val withoutProof = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Shooter", "Tactical"),
                themes = listOf("Action", "Warfare"),
                gameModes = listOf("Single player", "Multiplayer", "Co-operative")
            )
        )
        val blankProofAndMaxOne = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Racing"),
                onlineMax = 1,
                onlineCoop = false,
                onlineProof = "   "
            )
        )
        val nonBaseGame = AutomaticProfileClassifierV2.classify(
            signals(
                genres = listOf("Shooter", "Tactical"),
                isBaseGame = false,
                onlineMax = 10,
                onlineProof = "igdb_mmo_battle_royale"
            )
        )

        assertThat(withoutProof.eligible).isFalse()
        assertThat(withoutProof.candidateProfiles).isEmpty()
        assertThat(withoutProof.primaryProfile).isNull()
        assertThat(withoutProof.singleProfile).isNull()
        assertThat(withoutProof.confidence).isEqualTo(0)

        assertThat(blankProofAndMaxOne.eligible).isFalse()
        assertThat(blankProofAndMaxOne.candidateProfiles).isEmpty()

        assertThat(nonBaseGame.eligible).isFalse()
        assertThat(nonBaseGame.candidateProfiles).isEmpty()
    }

    @Test
    fun classificationAndDigestAreDeterministicAndCaseInsensitive() {
        val lower = signals(
            genres = listOf("shooter", "tactical"),
            themes = listOf("action"),
            onlineProof = "steam_online"
        )
        val mixed = signals(
            genres = listOf(" Tactical ", "Shooter"),
            themes = listOf("ACTION"),
            onlineProof = " STEAM_ONLINE "
        )
        val differentProof = lower.copy(onlineProof = "igdb_mmo_battle_royale")

        assertThat(AutomaticProfileClassifierV2.classify(lower))
            .isEqualTo(AutomaticProfileClassifierV2.classify(mixed))
        assertThat(AutomaticProfileClassifierV2.digest(lower))
            .isEqualTo(AutomaticProfileClassifierV2.digest(mixed))
        assertThat(AutomaticProfileClassifierV2.digest(lower))
            .isNotEqualTo(AutomaticProfileClassifierV2.digest(differentProof))
    }

    @Test
    fun v1BehaviorRemainsUnchangedWithOptionalOnlineProofField() {
        val onlyOnlineProof = signals(
            genres = listOf("racing"),
            onlineProof = "steam_online_category"
        )
        val noSignalWithOnlineMax = signals(onlineMax = 4)

        val v1WithoutMultiplayerModes = AutomaticProfileClassifier.classify(onlyOnlineProof)
        assertThat(v1WithoutMultiplayerModes.eligible).isFalse()
        assertThat(v1WithoutMultiplayerModes.classifierVersion).isEqualTo("igdb-auto-classifier-v1")

        val v1Ambiguous = AutomaticProfileClassifier.classify(noSignalWithOnlineMax)
        assertThat(v1Ambiguous.eligible).isTrue()
        assertThat(v1Ambiguous.singleProfile).isNull()
        assertThat(v1Ambiguous.candidateProfiles).containsExactlyElementsIn(QualityProfileId.entries)
    }
}
