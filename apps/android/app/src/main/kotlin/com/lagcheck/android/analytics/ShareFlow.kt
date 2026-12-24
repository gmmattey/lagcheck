package com.lagcheck.android.analytics

import java.util.UUID

/** Origem da entrada de um teste (`entry_origin`). */
enum class EntryOrigin { HOME, GAME, HISTORY, RETEST, WIDGET, REMINDER, DUEL;
    val value: String get() = name.lowercase()
}

/**
 * Como a região medida foi definida (`region_selection`). [source] é o devolvido pela regra da Decisão 177.
 */
internal fun regionSelectionOf(
    source: String,
    testChoice: String?,
    settingsRegion: String?,
    remembered: String?,
    available: List<String>,
    suggested: List<String>
): String {
    // Escolha salva que não pôde ser usada: a regra caiu na seguinte.
    fun unusable(choice: String?): Boolean = when (choice) {
        null, "automatic" -> false
        "suggested" -> suggested.none { it in available }
        else -> choice !in available
    }
    val (chosen, skipped) = when (source) {
        "test" -> testChoice to emptyList()
        "settings" -> settingsRegion to listOf(testChoice)
        "remembered" -> remembered to listOf(testChoice, settingsRegion)
        "confirmed" -> null to listOf(testChoice, settingsRegion)
        else -> null to listOf(testChoice, settingsRegion, remembered)
    }
    return when {
        skipped.any(::unusable) -> "fallback"
        // "suggested" é aceitar a estimativa do app, não fixar uma região.
        chosen == null || chosen == "suggested" -> "auto"
        else -> "manual"
    }
}

enum class ShareOrigin(val value: String) {
    RESULT_NETWORK("result_network"),
    RESULT_PDF("result_pdf"),
    CARD_PREVIEW("card_preview"),
    DUEL_VERSUS("duel_versus")
}

/** Desfecho do compartilhamento. Sem informação do sistema, `not_observed`. */
enum class ShareStatus(val value: String) {
    COMPLETED("completed"),
    CANCELLED("cancelled"),
    FAILED("failed"),
    NOT_OBSERVED("not_observed")
}

internal fun shareChannelGroup(channel: String?): String = when (channel) {
    null -> "unknown"
    "whatsapp", "telegram", "discord" -> "message"
    "x", "tiktok", "instagram" -> "social"
    else -> "other"
}

data class ShareParameters(val attemptId: String, val origin: String, val channelGroup: String)

/** Um toque em um ponto de compartilhamento, do toque ao desfecho. O id é aleatório e só existe em memória. */
class ShareAttempt(
    val origin: ShareOrigin,
    val channel: String? = null,
    group: String = shareChannelGroup(channel),
    id: String = UUID.randomUUID().toString().replace("-", "").take(16)
) {
    val parameters = ShareParameters(id, origin.value, group)
    private var finished = false

    /** Só o primeiro desfecho conta. */
    @Synchronized
    fun finish(): Boolean = !finished.also { finished = true }
}

/** O que a tela de compartilhamento informa a quem registra os eventos. */
sealed interface ShareSignal {
    /** Toque no ponto de compartilhamento. */
    data object Opened : ShareSignal

    /** Arquivo pronto e entregue ao sistema: o gatilho de `result_shared`, como antes. */
    data object Delivered : ShareSignal

    data class Finished(val status: ShareStatus) : ShareSignal
}

/** `result_shared` continua só nas redes e no PDF do resultado. */
fun ShareAttempt.events(signal: ShareSignal, gameId: String, gamePlatform: String): List<ProductAnalyticsEvent> {
    fun flow(stage: String, status: ShareStatus) =
        ProductAnalyticsEvent.ShareFlow(gameId, gamePlatform, parameters, channel, stage, status.value)
    return when (signal) {
        ShareSignal.Opened -> listOf(flow("opened", ShareStatus.NOT_OBSERVED))
        ShareSignal.Delivered ->
            if ((origin == ShareOrigin.RESULT_NETWORK || origin == ShareOrigin.RESULT_PDF) && channel != null) {
                listOf(ProductAnalyticsEvent.ResultShared(gameId, gamePlatform, channel, parameters))
            } else {
                emptyList()
            }
        is ShareSignal.Finished -> if (finish()) listOf(flow("finished", signal.status)) else emptyList()
    }
}
