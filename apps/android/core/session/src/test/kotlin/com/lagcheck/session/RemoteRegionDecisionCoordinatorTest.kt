package com.lagcheck.session

import com.google.common.truth.Truth.assertThat
import com.lagcheck.catalog.CatalogPayload
import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.catalog.LagcheckCatalogMapping
import com.lagcheck.domain.catalog.CatalogGameV2
import com.lagcheck.domain.catalog.CatalogPageV2
import com.lagcheck.domain.catalog.RemoteRegionRule
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.rules.RegionalPreReadSample
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

class RemoteRegionDecisionCoordinatorTest {

    private fun testPayload(): CatalogPayload {
        val beacons = buildJsonArray {
            GlobalProbeRegions.allowedRegionIds.sorted().forEach { id ->
                add(buildJsonObject {
                    put("id", id)
                    put("label", buildJsonObject {
                        put("pt-BR", GlobalProbeRegions.label(id, "pt-BR"))
                        put("en", GlobalProbeRegions.label(id, "en"))
                    })
                    put("probe", buildJsonObject {
                        put("host", "gamelift-ping.$id.api.aws")
                        put("port", 7770)
                        put("protocolKind", "gameLiftPing")
                    })
                })
            }
        }
        val profiles = buildJsonArray {
            add(buildJsonObject {
                put("id", "BATTLE_ROYALE_COMPETITIVE")
                put("ruleVersion", "pilot-2026.09.08.1")
            })
        }
        val games = listOf(
            game("fortnite", confirmed = listOf("sa-east-1")),
            game("cs2", confirmed = listOf("sa-east-1", "us-east-1")),
            game("genshin-impact", suggested = listOf("us-east-1", "eu-central-1")),
            game("apex-legends", suggested = listOf("us-east-1"), manual = true),
            game("clash-royale", platforms = listOf("iphone", "android"), confirmed = listOf("us-east-1"))
        )
        return LagcheckCatalogMapping.payload(CatalogPageV2(1L, beacons, profiles, games))
    }

    private fun game(
        id: String,
        platforms: List<String> = listOf("pc"),
        confirmed: List<String> = emptyList(),
        suggested: List<String> = emptyList(),
        manual: Boolean = false
    ) = CatalogGameV2(
        id = id,
        igdbId = 100L,
        name = id,
        category = "Online",
        platformKeys = platforms,
        profileIds = listOf("BATTLE_ROYALE_COMPETITIVE"),
        confirmedRegions = confirmed,
        suggestedRegions = suggested,
        manualRegion = manual
    )

    private val payload = testPayload()

    @Test
    fun `follows exact Android precedence order and skips nearArea unless ask and suggested are non-empty`() = runBlocking<Unit> {
        var manual: String? = "eu-central-1"
        val remembered = mutableMapOf("genshin-impact" to "ap-northeast-1")
        var nearCalls = 0
        var nearValue: String? = "eu"

        val coordinator = RemoteRegionDecisionCoordinator(
            manualRegionId = { manual },
            rememberedRegion = { remembered[it] },
            rememberRegion = { g, c -> remembered[g] = c },
            nearArea = { nearCalls++; nearValue }
        )

        val genshin = game("genshin-impact", suggested = listOf("us-east-1", "eu-central-1"))

        // 1. Test choice beats settings and remembered
        coordinator.changeRegionDuringTest("genshin-impact", "sa-east-1")
        val byTest = coordinator.decide(payload, genshin)!!
        assertThat(byTest.ask).isFalse()
        assertThat(byTest.source).isEqualTo("test")
        assertThat(byTest.regionIds).containsExactly("sa-east-1")
        assertThat(nearCalls).isEqualTo(0)

        // A troca durante o teste também fica lembrada para o jogo, como no Android
        assertThat(remembered["genshin-impact"]).isEqualTo("sa-east-1")
        remembered["genshin-impact"] = "ap-northeast-1"

        // Switching to another game clears the temporary test choice
        coordinator.onGameSelected("fortnite")
        coordinator.onGameSelected("genshin-impact")

        // 2. Settings overrides confirmed and remembered
        val bySettings = coordinator.decide(payload, genshin)!!
        assertThat(bySettings.ask).isFalse()
        assertThat(bySettings.source).isEqualTo("settings")
        assertThat(bySettings.regionIds).containsExactly("eu-central-1")
        assertThat(nearCalls).isEqualTo(0)

        // 3. Confirmed overrides remembered
        manual = RemoteRegionRule.AUTOMATIC
        val fortnite = game("fortnite", confirmed = listOf("sa-east-1"))
        remembered["fortnite"] = "us-east-1"
        val byConfirmed = coordinator.decide(payload, fortnite)!!
        assertThat(byConfirmed.ask).isFalse()
        assertThat(byConfirmed.source).isEqualTo("confirmed")
        assertThat(byConfirmed.regionIds).containsExactly("sa-east-1")
        assertThat(byConfirmed.regionScopeVersion).isEqualTo(RemoteRegionRule.VERSION)
        assertThat(nearCalls).isEqualTo(0)

        // 4. Remembered overrides nearby/ask
        val byRemembered = coordinator.decide(payload, genshin)!!
        assertThat(byRemembered.ask).isFalse()
        assertThat(byRemembered.source).isEqualTo("remembered")
        assertThat(byRemembered.regionIds).containsExactly("ap-northeast-1")
        assertThat(byRemembered.regionScopeVersion).isNull()
        assertThat(nearCalls).isEqualTo(0)

        // 5. Nearby starts automatically when user is in a continent with suggested server
        remembered.remove("genshin-impact")
        val byNearby = coordinator.decide(payload, genshin)!!
        assertThat(nearCalls).isEqualTo(1)
        assertThat(byNearby.ask).isFalse()
        assertThat(byNearby.source).isEqualTo("nearby")
        assertThat(byNearby.regionIds).containsExactly("eu-central-1")
        assertThat(byNearby.suggestedOption).isTrue()

        // 6. Ask when outside suggested continents or when location is unavailable
        nearValue = "sa"
        val byAsk = coordinator.decide(payload, genshin)!!
        assertThat(nearCalls).isEqualTo(2)
        assertThat(byAsk.ask).isTrue()
        assertThat(byAsk.source).isEqualTo("ask")
        assertThat(byAsk.regionIds).containsExactly("us-east-1", "eu-central-1")
        assertThat(byAsk.suggestedOption).isTrue()

        nearValue = null
        val byAskNoLocation = coordinator.decide(payload, genshin)!!
        assertThat(nearCalls).isEqualTo(3)
        assertThat(byAskNoLocation.ask).isTrue()
        assertThat(byAskNoLocation.source).isEqualTo("ask")
    }

    @Test
    fun `manualRegion games suppress suggested option and still start automatically when inside suggested area`() = runBlocking<Unit> {
        val apex = game("apex-legends", suggested = listOf("us-east-1"), manual = true)
        var area: String? = "sa"
        val coordinator = RemoteRegionDecisionCoordinator(nearArea = { area })

        val outside = coordinator.decide(payload, apex)!!
        assertThat(outside.ask).isTrue()
        assertThat(outside.manualRegion).isTrue()
        assertThat(outside.suggestedOption).isFalse()

        area = "na"
        val inside = coordinator.decide(payload, apex)!!
        assertThat(inside.ask).isFalse()
        assertThat(inside.source).isEqualTo("nearby")
        assertThat(inside.regionIds).containsExactly("us-east-1")
        assertThat(inside.manualRegion).isTrue()
        assertThat(inside.suggestedOption).isFalse()
    }

    @Test
    fun `generic gaming never asks and probes all available regions unless settings or test overrides`() = runBlocking<Unit> {
        var manual: String? = null
        var nearCalls = 0
        val remembered = mutableMapOf<String, String>()
        val coordinator = RemoteRegionDecisionCoordinator(
            manualRegionId = { manual },
            rememberedRegion = { remembered[it] },
            rememberRegion = { g, c -> remembered[g] = c },
            nearArea = { nearCalls++; "sa" }
        )

        val genericAll = coordinator.decide(payload, game = null, gameId = null)!!
        assertThat(genericAll.isGeneric).isTrue()
        assertThat(genericAll.ask).isFalse()
        assertThat(genericAll.regionIds).hasSize(payload.regions.size)
        assertThat(genericAll.regionScopeVersion).isNull()
        assertThat(nearCalls).isEqualTo(0)

        // Changing during test does not persist remembered for generic gaming, matching Android
        coordinator.changeRegionDuringTest("check-geral", "us-east-1")
        assertThat(remembered).isEmpty()
        val genericTest = coordinator.decide(payload, game = null, gameId = "generic-gaming")!!
        assertThat(genericTest.source).isEqualTo("test")
        assertThat(genericTest.regionIds).containsExactly("us-east-1")

        coordinator.clearTestChoice()
        manual = "eu-central-1"
        val genericSettings = coordinator.decide(payload, game = null, gameId = null)!!
        assertThat(genericSettings.source).isEqualTo("settings")
        assertThat(genericSettings.regionIds).containsExactly("eu-central-1")
    }

    @Test
    fun `resolveForMeasurement switches measurement route destination to the chosen region`() = runBlocking<Unit> {
        val probedRegions = mutableListOf<String>()
        val collector = object : RegionalPreReadCollecting {
            override suspend fun collect(candidate: ResolvedCandidate): List<RegionalPreReadSample> {
                probedRegions += candidate.regionId
                val rtt = if (candidate.regionId == "us-east-1") 18.0 else 42.0
                return List(3) { RegionalPreReadSample(ProbeOutcome.RECEIVED, rtt) }
            }
        }
        val remembered = mutableMapOf<String, String>()
        val coordinator = RemoteRegionDecisionCoordinator(
            rememberedRegion = { remembered[it] },
            rememberRegion = { g, c -> remembered[g] = c },
            preReadCoordinator = RegionalPreReadCoordinator(collector)
        )

        // Multiple confirmed regions: pre-read picks lowest RTT and preserves confirmed game scope
        val cs2 = game("cs2", confirmed = listOf("sa-east-1", "us-east-1"))
        val multiResolved = coordinator.resolveForMeasurement(payload, cs2, "PC")
            as RemoteRouteResolution.Ready
        assertThat(probedRegions).containsExactly("sa-east-1", "us-east-1")
        assertThat(multiResolved.context.regionId).isEqualTo("us-east-1")
        assertThat(multiResolved.context.destination.host).isEqualTo("gamelift-ping.us-east-1.api.aws")
        assertThat(multiResolved.context.regionScopeVersion).isEqualTo(RemoteRegionRule.VERSION)

        // User switches region during test: route changes from confirmed to chosen region (eu-central-1)
        probedRegions.clear()
        coordinator.changeRegionDuringTest("cs2", "eu-central-1")
        val switched = coordinator.resolveForMeasurement(payload, cs2, "PC")
            as RemoteRouteResolution.Ready
        assertThat(probedRegions).containsExactly("eu-central-1")
        assertThat(switched.decision.source).isEqualTo("test")
        assertThat(switched.context.regionId).isEqualTo("eu-central-1")
        assertThat(switched.context.destination.host).isEqualTo("gamelift-ping.eu-central-1.api.aws")
        assertThat(switched.context.regionScopeVersion).isNull()
        assertThat(remembered["cs2"]).isEqualTo("eu-central-1")

        // Fallback platform (game without PC uses Mobile) resolves the chosen region
        probedRegions.clear()
        val clash = game("clash-royale", platforms = listOf("iphone", "android"), confirmed = listOf("us-east-1"))
        val mobileFallback = coordinator.resolveForMeasurement(payload, clash, "Mobile")
            as RemoteRouteResolution.Ready
        assertThat(mobileFallback.context.regionId).isEqualTo("us-east-1")
        assertThat(mobileFallback.context.destination.host).isEqualTo("gamelift-ping.us-east-1.api.aws")
    }

    @Test
    fun `resolveForMeasurement returns AskRegion, UnsupportedGame, NoViableRoute and propagates cancellation`() = runBlocking<Unit> {
        val failingCollector = object : RegionalPreReadCollecting {
            override suspend fun collect(candidate: ResolvedCandidate): List<RegionalPreReadSample> =
                List(3) { RegionalPreReadSample(ProbeOutcome.TIMEOUT, null) }
        }
        val coordinator = RemoteRegionDecisionCoordinator(
            preReadCoordinator = RegionalPreReadCoordinator(failingCollector)
        )

        assertThat(coordinator.resolveForMeasurement(payload, null, "PC", gameId = "unknown"))
            .isEqualTo(RemoteRouteResolution.UnsupportedGame)

        val genshin = game("genshin-impact", suggested = listOf("us-east-1"))
        val ask = coordinator.resolveForMeasurement(payload, genshin, "PC")
        assertThat(ask).isInstanceOf(RemoteRouteResolution.AskRegion::class.java)

        val fortnite = game("fortnite", confirmed = listOf("sa-east-1"))
        val noRoute = coordinator.resolveForMeasurement(payload, fortnite, "PC")
        assertThat(noRoute).isInstanceOf(RemoteRouteResolution.NoViableRoute::class.java)

        val slowCoordinator = RemoteRegionDecisionCoordinator(
            preReadCoordinator = RegionalPreReadCoordinator(object : RegionalPreReadCollecting {
                override suspend fun collect(candidate: ResolvedCandidate): List<RegionalPreReadSample> {
                    delay(10_000)
                    return emptyList()
                }
            })
        )
        val job = async {
            slowCoordinator.resolveForMeasurement(payload, fortnite, "PC")
        }
        delay(50)
        job.cancelAndJoin()
        assertThat(job.isCancelled).isTrue()
        Unit
    }
}
