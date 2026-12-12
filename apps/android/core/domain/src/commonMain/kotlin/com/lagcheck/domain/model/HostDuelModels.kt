package com.lagcheck.domain.model

import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.domain.util.currentTimeMillis
import com.lagcheck.domain.util.formatDecimal
import com.lagcheck.domain.util.parseUri
import com.lagcheck.domain.util.urlDecode
import com.lagcheck.domain.util.urlEncode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Payload canônico e imutável do Duelo de Host no Android (Decisão 112).
 * Trafega inteiramente codificado na URL sob o domínio https://lagcheck.signallq.com/vs
 * sem necessidade de servidor ou banco de dados externo (Custo Zero).
 */
data class HostDuelPayload(
    val gameId: String,
    val regionId: String,
    val p50Ms: Double,
    val packetLossPercent: Double,
    val jitterMs: Double,
    val verdict: GameReadinessVerdict,
    val timestamp: Long = currentTimeMillis() / 1000L,
    val challengerNick: String = "",
    val ttlSeconds: Long = STANDARD_TTL_SECONDS
) {
    companion object {
        const val STANDARD_TTL_SECONDS: Long = 1800L // 30 minutos

        fun parse(uriString: String): HostDuelPayload? {
            val uri = parseUri(uriString) ?: return null

            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "https" && scheme != "lagcheck") return null

            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path?.lowercase().orEmpty()

            val isDuelRoute = (scheme == "https" && host == "lagcheck.signallq.com" && (path == "/vs" || path == "/vs/")) ||
                    (scheme == "lagcheck" && (host == "vs" || path == "/vs" || path == "vs"))
            if (!isDuelRoute) return null

            val rawQuery = uri.rawQuery.orEmpty()
            val params = rawQuery.split("&").filter { it.contains("=") }.associate {
                val parts = it.split("=", limit = 2)
                val key = urlDecode(parts[0]).lowercase()
                val value = urlDecode(parts.getOrElse(1) { "" })
                key to value
            }

            fun value(vararg keys: String): String? {
                for (k in keys) {
                    val v = params[k]
                    if (!v.isNullOrBlank()) return v
                }
                return null
            }

            val game = value("g", "game", "gameid") ?: return null
            val region = value("r", "region", "reg") ?: return null
            val p50 = value("p", "ping", "p50")?.toDoubleOrNull() ?: return null
            val loss = value("l", "loss")?.toDoubleOrNull() ?: return null
            val jitter = value("j", "jitter")?.toDoubleOrNull() ?: return null
            val verdictStr = value("v", "verdict") ?: return null
            val verdict = when (verdictStr.lowercase()) {
                "ready" -> GameReadinessVerdict.READY
                "caution" -> GameReadinessVerdict.CAUTION
                "not_ready", "notready" -> GameReadinessVerdict.NOT_READY
                "inconclusive" -> GameReadinessVerdict.INCONCLUSIVE
                else -> return null
            }
            val ts = value("t", "ts", "timestamp")?.toLongOrNull() ?: return null
            val nick = value("n", "nick", "name").orEmpty().take(16)

            return HostDuelPayload(
                gameId = game.lowercase().trim(),
                regionId = region.lowercase().trim(),
                p50Ms = maxOf(0.0, p50),
                packetLossPercent = maxOf(0.0, minOf(100.0, loss)),
                jitterMs = maxOf(0.0, jitter),
                verdict = verdict,
                timestamp = ts,
                challengerNick = nick
            )
        }
    }

    fun isExpired(nowMs: Long = currentTimeMillis()): Boolean {
        val currentSeconds = nowMs / 1000L
        return (currentSeconds - timestamp) > ttlSeconds
    }

    fun remainingSeconds(nowMs: Long = currentTimeMillis()): Long {
        val currentSeconds = nowMs / 1000L
        val diff = (timestamp + ttlSeconds) - currentSeconds
        return maxOf(0L, diff)
    }

    fun toWebUrl(baseUrl: String = "https://lagcheck.signallq.com/vs"): String {
        val p50Formatted = formatDecimal(p50Ms, 1)
        val lossFormatted = formatDecimal(packetLossPercent, 1)
        val jitterFormatted = formatDecimal(jitterMs, 1)
        val verdictStr = when (verdict) {
            GameReadinessVerdict.READY -> "ready"
            GameReadinessVerdict.CAUTION -> "caution"
            GameReadinessVerdict.NOT_READY -> "not_ready"
            GameReadinessVerdict.INCONCLUSIVE -> "inconclusive"
        }

        val baseQuery = "g=${urlEncode(gameId)}" +
                "&r=${urlEncode(regionId)}" +
                "&p=$p50Formatted" +
                "&l=$lossFormatted" +
                "&j=$jitterFormatted" +
                "&v=$verdictStr" +
                "&t=$timestamp"

        val queryWithNick = if (challengerNick.isNotBlank()) {
            "$baseQuery&n=${urlEncode(challengerNick)}"
        } else {
            baseQuery
        }

        return "$baseUrl?$queryWithNick"
    }

    fun toCustomSchemeUrl(): String = toWebUrl("lagcheck://vs")

    fun generateDiscordShareText(
        gameTitle: String? = null,
        language: ReadinessLanguage = ReadinessLanguage.PT_BR
    ): String {
        val displayGame = gameTitle ?: gameId.replaceFirstChar { it.uppercase() }
        val defaultName = when (language) {
            ReadinessLanguage.PT_BR -> "Alguém"
            ReadinessLanguage.EN -> "Someone"
            ReadinessLanguage.ES -> "Alguien"
        }
        val name = challengerNick.ifBlank { defaultName }
        val pingInt = p50Ms.roundToInt()
        val lossInt = packetLossPercent.roundToInt()
        val link = toWebUrl()

        return when (language) {
            ReadinessLanguage.PT_BR ->
                "[DUELO DE HOST] $name cravou ${pingInt}ms no $displayGame (${lossInt}% perda).\nQuem cria a sala? Aceita o duelo pra ver sua rota:\n$link"
            ReadinessLanguage.EN ->
                "[HOST DUEL] $name hit ${pingInt}ms in $displayGame (${lossInt}% loss).\nWho's hosting the lobby? Accept the duel to check your route:\n$link"
            ReadinessLanguage.ES ->
                "[DUELO DE HOST] $name marcó ${pingInt}ms en $displayGame (${lossInt}% pérdida).\n¿Quién crea la sala? Acepta el duelo para ver tu ruta:\n$link"
        }
    }
}

enum class HostDuelWinner {
    CHALLENGER,
    OPPONENT,
    TIE
}

data class HostDuelResolution(
    val winner: HostDuelWinner,
    val deltaMs: Double,
    val headline: String,
    val subheadline: String,
    val challengerLead: Boolean
)

object HostDuelResolver {

    private fun rank(verdict: GameReadinessVerdict): Int = when (verdict) {
        GameReadinessVerdict.READY -> 3
        GameReadinessVerdict.CAUTION -> 2
        GameReadinessVerdict.NOT_READY -> 1
        GameReadinessVerdict.INCONCLUSIVE -> 0
    }

    fun resolve(
        challenger: HostDuelPayload,
        opponent: HostDuelPayload,
        challengerDisplayName: String? = null,
        opponentDisplayName: String? = null,
        language: ReadinessLanguage = ReadinessLanguage.PT_BR
    ): HostDuelResolution {
        val defaultChallenger = when (language) {
            ReadinessLanguage.PT_BR -> "Desafiante"
            ReadinessLanguage.EN -> "Challenger"
            ReadinessLanguage.ES -> "Desafiante"
        }
        val defaultOpponent = when (language) {
            ReadinessLanguage.PT_BR -> "Você"
            ReadinessLanguage.EN -> "You"
            ReadinessLanguage.ES -> "Tú"
        }
        val cName = challengerDisplayName ?: challenger.challengerNick.ifBlank { defaultChallenger }
        val oName = opponentDisplayName ?: opponent.challengerNick.ifBlank { defaultOpponent }
        val opponentIsSecondPerson = opponentDisplayName == null && opponent.challengerNick.isBlank()
        val delta = abs(challenger.p50Ms - opponent.p50Ms)
        val deltaRounded = delta.roundToInt()

        fun winnerHeadline(winnerName: String, isSecondPerson: Boolean): String = when (language) {
            ReadinessLanguage.PT_BR -> "${winnerName.uppercase()} PUXA A RANKED"
            ReadinessLanguage.EN -> if (isSecondPerson) "YOU HOST THE LOBBY" else "${winnerName.uppercase()} HOSTS THE LOBBY"
            ReadinessLanguage.ES -> if (isSecondPerson) "TÚ CREAS LA SALA" else "${winnerName.uppercase()} CREA LA SALA"
        }

        fun stabilitySubheadline(winnerName: String, isSecondPerson: Boolean): String = when (language) {
            ReadinessLanguage.PT_BR -> "$winnerName tem rota mais estável sob carga."
            ReadinessLanguage.EN -> if (isSecondPerson) "You have a more stable route under load." else "$winnerName has a more stable route under load."
            ReadinessLanguage.ES -> if (isSecondPerson) "Tienes una ruta más estable bajo carga." else "$winnerName tiene una ruta más estable bajo carga."
        }

        fun lossSubheadline(winnerName: String, isSecondPerson: Boolean, winLoss: Int, loseLoss: Int): String = when (language) {
            ReadinessLanguage.PT_BR -> "$winnerName sofreu menos perda de pacotes (${winLoss}% vs ${loseLoss}%)."
            ReadinessLanguage.EN -> if (isSecondPerson) "You had less packet loss (${winLoss}% vs ${loseLoss}%)." else "$winnerName had less packet loss (${winLoss}% vs ${loseLoss}%)."
            ReadinessLanguage.ES -> if (isSecondPerson) "Tuviste menos pérdida de paquetes (${winLoss}% vs ${loseLoss}%)." else "$winnerName tuvo menos pérdida de paquetes (${winLoss}% vs ${loseLoss}%)."
        }

        fun fasterSubheadline(): String = when (language) {
            ReadinessLanguage.PT_BR -> "Rota $deltaRounded ms mais rápida e estável sob carga."
            ReadinessLanguage.EN -> "Route is $deltaRounded ms faster and stable under load."
            ReadinessLanguage.ES -> "Ruta $deltaRounded ms más rápida y estable bajo carga."
        }

        val cRank = rank(challenger.verdict)
        val oRank = rank(opponent.verdict)

        // 1. Desempate por Veredito
        if (cRank != oRank) {
            return if (cRank > oRank) {
                HostDuelResolution(
                    winner = HostDuelWinner.CHALLENGER,
                    deltaMs = delta,
                    headline = winnerHeadline(cName, isSecondPerson = false),
                    subheadline = stabilitySubheadline(cName, isSecondPerson = false),
                    challengerLead = true
                )
            } else {
                HostDuelResolution(
                    winner = HostDuelWinner.OPPONENT,
                    deltaMs = delta,
                    headline = winnerHeadline(oName, isSecondPerson = opponentIsSecondPerson),
                    subheadline = stabilitySubheadline(oName, isSecondPerson = opponentIsSecondPerson),
                    challengerLead = false
                )
            }
        }

        // 2. Mesmo veredito: avaliar perda de pacotes (se delta > 0.5%)
        val lossDiff = challenger.packetLossPercent - opponent.packetLossPercent
        if (abs(lossDiff) > 0.5) {
            val cLoss = challenger.packetLossPercent.roundToInt()
            val oLoss = opponent.packetLossPercent.roundToInt()
            return if (lossDiff < 0) {
                HostDuelResolution(
                    winner = HostDuelWinner.CHALLENGER,
                    deltaMs = delta,
                    headline = winnerHeadline(cName, isSecondPerson = false),
                    subheadline = lossSubheadline(cName, isSecondPerson = false, winLoss = cLoss, loseLoss = oLoss),
                    challengerLead = true
                )
            } else {
                HostDuelResolution(
                    winner = HostDuelWinner.OPPONENT,
                    deltaMs = delta,
                    headline = winnerHeadline(oName, isSecondPerson = opponentIsSecondPerson),
                    subheadline = lossSubheadline(oName, isSecondPerson = opponentIsSecondPerson, winLoss = oLoss, loseLoss = cLoss),
                    challengerLead = false
                )
            }
        }

        // 3. Mesma estabilidade: Menor latência P50 vence (se delta >= 1.0 ms)
        if (delta >= 1.0) {
            return if (challenger.p50Ms < opponent.p50Ms) {
                HostDuelResolution(
                    winner = HostDuelWinner.CHALLENGER,
                    deltaMs = delta,
                    headline = winnerHeadline(cName, isSecondPerson = false),
                    subheadline = fasterSubheadline(),
                    challengerLead = true
                )
            } else {
                HostDuelResolution(
                    winner = HostDuelWinner.OPPONENT,
                    deltaMs = delta,
                    headline = winnerHeadline(oName, isSecondPerson = opponentIsSecondPerson),
                    subheadline = fasterSubheadline(),
                    challengerLead = false
                )
            }
        }

        // 4. Empate técnico
        val tieHeadline = when (language) {
            ReadinessLanguage.PT_BR -> "EMPATE NO LOBBY"
            ReadinessLanguage.EN -> "LOBBY TIE"
            ReadinessLanguage.ES -> "EMPATE EN EL LOBBY"
        }
        val tieSubheadline = when (language) {
            ReadinessLanguage.PT_BR -> "Ambas as conexões têm a mesma qualidade e latência."
            ReadinessLanguage.EN -> "Both connections have the same quality and latency."
            ReadinessLanguage.ES -> "Ambas conexiones tienen la misma calidad y latencia."
        }
        return HostDuelResolution(
            winner = HostDuelWinner.TIE,
            deltaMs = delta,
            headline = tieHeadline,
            subheadline = tieSubheadline,
            challengerLead = false
        )
    }
}
