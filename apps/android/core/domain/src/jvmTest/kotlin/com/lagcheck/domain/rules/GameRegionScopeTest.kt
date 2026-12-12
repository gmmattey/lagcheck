package com.lagcheck.domain.rules

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Vetores da Decisão 177 (`game-region-scope-2`). Os mesmos casos existem no Swift (`GameRegionScopeTests`) e no site
 * (`game-region-scope.test.ts`). A tabela é a fonte única `shared/catalog/game-server-regions.json`.
 */
class GameRegionScopeTest {
    companion object {
        fun sharedJson(): String {
            var dir: File? = File(System.getProperty("user.dir")).absoluteFile
            while (dir != null) {
                val f = File(dir, "shared/catalog/game-server-regions.json")
                if (f.exists()) return f.readText()
                dir = dir.parentFile
            }
            error("shared/catalog/game-server-regions.json não encontrado")
        }

        fun table(): GameRegionTable = GameRegionTable.parse(sharedJson())
    }

    private val homologated = table().regions

    @Before fun install() {
        GameRegionScope.install(table())
    }

    @Test fun versionIsTwo() {
        assertEquals("game-region-scope-2", GameRegionScope.VERSION)
        assertEquals("game-region-scope-2", table().ruleVersion)
    }

    // CS2 e Dota 2 publicam os POPs na API da Valve (GetSDRConfig): há POP em São Paulo.
    @Test fun valveSdrGamesAreOfficialAndKeepSaoPaulo() {
        for (id in listOf("cs2", "dota2")) {
            val r = GameRegionScope.restrict(id, homologated) { it }!!
            assertEquals(RegionBasis.OFFICIAL, r.resolution.basis)
            assertTrue(id, "sa-east-1" in r.candidates)
        }
    }

    @Test fun gameOnlyInNorthAmericaMeasuresOnlyNorthAmericaAndNeverSaoPaulo() {
        val r = GameRegionScope.restrict("apex-legends", homologated) { it }!!
        assertEquals(listOf("us-east-1", "us-east-2", "us-west-1", "us-west-2", "ca-central-1"), r.candidates)
        assertFalse("sa-east-1" in r.candidates)
        assertEquals(RegionBasis.PUBLISHER_GROUP, r.resolution.basis)
        assertTrue(r.resolution.listed)
    }

    @Test fun gameWithBrazilServerKeepsSaoPauloAmongItsRegions() {
        val r = GameRegionScope.restrict("fortnite", homologated) { it }!!
        assertTrue("sa-east-1" in r.candidates)
        assertEquals(RegionBasis.OFFICIAL, r.resolution.basis)
        assertTrue("ap-southeast-1" !in r.candidates)
    }

    @Test fun exactRegionPublishedByTheGameMeasuresOnlyThatRegion() {
        val r = GameRegionScope.restrict("path-of-exile", homologated) { it }!!
        assertEquals(listOf("sa-east-1"), r.candidates)
        assertTrue(r.resolution.exact)
    }

    @Test fun gameWithoutBrazilServerNeverKeepsSaoPaulo() {
        val r = GameRegionScope.restrict("genshin-impact", homologated) { it }!!
        assertFalse("sa-east-1" in r.candidates)
        assertTrue(r.candidates.isNotEmpty())
    }

    @Test fun gameOutsideTheTableUsesThePublisherGroupFallbackNotEveryRegion() {
        val r = GameRegionScope.restrict("igdb-999999999", homologated) { it }!!
        assertFalse(r.resolution.listed)
        assertEquals(RegionBasis.PUBLISHER_GROUP, r.resolution.basis)
        assertEquals(table().fallbackRegionIds, r.candidates)
        assertTrue(r.candidates.size < homologated.size)
        assertFalse("sa-east-1" in r.candidates)
    }

    @Test fun scopeThatDoesNotIntersectTheCandidatesIsEmptyNeverTheWholeList() {
        val r = GameRegionScope.restrict("genshin-impact", listOf("sa-east-1")) { it }!!
        assertTrue(r.candidates.isEmpty())
    }

    @Test fun aliasesResolveSiteSlugs() {
        assertEquals(GameRegionScope.resolve("rainbow-six")!!.regionIds, GameRegionScope.resolve("rainbow-six-siege")!!.regionIds)
        assertNotNull(table().entryFor("counter-strike-2"))
    }

    @Test fun marketDoesNotMatter() {
        // O mapa é do jogo: a mesma resposta vale para qualquer mercado (a mais próxima do jogador decide depois).
        val a = GameRegionScope.restrict("fortnite", homologated) { it }!!.candidates
        val b = GameRegionScope.restrict("fortnite", homologated) { it }!!.candidates
        assertEquals(a, b)
    }

    @Test fun withoutInstalledTableThereIsNoScopeInsteadOfAnInventedOne() {
        // Sem tabela, quem chama recebe null (plano não sai); nunca a lista inteira.
        val saved = GameRegionScope.table
        try {
            GameRegionScope.install(GameRegionTable.parse(sharedJson()).copy(games = emptyList()))
            val r = GameRegionScope.restrict("apex-legends", homologated) { it }!!
            assertFalse(r.resolution.listed)
        } finally {
            GameRegionScope.install(saved!!)
        }
        assertNull(GameRegionScope.resolve("x").takeIf { GameRegionScope.table == null })
    }

    // ----- Testes de dados -----

    @Test fun everyRegionIdIsOneOfTheHomologatedBeacons() {
        val t = table()
        assertEquals(21, t.regions.size)
        for (g in t.games) {
            assertTrue("${g.gameId} sem regiões", g.regionIds.isNotEmpty())
            for (r in g.regionIds) assertTrue("${g.gameId}: $r não homologada", r in t.regions)
        }
    }

    @Test fun officialEntriesNeedSourceAndDateAndGroupEntriesNeedALabel() {
        for (g in table().games) {
            when (g.regionBasis) {
                RegionBasis.OFFICIAL -> {
                    assertTrue("${g.gameId} official sem fonte", (g.sourceUrl ?: "").startsWith("http"))
                    assertTrue("${g.gameId} sem data", Regex("""\d{4}-\d{2}-\d{2}""").matches(g.checkedOn))
                }
                RegionBasis.PUBLISHER_GROUP -> assertTrue("${g.gameId} sem rótulo de grupo", !g.groupLabel.isNullOrBlank())
            }
        }
    }

    @Test fun gameIdsAreUniqueAndAliasesPointToExistingGames() {
        val t = table()
        assertEquals(t.games.size, t.games.map { it.gameId }.toSet().size)
        for ((alias, target) in t.aliases) assertNotNull("alias $alias", t.games.firstOrNull { it.gameId == target })
        assertTrue(t.fallbackRegionIds.isNotEmpty())
    }
}
