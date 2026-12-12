package com.lagcheck.domain.rules

import com.lagcheck.domain.model.AppDeepLink
import com.lagcheck.domain.model.DeepLinkParser
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.HostDuelPayload
import com.lagcheck.domain.model.HostDuelResolver
import com.lagcheck.domain.model.HostDuelWinner
import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.domain.presentation.UiStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostDuelModelsTest {

    @Test
    fun testPayloadSerializationAndParsingRoundtrip() {
        val original = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 18.4,
            packetLossPercent = 0.0,
            jitterMs = 1.2,
            verdict = GameReadinessVerdict.READY,
            timestamp = 1730848800L,
            challengerNick = "Luiz"
        )

        val webUrl = original.toWebUrl()
        assertTrue(webUrl.contains("https://lagcheck.signallq.com/vs"))
        assertTrue(webUrl.contains("g=valorant"))
        assertTrue(webUrl.contains("n=Luiz"))

        val parsed = HostDuelPayload.parse(webUrl)
        assertNotNull(parsed)
        assertEquals("valorant", parsed?.gameId)
        assertEquals("sa-east-1", parsed?.regionId)
        assertEquals(18.4, parsed?.p50Ms ?: 0.0, 0.1)
        assertEquals(0.0, parsed?.packetLossPercent ?: 0.0, 0.1)
        assertEquals(1.2, parsed?.jitterMs ?: 0.0, 0.1)
        assertEquals(GameReadinessVerdict.READY, parsed?.verdict)
        assertEquals(1730848800L, parsed?.timestamp)
        assertEquals("Luiz", parsed?.challengerNick)
    }

    @Test
    fun testParsesCustomSchemeDuelUrl() {
        val customUrl = "lagcheck://vs?g=cs2&r=sao_paulo&p=24.5&l=1.0&j=3.0&v=caution&t=1730848800&n=FalleN"
        val parsed = HostDuelPayload.parse(customUrl)

        assertNotNull(parsed)
        assertEquals("cs2", parsed?.gameId)
        assertEquals("FalleN", parsed?.challengerNick)
        assertEquals(GameReadinessVerdict.CAUTION, parsed?.verdict)
    }

    @Test
    fun testDeepLinkParserRecognizesHostDuel() {
        val url = "https://lagcheck.signallq.com/vs?g=valorant&r=sa-east-1&p=18.0&l=0.0&j=1.0&v=ready&t=1730848800&n=Luiz"
        val deepLink = DeepLinkParser.parse(url)

        assertTrue(deepLink is AppDeepLink.HostDuel)
        val payload = (deepLink as AppDeepLink.HostDuel).payload
        assertEquals("Luiz", payload.challengerNick)
        assertEquals(18.0, payload.p50Ms, 0.01)
    }

    @Test
    fun testTTLAndExpirationLogic() {
        val fixedTs = 1730848800L
        val fixedNowMs = fixedTs * 1000L

        val payload = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 18.0,
            packetLossPercent = 0.0,
            jitterMs = 1.0,
            verdict = GameReadinessVerdict.READY,
            timestamp = fixedTs
        )

        // No instante de criação
        assertFalse(payload.isExpired(fixedNowMs))
        assertEquals(1800L, payload.remainingSeconds(fixedNowMs))

        // 15 minutos depois
        val midMs = (fixedTs + 900L) * 1000L
        assertFalse(payload.isExpired(midMs))
        assertEquals(900L, payload.remainingSeconds(midMs))

        // 31 minutos depois: expirado
        val expiredMs = (fixedTs + 1860L) * 1000L
        assertTrue(payload.isExpired(expiredMs))
        assertEquals(0L, payload.remainingSeconds(expiredMs))
    }

    @Test
    fun testResolutionReadyVsCautionFavorsReadyRegardlessOfPing() {
        val challengerReady = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 35.0, // Maior ping
            packetLossPercent = 0.0,
            jitterMs = 1.0,
            verdict = GameReadinessVerdict.READY,
            challengerNick = "Luiz"
        )

        val opponentCaution = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 20.0, // Menor ping bruto, mas oscilando
            packetLossPercent = 2.0,
            jitterMs = 15.0,
            verdict = GameReadinessVerdict.CAUTION,
            challengerNick = "Pedro"
        )

        val resolution = HostDuelResolver.resolve(challengerReady, opponentCaution)
        assertEquals(HostDuelWinner.CHALLENGER, resolution.winner)
        assertTrue(resolution.challengerLead)
        assertTrue(resolution.headline.contains("LUIZ PUXA A RANKED"))
    }

    @Test
    fun testResolutionTiebreakByP50WhenBothReady() {
        val luiz = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 18.0,
            packetLossPercent = 0.0,
            jitterMs = 1.0,
            verdict = GameReadinessVerdict.READY,
            challengerNick = "Luiz"
        )

        val pedro = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 46.0,
            packetLossPercent = 0.0,
            jitterMs = 1.5,
            verdict = GameReadinessVerdict.READY,
            challengerNick = "Pedro"
        )

        val resolution = HostDuelResolver.resolve(luiz, pedro)
        assertEquals(HostDuelWinner.CHALLENGER, resolution.winner)
        assertEquals(28.0, resolution.deltaMs, 0.1)
        assertTrue(resolution.headline.contains("LUIZ PUXA A RANKED"))
    }

    @Test
    fun testDiscordShareTextFormat() {
        val payload = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 18.2,
            packetLossPercent = 0.0,
            jitterMs = 1.0,
            verdict = GameReadinessVerdict.READY,
            challengerNick = "Luiz"
        )

        val text = payload.generateDiscordShareText()
        assertTrue(text.contains("[DUELO DE HOST] Luiz cravou 18ms no Valorant (0% perda)."))
        assertTrue(text.contains("https://lagcheck.signallq.com/vs?"))
    }

    @Test
    fun testDiscordShareTextLocalizedEnAndEsWithNickAndDefaultName() {
        val withNick = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 18.2,
            packetLossPercent = 1.0,
            jitterMs = 1.0,
            verdict = GameReadinessVerdict.READY,
            challengerNick = "Luiz"
        )
        val withoutNick = withNick.copy(challengerNick = "")

        val ptDefault = withoutNick.generateDiscordShareText(language = ReadinessLanguage.PT_BR)
        assertTrue(ptDefault.contains("[DUELO DE HOST] Alguém cravou 18ms no Valorant (1% perda)."))
        assertTrue(ptDefault.contains("Quem cria a sala? Aceita o duelo pra ver sua rota:"))
        assertTrue(ptDefault.contains("https://lagcheck.signallq.com/vs?"))

        val enNick = withNick.generateDiscordShareText(gameTitle = "Valorant", language = ReadinessLanguage.EN)
        assertTrue(enNick.contains("[HOST DUEL] Luiz hit 18ms in Valorant (1% loss)."))
        assertTrue(enNick.contains("Who's hosting the lobby? Accept the duel to check your route:"))
        assertTrue(enNick.contains("https://lagcheck.signallq.com/vs?"))

        val enDefault = withoutNick.generateDiscordShareText(gameTitle = "Valorant", language = ReadinessLanguage.EN)
        assertTrue(enDefault.contains("[HOST DUEL] Someone hit 18ms in Valorant (1% loss)."))

        val esNick = withNick.generateDiscordShareText(gameTitle = "Valorant", language = ReadinessLanguage.ES)
        assertTrue(esNick.contains("[DUELO DE HOST] Luiz marcó 18ms en Valorant (1% pérdida)."))
        assertTrue(esNick.contains("¿Quién crea la sala? Acepta el duelo para ver tu ruta:"))
        assertTrue(esNick.contains("https://lagcheck.signallq.com/vs?"))

        val esDefault = withoutNick.generateDiscordShareText(gameTitle = "Valorant", language = ReadinessLanguage.ES)
        assertTrue(esDefault.contains("[DUELO DE HOST] Alguien marcó 18ms en Valorant (1% pérdida)."))
    }

    @Test
    fun testResolutionLocalizedEnAndEsAllBranchesAndDefaultNames() {
        val ready = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 35.0,
            packetLossPercent = 0.0,
            jitterMs = 1.0,
            verdict = GameReadinessVerdict.READY,
            challengerNick = ""
        )
        val caution = HostDuelPayload(
            gameId = "valorant",
            regionId = "sa-east-1",
            p50Ms = 20.0,
            packetLossPercent = 2.0,
            jitterMs = 15.0,
            verdict = GameReadinessVerdict.CAUTION,
            challengerNick = ""
        )

        // 1. Desempate por veredito (desafiante sem nick vence em EN e ES)
        val enChallengerWins = HostDuelResolver.resolve(ready, caution, language = ReadinessLanguage.EN)
        assertEquals(HostDuelWinner.CHALLENGER, enChallengerWins.winner)
        assertEquals("CHALLENGER HOSTS THE LOBBY", enChallengerWins.headline)
        assertEquals("Challenger has a more stable route under load.", enChallengerWins.subheadline)

        val esChallengerWins = HostDuelResolver.resolve(ready, caution, language = ReadinessLanguage.ES)
        assertEquals(HostDuelWinner.CHALLENGER, esChallengerWins.winner)
        assertEquals("DESAFIANTE CREA LA SALA", esChallengerWins.headline)
        assertEquals("Desafiante tiene una ruta más estable bajo carga.", esChallengerWins.subheadline)

        // 1b. Oponente sem nick ("Você"/"You"/"Tú") vence por veredito
        val enOpponentWins = HostDuelResolver.resolve(caution, ready, language = ReadinessLanguage.EN)
        assertEquals(HostDuelWinner.OPPONENT, enOpponentWins.winner)
        assertEquals("YOU HOST THE LOBBY", enOpponentWins.headline)
        assertEquals("You have a more stable route under load.", enOpponentWins.subheadline)

        val esOpponentWins = HostDuelResolver.resolve(caution, ready, language = ReadinessLanguage.ES)
        assertEquals(HostDuelWinner.OPPONENT, esOpponentWins.winner)
        assertEquals("TÚ CREAS LA SALA", esOpponentWins.headline)
        assertEquals("Tienes una ruta más estable bajo carga.", esOpponentWins.subheadline)

        // 2. Desempate por perda de pacotes (> 0.5%)
        val lowLoss = ready.copy(packetLossPercent = 0.0, challengerNick = "Luiz")
        val highLoss = ready.copy(packetLossPercent = 3.0, challengerNick = "")

        val enLoss = HostDuelResolver.resolve(lowLoss, highLoss, language = ReadinessLanguage.EN)
        assertEquals(HostDuelWinner.CHALLENGER, enLoss.winner)
        assertEquals("LUIZ HOSTS THE LOBBY", enLoss.headline)
        assertEquals("Luiz had less packet loss (0% vs 3%).", enLoss.subheadline)

        val esLossOpponent = HostDuelResolver.resolve(highLoss, lowLoss.copy(challengerNick = ""), language = ReadinessLanguage.ES)
        assertEquals(HostDuelWinner.OPPONENT, esLossOpponent.winner)
        assertEquals("TÚ CREAS LA SALA", esLossOpponent.headline)
        assertEquals("Tuviste menos pérdida de paquetes (0% vs 3%).", esLossOpponent.subheadline)

        // 3. Desempate por latência P50 (>= 1.0 ms)
        val fast = ready.copy(p50Ms = 18.0, challengerNick = "Luiz")
        val slow = ready.copy(p50Ms = 30.0, challengerNick = "Pedro")

        val enLatency = HostDuelResolver.resolve(fast, slow, language = ReadinessLanguage.EN)
        assertEquals(HostDuelWinner.CHALLENGER, enLatency.winner)
        assertEquals("LUIZ HOSTS THE LOBBY", enLatency.headline)
        assertEquals("Route is 12 ms faster and stable under load.", enLatency.subheadline)

        val esLatency = HostDuelResolver.resolve(fast, slow, language = ReadinessLanguage.ES)
        assertEquals(HostDuelWinner.CHALLENGER, esLatency.winner)
        assertEquals("LUIZ CREA LA SALA", esLatency.headline)
        assertEquals("Ruta 12 ms más rápida y estable bajo carga.", esLatency.subheadline)

        // 4. Empate técnico
        val tieA = ready.copy(p50Ms = 20.0, packetLossPercent = 0.0)
        val tieB = ready.copy(p50Ms = 20.4, packetLossPercent = 0.1)

        val enTie = HostDuelResolver.resolve(tieA, tieB, language = ReadinessLanguage.EN)
        assertEquals(HostDuelWinner.TIE, enTie.winner)
        assertEquals("LOBBY TIE", enTie.headline)
        assertEquals("Both connections have the same quality and latency.", enTie.subheadline)

        val esTie = HostDuelResolver.resolve(tieA, tieB, language = ReadinessLanguage.ES)
        assertEquals(HostDuelWinner.TIE, esTie.winner)
        assertEquals("EMPATE EN EL LOBBY", esTie.headline)
        assertEquals("Ambas conexiones tienen la misma calidad y latencia.", esTie.subheadline)
    }

    @Test
    fun testHostDuelUiStringsAreTranslatedToEnglishAndSpanish() {
        assertEquals("Host Duel", UiStrings.translate("Duelo de Host", ReadinessLanguage.EN))
        assertEquals("Duelo de Host", UiStrings.translate("Duelo de Host", ReadinessLanguage.ES))

        assertEquals("Route Scoreboard:", UiStrings.translate("Placar da Rota:", ReadinessLanguage.EN))
        assertEquals("Marcador de Ruta:", UiStrings.translate("Placar da Rota:", ReadinessLanguage.ES))

        assertEquals("Matchup link:", UiStrings.translate("Link do confronto:", ReadinessLanguage.EN))
        assertEquals("Enlace del duelo:", UiStrings.translate("Link do confronto:", ReadinessLanguage.ES))

        assertEquals(
            "0.4% loss · 2ms jitter",
            UiStrings.translateFormat("%s%% perda · %dms jitter", ReadinessLanguage.EN, "0.4", 2)
        )
        assertEquals(
            "0,4% pérdida · 2ms jitter",
            UiStrings.translateFormat("%s%% perda · %dms jitter", ReadinessLanguage.ES, "0,4", 2)
        )

        assertEquals(
            "• Luiz: 18ms (0% loss)",
            UiStrings.translateFormat("• %s: %dms (%d%% perda)", ReadinessLanguage.EN, "Luiz", 18, 0)
        )
        assertEquals(
            "• Luiz: 18ms (0% pérdida)",
            UiStrings.translateFormat("• %s: %dms (%d%% perda)", ReadinessLanguage.ES, "Luiz", 18, 0)
        )
    }
}
