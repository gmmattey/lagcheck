package com.lagcheck.domain.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RemoteCatalogV2Test {
    private val beacons = (1..21).joinToString(",") { """{"id":"r$it","label":{},"probe":{}}""" }
    private fun page(games: String, schema: Int = 4, beaconJson: String = beacons) =
        """{"schemaVersion":$schema,"revision":7,"beacons":[$beaconJson],"profiles":[{"id":"CASUAL_REALTIME","ruleVersion":"1"}],"games":[$games],"nextCursor":"abc"}"""

    private fun game(id: String, extra: String = "", platforms: String = """"pc (microsoft windows)","ios"""") =
        """{"id":"$id","igdbId":1,"name":"Jogo $id","platforms":[$platforms],"isBaseGame":true,"networkMultiplayer":true,"onlineProof":"product_approval"$extra}"""

    @Test
    fun mantemPerfilDoServidorEClassificaOResto() {
        val parsed = RemoteCatalogV2.parse(
            page(
                game("fortnite", ""","profiles":["BATTLE_ROYALE_COMPETITIVE","CASUAL_REALTIME","x"]""") + "," +
                    game("igdb-2", ""","classification":{"genres":["moba"]}""")
            )
        )
        assertEquals(listOf("BATTLE_ROYALE_COMPETITIVE", "CASUAL_REALTIME"), parsed.games[0].profileIds)
        assertEquals(listOf("MOBILE_REALTIME"), parsed.games[1].profileIds)
        assertEquals("MOBA", parsed.games[1].category)
        assertEquals(listOf("pc", "iphone"), parsed.games[0].platformKeys)
        assertEquals("abc", parsed.nextCursor)
    }

    @Test
    fun descartaJogoForaDaRegraSemDerrubarAPagina() {
        val parsed = RemoteCatalogV2.parse(
            page(
                game("ok") + "," + game("sem-plataforma", platforms = """"arcade"""") + "," +
                    game("dlc").replace(""""isBaseGame":true""", """"isBaseGame":false""") + "," + game("Maiusculo")
            )
        )
        assertEquals(listOf("ok"), parsed.games.map { it.id })
    }

    @Test
    fun soAceitaImagemDaIgdb() {
        val parsed = RemoteCatalogV2.parse(
            page(game("a", ""","artwork":{"cover":"https://images.igdb.com/igdb/image/upload/t_cover_big_2x/co1.jpg","wide":"https://exemplo.com/x.jpg"}"""))
        ).games.single()
        assertEquals("https://images.igdb.com/igdb/image/upload/t_cover_big_2x/co1.jpg", parsed.coverUrl)
        assertNull(parsed.wideUrl)
    }

    @Test
    fun recusaRespostaForaDoContrato() {
        assertFailsWith<IllegalArgumentException> { RemoteCatalogV2.parse(page("", schema = 3)) }
        assertFailsWith<IllegalArgumentException> { RemoteCatalogV2.parse(page("", beaconJson = """{"id":"r1"}""")) }
        assertFailsWith<Exception> { RemoteCatalogV2.parse("<html>") }
    }

    @Test
    fun regraDeRegiao() {
        val all = listOf("sa-east-1", "us-east-1", "eu-west-1")
        fun decide(test: String? = null, settings: String? = "automatic", confirmed: List<String> = emptyList(),
            suggested: List<String> = listOf("us-east-1"), remembered: String? = null) =
            RemoteRegionRule.decide(test, settings, confirmed, suggested, remembered, all)

        assertEquals(RegionDecisionV3(true, listOf("us-east-1"), "ask"), decide())
        assertEquals(RegionDecisionV3(false, listOf("us-east-1"), "confirmed"), decide(confirmed = listOf("us-east-1")))
        assertEquals("settings", decide(settings = "sa-east-1", confirmed = listOf("us-east-1")).source)
        assertEquals(listOf("eu-west-1"), decide(test = "eu-west-1", settings = "sa-east-1").regionIds)
        assertEquals("remembered", decide(remembered = "eu-west-1").source)
        assertEquals(listOf("us-east-1"), decide(remembered = "suggested").regionIds)
        assertEquals("confirmed", decide(confirmed = listOf("sa-east-1"), remembered = "eu-west-1").source)
        assertEquals(true, decide(suggested = emptyList(), remembered = "suggested").ask)
        assertEquals("ask", decide(settings = "regiao-que-sumiu").source)
    }

    @Test
    fun startsStraightAwayOnlyForWhoIsWhereTheGameHasServers() {
        val all = listOf("sa-east-1", "us-east-1", "us-west-2", "eu-west-1")
        val estimate = listOf("us-east-1", "us-west-2")
        fun decide(area: String?, remembered: String? = null) =
            RemoteRegionRule.decide(null, "automatic", emptyList(), estimate, remembered, all, area)

        val newYork = RegionArea.near(40.5, -74.0)
        val rio = RegionArea.near(-23.0, -43.5)
        assertEquals("na", newYork)
        assertEquals("sa", rio)
        assertEquals(RegionDecisionV3(false, estimate, "nearby"), decide(newYork))
        assertEquals(RegionDecisionV3(true, estimate, "ask"), decide(rio))
        assertEquals(RegionDecisionV3(true, estimate, "ask"), decide(null))
        assertEquals("remembered", decide(newYork, remembered = "eu-west-1").source)
        assertEquals("eu", RegionArea.near(48.0, 2.0))
        assertEquals("asia", RegionArea.of("ap-south-1"))
        assertEquals("oce", RegionArea.of("ap-southeast-2"))
    }
}
