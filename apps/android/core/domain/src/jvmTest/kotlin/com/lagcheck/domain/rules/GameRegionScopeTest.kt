package com.lagcheck.domain.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vetores da Decisão 175. Os mesmos casos existem no Swift (`GameRegionScopeTests`) e no site (`game-region-scope.test.ts`). */
class GameRegionScopeTest {
    private val all = listOf("sa-east-1", "us-east-1", "us-east-2", "us-west-1", "us-west-2", "eu-west-1")

    @Test fun gameWithBrazilServerKeepsOnlySaoPaulo() {
        val r = GameRegionScope.restrict("fortnite", "BR", all) { it }
        assertTrue(r.scoped)
        assertEquals(listOf("sa-east-1"), r.candidates)
    }

    @Test fun gameWithoutBrazilServerNeverKeepsSaoPaulo() {
        val r = GameRegionScope.restrict("genshin-impact", "BR", all) { it }
        assertTrue(r.scoped)
        assertEquals(listOf("us-east-1", "us-east-2", "us-west-1", "us-west-2"), r.candidates)
        assertFalse("sa-east-1" in r.candidates)
    }

    @Test fun gameWithoutScopeKeepsEveryRegionAndIsNotMarked() {
        val r = GameRegionScope.restrict("jogo-do-igdb-123", "BR", all) { it }
        assertFalse(r.scoped)
        assertEquals(all, r.candidates)
    }

    @Test fun scopeThatDoesNotIntersectIsIgnored() {
        val r = GameRegionScope.restrict("genshin-impact", "BR", listOf("sa-east-1", "eu-west-1")) { it }
        assertFalse(r.scoped)
        assertEquals(listOf("sa-east-1", "eu-west-1"), r.candidates)
    }

    @Test fun otherMarketsNeverInheritTheScope() {
        val r = GameRegionScope.restrict("fortnite", "US", all) { it }
        assertFalse(r.scoped)
        assertEquals(all, r.candidates)
    }

    @Test fun everyEntryHasOfficialSourceAndDate() {
        for (e in GameRegionScope.entries) {
            assertTrue(e.gameId, e.sourceUrl.startsWith("https://"))
            assertTrue(e.gameId, Regex("""\d{4}-\d{2}-\d{2}""").matches(e.checkedOn))
            assertTrue(e.gameId, e.regionIds.isNotEmpty())
        }
        assertEquals(GameRegionScope.entries.size, GameRegionScope.entries.map { it.gameId }.toSet().size)
        assertNotNull(GameRegionScope.entryFor("fortnite"))
        assertNull(GameRegionScope.entryFor("nao-existe"))
    }
}
