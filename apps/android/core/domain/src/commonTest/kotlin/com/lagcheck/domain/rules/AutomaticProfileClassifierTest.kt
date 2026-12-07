package com.lagcheck.domain.rules

import com.lagcheck.domain.model.IgdbClassificationSignals
import com.lagcheck.domain.model.QualityProfileId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Decisão 160 (só Android e iOS): vetores de regressão do
 * `AutomaticProfileClassifier` usando sinais REAIS do IGDB (API consultada
 * em 29/11/2026, inclusive `multiplayer_modes`/`player_perspectives`/
 * `platforms` — ver revisão do Renan no mesmo dia). CS2, VALORANT e Rainbow
 * Six Siege são casos obrigatórios (Decisão 160, critério de aceite 2): o
 * perfil real precisa sempre estar entre os candidatos retornados.
 */
class AutomaticProfileClassifierTest {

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
        onlineCoop: Boolean? = null
    ) = IgdbClassificationSignals(
        genres = genres, themes = themes, keywords = keywords, gameModes = gameModes,
        playerPerspectives = playerPerspectives, platforms = platforms, franchises = franchises,
        isBaseGame = isBaseGame, onlineMax = onlineMax, onlineCoop = onlineCoop
    )

    // Fortnite: multiplayer_modes real (onlinecoop=true, onlinemax=100) + battle royale explícito
    // nos game_modes, mas sem keyword de confirmação ("warfare"/"competitive") — com os pesos
    // literais da Decisão 160 (explícito=50, perspectiva=10), o score fica em 60, abaixo do
    // limiar de confiança único (75). Fica ambíguo com CASUAL_REALTIME, o que é seguro: a
    // avaliação de prontidão (próxima fatia) ainda usa o resultado mais rigoroso entre os
    // candidatos — nunca mede Fortnite só pela régua casual.
    @Test
    fun fortniteBattleRoyaleSignalIsAlwaysAmongTheCandidates() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter", "simulator"),
            themes = listOf("action", "survival", "sandbox", "open world"),
            keywords = listOf("basketball", "3d", "construction", "driving", "crossover", "pve"),
            gameModes = listOf("single player", "multiplayer", "co-operative", "split screen", "battle royale"),
            playerPerspectives = listOf("third person"),
            onlineCoop = true, onlineMax = 100
        ))
        assertTrue(result.eligible)
        assertTrue(
            QualityProfileId.BATTLE_ROYALE_COMPETITIVE in result.candidateProfiles,
            "Fortnite precisa ter BATTLE_ROYALE_COMPETITIVE entre os candidatos, teve: ${result.candidateProfiles}"
        )
    }

    // CS2 (caso obrigatório, Decisão 160). multiplayer_modes real: onlinecoop=true, onlinemax=99.
    @Test
    fun cs2MandatoryCaseIncludesBattleRoyaleCompetitiveAsCandidate() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter", "tactical"),
            themes = listOf("action", "warfare"),
            keywords = listOf("loot boxes", "terrorists", "competitve", "bombs"),
            gameModes = listOf("single player", "multiplayer"),
            playerPerspectives = listOf("first person"),
            platforms = listOf("pc (microsoft windows)", "linux"),
            onlineCoop = true, onlineMax = 99
        ))
        assertTrue(result.eligible)
        assertTrue(
            QualityProfileId.BATTLE_ROYALE_COMPETITIVE in result.candidateProfiles,
            "CS2 precisa ter BATTLE_ROYALE_COMPETITIVE entre os candidatos, teve: ${result.candidateProfiles}"
        )
    }

    // VALORANT (caso obrigatório, Decisão 160). multiplayer_modes real: onlinecoop=true, onlinemax=10.
    @Test
    fun valorantMandatoryCaseIncludesBattleRoyaleCompetitiveAsCandidate() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter", "tactical"),
            themes = listOf("action", "fantasy", "science fiction"),
            keywords = listOf("class-based", "cartoon graphics", "free-to-play", "kill feed", "voice chat"),
            gameModes = listOf("multiplayer"),
            playerPerspectives = listOf("first person"),
            platforms = listOf("pc (microsoft windows)", "playstation 5", "xbox series x|s"),
            onlineCoop = true, onlineMax = 10
        ))
        assertTrue(result.eligible)
        assertTrue(
            QualityProfileId.BATTLE_ROYALE_COMPETITIVE in result.candidateProfiles,
            "VALORANT precisa ter BATTLE_ROYALE_COMPETITIVE entre os candidatos, teve: ${result.candidateProfiles}"
        )
    }

    // Rainbow Six Siege (caso obrigatório, Decisão 160). multiplayer_modes real: onlinecoop=true, onlinemax=10.
    @Test
    fun rainbowSixSiegeMandatoryCaseIncludesBattleRoyaleCompetitiveAsCandidate() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter", "tactical"),
            themes = listOf("action", "warfare"),
            keywords = listOf("modern warfare", "espionage", "achievements", "hostages", "crime"),
            gameModes = listOf("single player", "multiplayer", "co-operative"),
            playerPerspectives = listOf("first person"),
            platforms = listOf("pc (microsoft windows)", "playstation 4", "playstation 5", "xbox one", "xbox series x|s"),
            onlineCoop = true, onlineMax = 10
        ))
        assertTrue(result.eligible)
        assertTrue(
            QualityProfileId.BATTLE_ROYALE_COMPETITIVE in result.candidateProfiles,
            "Rainbow Six Siege precisa ter BATTLE_ROYALE_COMPETITIVE entre os candidatos, teve: ${result.candidateProfiles}"
        )
    }

    // Wild Rift: MOBA explícito (gênero) + strategy confirmando vence como perfil único.
    @Test
    fun wildRiftMobaSignalWinsAsSingleMobileRealtimeProfile() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("strategy", "moba"),
            themes = listOf("action", "fantasy"),
            keywords = listOf("esports", "competitve"),
            gameModes = listOf("multiplayer"),
            onlineMax = 10
        ))
        assertTrue(result.eligible)
        assertEquals(QualityProfileId.MOBILE_REALTIME, result.singleProfile)
    }

    // Dota2: MOBA explícito (gênero), mas sem nenhuma confirmação em campo independente
    // (tema/keyword de esports/competitivo) — achado da revisão do Renan, 2a rodada: moba
    // sozinho fica em 50, abaixo do limiar de perfil único. Fica ambíguo, honestamente —
    // não finge confiança que os dados reais do IGDB não sustentam.
    @Test
    fun dota2MobaSignalWithoutIndependentConfirmationStaysAmbiguous() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("strategy", "moba"),
            themes = listOf("action", "fantasy", "warfare"),
            keywords = listOf("ghosts", "bloody", "magic", "grinding"),
            gameModes = listOf("multiplayer", "co-operative"),
            onlineMax = 10
        ))
        assertTrue(result.eligible)
        assertEquals(
            QualityProfileId.entries.toSet(), result.candidateProfiles,
            "Sem confirmação independente, Dota2 precisa ficar ambíguo com os três perfis"
        )
        assertTrue(QualityProfileId.MOBILE_REALTIME in result.candidateProfiles)
        assertEquals(null, result.singleProfile)
    }

    // Minecraft: nenhum sinal competitivo/MOBA -> ambíguo com os três perfis, nunca
    // CASUAL_REALTIME sozinho (achado do Renan, 2a rodada).
    @Test
    fun minecraftWithoutCompetitiveOrMobaSignalIsAmbiguousAndNeverIneligible() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("simulator", "adventure", "arcade"),
            themes = listOf("action", "fantasy", "survival", "sandbox", "kids", "open world"),
            keywords = listOf("zombies", "exploration", "monsters", "wizards", "dragons", "crafting"),
            gameModes = listOf("single player", "multiplayer", "co-operative", "split screen", "massively multiplayer online (mmo)"),
            onlineMax = 2
        ))
        assertTrue(result.eligible, "Minecraft tem multiplayer online comprovado, nunca pode ficar inelegível")
        assertEquals(QualityProfileId.entries.toSet(), result.candidateProfiles)
        assertEquals(null, result.singleProfile, "Sem sinal competitivo/MOBA, nunca pode haver perfil único")
        assertEquals(0, result.confidence)
    }

    // Palworld: sinais ambíguos (Shooter + Hack and slash) -> CASUAL entra como piso ao lado de MOBILE, nunca sozinho errado.
    @Test
    fun palworldAmbiguousSignalsNeverCollapseToAWrongSingleProfile() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter", "role-playing (rpg)", "hack and slash/beat 'em up", "adventure", "indie"),
            themes = listOf("action", "survival", "sandbox", "open world"),
            keywords = listOf("anime", "3d", "crafting", "pve", "cute"),
            gameModes = listOf("single player", "multiplayer", "co-operative", "massively multiplayer online (mmo)"),
            onlineMax = 4
        ))
        assertTrue(result.eligible)
        assertTrue(result.candidateProfiles.size > 1, "Palworld é ambíguo (Shooter + Hack and slash): precisa de mais de um candidato")
        assertTrue(QualityProfileId.CASUAL_REALTIME in result.candidateProfiles)
        assertFalse(
            result.singleProfile == QualityProfileId.BATTLE_ROYALE_COMPETITIVE,
            "Palworld não pode virar BATTLE_ROYALE_COMPETITIVE sozinho só por ter gênero Shooter incidental"
        )
    }

    // Achado da revisão do Renan: game_modes sozinho, sem onlineMax/onlineCoop, nunca basta para elegibilidade.
    @Test
    fun gameModesMultiplayerAloneWithoutOnlineMaxDataIsIneligible() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter"), gameModes = listOf("multiplayer")
        ))
        assertFalse(result.eligible, "game_modes=Multiplayer sem multiplayer_modes real nunca deve liberar medição")
        assertTrue(result.candidateProfiles.isEmpty())
    }

    @Test
    fun onlineCoopAloneIsSufficientForEligibility() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("role-playing (rpg)"), onlineCoop = true, onlineMax = null
        ))
        assertTrue(result.eligible)
    }

    @Test
    fun onlineMaxBelowTwoIsNotSufficientForEligibility() {
        val result = AutomaticProfileClassifier.classify(signals(genres = listOf("shooter"), onlineMax = 1))
        assertFalse(result.eligible)
    }

    @Test
    fun nonBaseGameIsIneligibleEvenWithClearMultiplayer() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter"), isBaseGame = false, onlineMax = 10
        ))
        assertFalse(result.eligible)
    }

    // Achado da revisão do Renan (2a rodada, corrigido): esporte/corrida competitivo sem
    // nenhum outro sinal NUNCA pode mais virar CASUAL único — prova exatamente o fix.
    @Test
    fun racingGenreAloneWithoutFurtherSignalNeverResolvesToCasualAlone() {
        val result = AutomaticProfileClassifier.classify(signals(genres = listOf("racing"), onlineMax = 8))
        assertTrue(result.eligible)
        assertEquals(QualityProfileId.entries.toSet(), result.candidateProfiles)
        assertEquals(null, result.singleProfile, "Racing sozinho nunca pode produzir CASUAL_REALTIME como único candidato")
    }

    // Fronteira: confiança abaixo do limiar mínimo (74) nunca produz perfil único.
    @Test
    fun belowMinimumConfidenceThresholdNeverProducesASingleProfile() {
        // Shooter + warfare confirma (+25), sem battle royale nem tactical -> score 25, abaixo de 75.
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter"), themes = listOf("warfare"), onlineMax = 8
        ))
        assertTrue(result.eligible)
        assertEquals(25, result.confidence, "Este vetor existe para testar exatamente a fronteira de 25, não outro score qualquer")
        assertEquals(null, result.singleProfile)
        assertFalse(result.singleProfile == QualityProfileId.BATTLE_ROYALE_COMPETITIVE)
    }

    // Fronteira: conflito duro (segundo colocado >= 50) nunca produz perfil único, mesmo com o topo >= 75.
    @Test
    fun hardConflictBetweenTwoStrongProfilesNeverProducesASingleProfile() {
        // Tactical (+50 BR) e MOBA (+50 Mobile) juntos: ambos >= 50 -> conflito duro.
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("tactical", "moba"), onlineMax = 8
        ))
        assertTrue(result.eligible)
        assertTrue(result.candidateProfiles.size > 1, "Conflito duro precisa manter os dois perfis como candidatos")
        assertTrue(QualityProfileId.BATTLE_ROYALE_COMPETITIVE in result.candidateProfiles)
        assertTrue(QualityProfileId.MOBILE_REALTIME in result.candidateProfiles)
        assertEquals(null, result.singleProfile)
    }

    // Fronteira mais forte (achado do Renan, 2a rodada): o topo passa de 75 sozinho, mas o
    // segundo colocado ainda cruza o limiar de conflito duro (>= 50) -> precisa continuar
    // ambíguo, mesmo com confiança alta no líder. BR chega a 85 (tactical 50 + shooter/warfare
    // 25 + perspectiva 10); MOBILE fica em 75 (moba 50 + confirmação esports 25) -> os dois
    // cruzam o limiar de conflito duro entre si.
    @Test
    fun topScoreAboveUniqueThresholdButStillInHardConflictStaysAmbiguous() {
        val result = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter", "tactical", "moba"),
            themes = listOf("warfare"),
            keywords = listOf("esports"),
            playerPerspectives = listOf("first person"),
            onlineMax = 8
        ))
        assertTrue(result.eligible)
        assertEquals(85, result.confidence, "BR precisa chegar a 85 (tactical 50 + shooter/warfare 25 + perspectiva 10) para este vetor testar o topo real")
        assertEquals(QualityProfileId.entries.toSet(), result.candidateProfiles, "Topo >= 75 com conflito duro do 2o colocado precisa ficar ambíguo")
        assertEquals(null, result.singleProfile, "Conflito duro nunca produz perfil único, mesmo com o líder bem acima de 75")
    }

    @Test
    fun playerPerspectiveContributesTenPointsAsAConfirmingSignal() {
        // Shooter + warfare (+25) + perspectiva em primeira pessoa (+10) = 35, ainda não unico, mas > sem perspectiva.
        val withoutPerspective = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter"), themes = listOf("warfare"), onlineMax = 8
        ))
        val withPerspective = AutomaticProfileClassifier.classify(signals(
            genres = listOf("shooter"), themes = listOf("warfare"), playerPerspectives = listOf("first person"), onlineMax = 8
        ))
        assertTrue(withPerspective.confidence > withoutPerspective.confidence)
    }

    @Test
    fun digestIsDeterministicAndChangesWhenSignalsChange() {
        val a = signals(genres = listOf("shooter"), onlineMax = 8)
        val b = signals(genres = listOf("shooter"), onlineMax = 8)
        val c = signals(genres = listOf("strategy"), onlineMax = 8)
        assertEquals(AutomaticProfileClassifier.digest(a), AutomaticProfileClassifier.digest(b))
        assertTrue(AutomaticProfileClassifier.digest(a) != AutomaticProfileClassifier.digest(c))
    }

    @Test
    fun digestIsCaseInsensitiveRegardlessOfCallerNormalization() {
        val lower = signals(genres = listOf("shooter"), themes = listOf("warfare"))
        val mixedCase = signals(genres = listOf("Shooter"), themes = listOf("Warfare"))
        assertEquals(AutomaticProfileClassifier.digest(lower), AutomaticProfileClassifier.digest(mixedCase))
    }

    @Test
    fun digestDoesNotCollapseDifferentListsThatShareJoinedCharacters() {
        val a = signals(genres = listOf("a,b"), onlineMax = 8)
        val b = signals(genres = listOf("a", "b"), onlineMax = 8)
        assertTrue(AutomaticProfileClassifier.digest(a) != AutomaticProfileClassifier.digest(b))
    }

    @Test
    fun classifierVersionIsAlwaysTheSameVersionedValue() {
        val result = AutomaticProfileClassifier.classify(signals(onlineMax = 2))
        assertEquals("igdb-auto-classifier-v1", result.classifierVersion)
    }

    // Achado do Renan, 3a rodada: MOBA e a confirmação não podem vir do mesmo campo mesmo
    // quando ambos aparecem em `keywords` (ou ambos em `themes`) — não só quando ambos vêm
    // de `genres`. O sinal explícito de MOBA olha só `genres`; se "moba" aparecer em
    // `keywords`/`themes` sem também aparecer em `genres`, não conta como sinal explícito,
    // então não há nada para a confirmação confirmar.
    @Test
    fun mobaAndConfirmationBothInKeywordsNeverProduceASingleProfile() {
        val result = AutomaticProfileClassifier.classify(signals(
            keywords = listOf("moba", "esports"), onlineMax = 2
        ))
        assertTrue(result.eligible)
        assertEquals(null, result.singleProfile, "MOBA e a confirmação saindo do mesmo campo (keywords) nunca podem produzir perfil único")
    }

    @Test
    fun mobaAndConfirmationBothInThemesNeverProduceASingleProfile() {
        val result = AutomaticProfileClassifier.classify(signals(
            themes = listOf("moba", "competitive"), onlineMax = 2
        ))
        assertTrue(result.eligible)
        assertEquals(null, result.singleProfile, "MOBA e a confirmação saindo do mesmo campo (themes) nunca podem produzir perfil único")
    }

    // Franquia (achado do Renan, 2a rodada): a Decisão 160 previa um `+5` de franquia, mas
    // a Fatia 1 não tem uma fonte confiável de "franquia conhecida -> perfil" (o nome da
    // franquia em si não indica gênero). Em vez de simular uma confirmação frágil, o campo
    // continua sendo aceito e entra no digest (muda a evidência quando o IGDB atualiza a
    // franquia de um jogo), mas contribui 0 ao score — deferido para uma fatia futura com
    // mapa curado de franquia -> perfil, formalizado como nota de revisão na Decisão 160
    // (ver docs/DECISOES.md) em vez de implementado com dados insuficientes.
    @Test
    fun franchiseFieldIsAcceptedAndAffectsDigestButContributesZeroToScoreInFatia1() {
        val without = signals(genres = listOf("shooter"), onlineMax = 8)
        val withFranchise = signals(genres = listOf("shooter"), franchises = listOf("call of duty"), onlineMax = 8)
        val resultWithout = AutomaticProfileClassifier.classify(without)
        val resultWith = AutomaticProfileClassifier.classify(withFranchise)
        assertEquals(resultWithout.confidence, resultWith.confidence, "Franquia não pode mudar o score na Fatia 1 (deferido)")
        assertEquals(resultWithout.candidateProfiles, resultWith.candidateProfiles)
        assertTrue(
            AutomaticProfileClassifier.digest(without) != AutomaticProfileClassifier.digest(withFranchise),
            "Franquia precisa mudar o digest mesmo sem mudar o score"
        )
    }

    /**
     * Corpus fixo dos 54 jogos reais do catálogo (Decisão 160, critério de aceite 2),
     * com sinais genres/themes/keywords/gameModes consultados ao vivo na API do IGDB em
     * 29/11/2026. `onlineCoop = true` é forçado para todos — elegibilidade já tem cobertura
     * própria (ver testes acima); este corpus testa só a lógica de pontuação/candidatos.
     * A invariante de segurança da Decisão 160 não é "sempre acertar o perfil" — é "nunca
     * comprometer-se com um perfil único ERRADO". Como qualquer ambiguidade agora sempre
     * devolve os três perfis como candidatos (fix desta rodada), o perfil real já está
     * garantido por construção sempre que o classificador não emite `singleProfile`. O que
     * este teste de regressão protege é a outra ponta: se algum dia o classificador ficar
     * mais confiante (novo sinal, novo peso), ele nunca pode emitir um `singleProfile`
     * que contradiga o perfil hoje curado para estes 54 jogos reais.
     */
    private data class CorpusEntry(
        val id: String,
        val currentProfile: QualityProfileId,
        val genres: List<String>,
        val themes: List<String>,
        val keywords: List<String>,
        val gameModes: List<String>
    )

    private val realGameCorpus: List<CorpusEntry> = listOf(
        CorpusEntry(id = "fortnite", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Simulator"), themes = listOf("Action", "Survival", "Sandbox", "Open world"), keywords = listOf("basketball", "3d", "construction", "driving", "crossover", "pve"), gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Split screen", "Battle Royale")),
        CorpusEntry(id = "call-of-duty-mobile", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical", "Adventure"), themes = listOf("Action", "Warfare"), keywords = listOf("free-to-play", "online multiplayer", "warrior", "mobile games"), gameModes = listOf("Single player", "Multiplayer")),
        CorpusEntry(id = "free-fire", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Strategy"), themes = listOf("Action"), keywords = listOf("digital distribution", "battle royales"), gameModes = listOf("Multiplayer", "Battle Royale")),
        CorpusEntry(id = "pubg-mobile", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Strategy"), themes = listOf("Action"), keywords = listOf("modern warfare", "motorcycle", "murder", "pvp", "skydiving", "hand-to-hand combat"), gameModes = listOf("Battle Royale")),
        CorpusEntry(id = "brawl-stars", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Shooter", "Strategy", "MOBA"), themes = listOf("Action"), keywords = listOf("competitive", "brawler", "twin stick"), gameModes = listOf("Multiplayer", "Co-operative")),
        CorpusEntry(id = "wild-rift", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Strategy", "MOBA"), themes = listOf("Action", "Fantasy"), keywords = listOf("esports", "competitve"), gameModes = listOf("Multiplayer")),
        CorpusEntry(id = "roblox", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Platform", "Simulator", "Adventure"), themes = listOf("Action", "Sandbox", "Kids", "Open world"), keywords = listOf("minigames", "tycoon", "creative", "game creator", "in-game currency", "free-to-play"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "minecraft", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Simulator", "Adventure", "Arcade"), themes = listOf("Action", "Fantasy", "Survival", "Sandbox", "Kids", "Open world", "4X (explore, expand, exploit, and exterminate)"), keywords = listOf("zombies", "exploration", "monsters", "wizards", "dragons", "crafting"), gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Split screen", "Massively Multiplayer Online (MMO)")),
        CorpusEntry(id = "apex-legends", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical"), themes = listOf("Action", "Science fiction"), keywords = listOf("thief", "comics", "squad based", "crafting", "pvp", "soldier"), gameModes = listOf("Multiplayer", "Co-operative", "Battle Royale")),
        CorpusEntry(id = "blood-strike", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Strategy", "Adventure"), themes = listOf("Action"), keywords = listOf("multiplayer fps"), gameModes = listOf("Multiplayer", "Co-operative", "Battle Royale")),
        CorpusEntry(id = "cs2", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical"), themes = listOf("Action", "Warfare"), keywords = listOf("loot boxes", "terrorists", "competitve", "bombs"), gameModes = listOf("Single player", "Multiplayer")),
        CorpusEntry(id = "dota2", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Strategy", "MOBA"), themes = listOf("Action", "Fantasy", "Warfare"), keywords = listOf("ghosts", "bloody", "magic", "grinding", "death", "horse"), gameModes = listOf("Multiplayer", "Co-operative")),
        CorpusEntry(id = "eafc", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Simulator", "Sport"), themes = listOf("Non-fiction"), keywords = listOf("soccer", "football"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "league-of-legends", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Role-playing (RPG)", "Strategy", "MOBA"), themes = listOf("Action", "Fantasy"), keywords = listOf("multiplayer online battle arena", "esports", "free-to-play", "loot boxes", "rat", "pax east 2016"), gameModes = listOf("Multiplayer", "Co-operative")),
        CorpusEntry(id = "palworld", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Shooter", "Role-playing (RPG)", "Hack and slash/Beat 'em up", "Adventure", "Indie"), themes = listOf("Action", "Survival", "Sandbox", "Open world"), keywords = listOf("anime", "3d", "crafting", "pve", "cute", "steam achievements"), gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Massively Multiplayer Online (MMO)")),
        CorpusEntry(id = "rainbow-six", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical"), themes = listOf("Action", "Warfare"), keywords = listOf("modern warfare", "espionage", "achievements", "hostages", "crime", "no jumping"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "rocket-league", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Racing", "Sport", "Indie"), themes = listOf("Action", "Science fiction"), keywords = listOf("vehicular combat", "soccer", "football", "basketball", "cyberpunk", "crossover"), gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Split screen")),
        CorpusEntry(id = "rust", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Shooter"), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Single player")),
        CorpusEntry(id = "valorant", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical"), themes = listOf("Action", "Fantasy", "Science fiction"), keywords = listOf("class-based", "cartoon graphics", "free-to-play", "kill feed", "voice chat", "text dialogue"), gameModes = listOf("Multiplayer")),
        CorpusEntry(id = "warzone", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical"), themes = listOf("Action", "Warfare"), keywords = listOf("free-to-play"), gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Battle Royale")),
        CorpusEntry(id = "rainbow-six-mobile", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter"), themes = listOf("Action", "Warfare"), keywords = emptyList(), gameModes = listOf("Multiplayer")),
        CorpusEntry(id = "rocket-league-sideswipe", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Sport", "Strategy"), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer")),
        CorpusEntry(id = "dead-by-daylight", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Strategy"), themes = listOf("Action", "Horror", "Survival", "Stealth"), keywords = listOf("pvp", "gore", "atmospheric", "survival horror", "downloadable content", "asymmetrical survival horror"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "for-honor", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Fighting", "Hack and slash/Beat 'em up"), themes = listOf("Action", "Historical"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "borderlands-3", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Shooter", "Role-playing (RPG)", "Adventure"), themes = listOf("Action", "Fantasy", "Comedy", "Open world"), keywords = listOf("looter shooter", "the game awards - best action-adventure game - nominee", "the game awards - best multiplayer game - nominee", "available on - luna plus"), gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Split screen")),
        CorpusEntry(id = "new-world", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Role-playing (RPG)", "Adventure"), themes = listOf("Action", "Sandbox"), keywords = listOf("digital distribution", "seasons", "streamer game", "twitch integration"), gameModes = listOf("Multiplayer", "Co-operative", "Massively Multiplayer Online (MMO)")),
        CorpusEntry(id = "squid-game-unleashed", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = emptyList(), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Multiplayer")),
        CorpusEntry(id = "warhammer-darktide", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Shooter", "Role-playing (RPG)", "Adventure", "Indie"), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "marvel-snap", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Strategy", "Card & Board Game"), themes = listOf("Fantasy", "Science fiction"), keywords = emptyList(), gameModes = listOf("Multiplayer")),
        CorpusEntry(id = "the-outlast-trials", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Adventure", "Indie"), themes = listOf("Action", "Horror", "Survival"), keywords = listOf("psychological horror", "character customization", "dark", "survival horror"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "tribes-of-midgard", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Fighting", "Role-playing (RPG)", "Adventure", "Indie"), themes = listOf("Action", "Survival"), keywords = listOf("norse mythology"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "crossfar", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Strategy"), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer")),
        CorpusEntry(id = "lost-rift", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Simulator", "Adventure", "Indie"), themes = listOf("Action", "Survival"), keywords = listOf("ai-generated artwork", "nextfest june 2025"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "star-wars-hunters", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Shooter", "Strategy", "Adventure", "MOBA"), themes = listOf("Action", "Fantasy", "Science fiction"), keywords = listOf("canon star wars"), gameModes = listOf("Single player", "Multiplayer", "Battle Royale")),
        CorpusEntry(id = "rematch", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Sport", "Indie"), themes = listOf("Action"), keywords = listOf("soccer"), gameModes = listOf("Multiplayer", "Co-operative")),
        CorpusEntry(id = "predecessor", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Shooter", "Strategy", "MOBA"), themes = listOf("Action", "Science fiction"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "super-mega-baseball-4", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Simulator", "Sport"), themes = listOf("Kids"), keywords = listOf("baseball"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "marauders", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical"), themes = listOf("Action", "Science fiction", "Survival"), keywords = listOf("space simulation", "military", "combat"), gameModes = listOf("Multiplayer", "Co-operative")),
        CorpusEntry(id = "legacy-steel-and-sorcery", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = emptyList(), themes = emptyList(), keywords = emptyList(), gameModes = emptyList()),
        CorpusEntry(id = "ninjala", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Fighting"), themes = listOf("Action"), keywords = listOf("ninja", "pvp", "nintendo switch ir motion camera"), gameModes = listOf("Single player", "Multiplayer")),
        CorpusEntry(id = "roller-champions", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Racing", "Simulator", "Sport"), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "ghost-recon-breakpoint", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Shooter", "Adventure"), themes = listOf("Action", "Open world", "Warfare"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "dark-alliance", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Role-playing (RPG)"), themes = listOf("Action", "Fantasy"), keywords = emptyList(), gameModes = listOf("Co-operative")),
        CorpusEntry(id = "wolcen-lords-of-mayhem", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Role-playing (RPG)", "Hack and slash/Beat 'em up", "Adventure", "Indie"), themes = listOf("Action", "Fantasy", "Horror", "Historical", "Open world"), keywords = listOf("orcs", "medieval", "character customization", "crafting", "action-adventure", "random level generation"), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "streamline", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Sport", "Strategy", "Hack and slash/Beat 'em up", "Indie"), themes = listOf("Action"), keywords = listOf("arena", "fast paced", "online", "digital distribution", "pax east 2016", "streamer game"), gameModes = listOf("Single player", "Multiplayer")),
        CorpusEntry(id = "tacticool", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Strategy", "Tactical"), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer", "Co-operative")),
        CorpusEntry(id = "ghost-war", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Role-playing (RPG)"), themes = emptyList(), keywords = listOf("halloween", "funny"), gameModes = listOf("Single player")),
        CorpusEntry(id = "overwatch-2", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = emptyList(), themes = listOf("Action"), keywords = listOf("free-to-play"), gameModes = listOf("Multiplayer", "Co-operative")),
        CorpusEntry(id = "clash-royale", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Real Time Strategy (RTS)", "Strategy", "Tactical", "Card & Board Game"), themes = listOf("Action", "Fantasy"), keywords = listOf("tower defense", "medieval", "deck-building", "auto battler"), gameModes = listOf("Multiplayer")),
        CorpusEntry(id = "pokemon-unite", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Strategy", "MOBA"), themes = listOf("Action", "Fantasy"), keywords = listOf("multiplayer online battle arena"), gameModes = listOf("Multiplayer", "Co-operative")),
        CorpusEntry(id = "genshin-impact", currentProfile = QualityProfileId.CASUAL_REALTIME, genres = listOf("Role-playing (RPG)", "Adventure"), themes = listOf("Action", "Fantasy", "Open world"), keywords = emptyList(), gameModes = listOf("Single player", "Multiplayer")),
        CorpusEntry(id = "mobile-legends", currentProfile = QualityProfileId.MOBILE_REALTIME, genres = listOf("Strategy", "Adventure", "MOBA"), themes = listOf("Action", "Fantasy"), keywords = listOf("3d", "multiplayer online battle arena", "esports", "free-to-play", "in-app purchases"), gameModes = listOf("Multiplayer")),
        CorpusEntry(id = "delta-force", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter", "Tactical"), themes = listOf("Action", "Warfare"), keywords = listOf("military", "war", "free-to-play", "modern military", "extraction shooter", "nextfest october 2024"), gameModes = listOf("Single player", "Multiplayer", "Co-operative", "Massively Multiplayer Online (MMO)")),
        CorpusEntry(id = "standoff-2", currentProfile = QualityProfileId.BATTLE_ROYALE_COMPETITIVE, genres = listOf("Shooter"), themes = listOf("Action"), keywords = emptyList(), gameModes = listOf("Multiplayer"))
    )

    @Test
    fun corpusOf54RealCatalogGamesNeverProducesAWrongSingleProfile() {
        val violations = realGameCorpus.mapNotNull { entry ->
            val result = AutomaticProfileClassifier.classify(signals(
                genres = entry.genres.map { it.lowercase() },
                themes = entry.themes.map { it.lowercase() },
                keywords = entry.keywords.map { it.lowercase() },
                gameModes = entry.gameModes.map { it.lowercase() },
                onlineCoop = true
            ))
            val single = result.singleProfile
            if (single != null && single != entry.currentProfile) {
                "${entry.id}: classificador disse ${single} sozinho, perfil real é ${entry.currentProfile}"
            } else null
        }
        assertTrue(
            violations.isEmpty(),
            "Corpus dos 54 jogos reais: ${violations.size} violação(ões) de perfil único errado:\n${violations.joinToString("\n")}"
        )
    }
}
