package com.lagcheck.domain

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.FavoriteGames
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.domain.presentation.UiStrings
import org.junit.Test

class FavoriteGamesTest {
    @Test fun toggleAddsNewestFirstAndRemoves() {
        val f = FavoriteGames.EMPTY.toggle("fortnite").toggle("valorant")
        assertThat(f.ids).containsExactly("valorant", "fortnite").inOrder()
        assertThat(f.toggle("fortnite").ids).containsExactly("valorant")
        assertThat("valorant" in f).isTrue()
    }

    @Test fun fourthChoiceRequiresRemovingAnExistingShortcut() {
        val f = listOf("a", "b", "c", "d", "e").fold(FavoriteGames.EMPTY) { acc, id -> acc.toggle(id) }
        assertThat(f.ids).containsExactly("c", "b", "a").inOrder()
        assertThat(f.toggle("d")).isSameInstanceAs(f)
        val updated = f.toggle("b").toggle("d")
        assertThat(FavoriteGames.parse(updated.serialize()).ids).containsExactly("d", "c", "a").inOrder()
        assertThat(FavoriteGames.parse("a,b,c,d,e").ids).containsExactly("a", "b", "c").inOrder()
    }

    @Test fun roundTripsAndToleratesGarbage() {
        val f = FavoriteGames.EMPTY.toggle("a").toggle("b")
        assertThat(FavoriteGames.parse(f.serialize()).ids).containsExactly("b", "a").inOrder()
        assertThat(FavoriteGames.parse(null).ids).isEmpty()
        assertThat(FavoriteGames.parse(" , a,,a ,b").ids).containsExactly("a", "b").inOrder()
    }

    @Test fun legacySelectionDoesNotPromoteHiddenGamesAfterRemovingOne() {
        val saved = FavoriteGames.parse("generic-gaming,a,a,b,c,d")
        assertThat(saved.ids).containsExactly("a", "b", "c").inOrder()
        assertThat(saved.toggle("b").toggle("e").ids).containsExactly("e", "a", "c").inOrder()
        assertThat(FavoriteGames.EMPTY.toggle("generic-gaming").ids).isEmpty()
    }

    @Test fun quickAccessAndZeroResponsesAreLocalized() {
        val languages = listOf(ReadinessLanguage.PT_BR, ReadinessLanguage.EN, ReadinessLanguage.ES)
        assertThat(languages.map { UiStrings.translate("ACESSO RÁPIDO", it) })
            .containsExactly("ACESSO RÁPIDO", "QUICK ACCESS", "ACCESO RÁPIDO").inOrder()
        for (lang in languages) {
            val message = UiStrings.translateFormat("A rota até %s não respondeu. Sem nota desta vez.", lang, "SP")
            assertThat(message).contains("SP")
            assertThat(message).doesNotContain("%s")
            assertThat(UiStrings.translateFormat("Remover %s do Acesso Rápido", lang, "CS2")).contains("CS2")
        }
    }

    @Test fun removedGamesNeverBreakTheList() {
        val f = FavoriteGames.parse("jogo-que-saiu,fortnite")
        assertThat(f.resolve(listOf(CatalogGame("fortnite", "Fortnite", "Online", drawableResName = ""))).map { it.id }).containsExactly("fortnite")
    }
}
