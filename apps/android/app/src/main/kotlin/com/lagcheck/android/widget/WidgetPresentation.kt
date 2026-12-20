package com.lagcheck.android.widget

import com.lagcheck.domain.model.OfficialGameCatalog
import com.lagcheck.domain.presentation.ReadinessLanguage
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Formatação pura e determinística para os widgets Android (testável em JVM).
 */
internal object WidgetPresentation {

    fun displayGameTitle(gameId: String, gameName: String, language: ReadinessLanguage): String {
        if (gameId == OfficialGameCatalog.genericGaming.id) {
            return when (language) {
                ReadinessLanguage.PT_BR -> "TESTE GERAL"
                ReadinessLanguage.ES -> "TEST GENERAL"
                ReadinessLanguage.EN -> "GENERAL TEST"
            }
        }
        return gameName
    }

    fun estimatedPlatformShortLabel(platform: String?): String? {
        return when (normalizedPlatformKey(platform)) {
            "mobile", "iphone", "android" -> null
            "playstation" -> "PS (est.)"
            "xbox" -> "Xbox (est.)"
            "pc" -> "PC (est.)"
            "nintendo" -> "Switch (est.)"
            else -> null
        }
    }

    fun estimatedPlatformLongLabel(platform: String?): String {
        return when (normalizedPlatformKey(platform)) {
            "mobile", "iphone", "android" -> "Android"
            "playstation" -> "PlayStation (est.)"
            "xbox" -> "Xbox (est.)"
            "pc" -> "PC (est.)"
            "nintendo" -> "Switch (est.)"
            else -> "Android"
        }
    }

    fun isMobilePlatform(platform: String?): Boolean {
        val key = normalizedPlatformKey(platform)
        return key == "mobile" || key == "iphone" || key == "android" || key.isEmpty()
    }

    fun formattedClockTime(capturedAtMillis: Long, language: ReadinessLanguage): String {
        val locale = javaLocaleFor(language)
        return DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(capturedAtMillis))
    }

    fun formattedJitter(jitterMs: Double?): String {
        if (jitterMs == null || !jitterMs.isFinite() || jitterMs < 0.0) return "—"
        return "${jitterMs.roundToInt()}ms"
    }

    fun formattedPacketLoss(packetLossPercent: Double?, language: ReadinessLanguage): String {
        if (packetLossPercent == null || !packetLossPercent.isFinite() || packetLossPercent < 0.0) return "—"
        if (packetLossPercent <= 0.05) return "0%"
        val rounded = (packetLossPercent * 10.0).roundToInt() / 10.0
        if (rounded % 1.0 == 0.0) {
            return "${rounded.toInt()}%"
        }
        return String.format(javaLocaleFor(language), "%.1f%%", rounded)
    }

    fun metaLineShort(state: WidgetSnapshotState, language: ReadinessLanguage): String {
        val time = formattedClockTime(state.capturedAt, language)
        val est = estimatedPlatformShortLabel(state.platform)
        return if (est != null) "$est · $time" else "${state.regionLabel} · $time"
    }

    fun metaLineLong(state: WidgetSnapshotState, language: ReadinessLanguage, withRefreshGlyph: Boolean = false): String {
        val time = formattedClockTime(state.capturedAt, language)
        val platformLabel = estimatedPlatformLongLabel(state.platform)
        val base = if (isMobilePlatform(state.platform)) {
            "${state.regionLabel} · $platformLabel · $time"
        } else {
            "$platformLabel · ${state.regionLabel} · $time"
        }
        return if (withRefreshGlyph) "$base · ↻" else base
    }

    fun launchUriString(state: WidgetSnapshotState?): String {
        if (state == null) return "lagcheck://widget-launch/empty"
        val encodedGame = URLEncoder.encode(state.gameId, "UTF-8")
        val encodedPlatform = URLEncoder.encode(state.platform, "UTF-8")
        return "lagcheck://widget-launch/$encodedGame?platform=$encodedPlatform&ts=${state.capturedAt}"
    }

    fun javaLocaleFor(language: ReadinessLanguage): Locale = when (language) {
        ReadinessLanguage.PT_BR -> Locale.forLanguageTag("pt-BR")
        ReadinessLanguage.ES -> Locale.forLanguageTag("es")
        ReadinessLanguage.EN -> Locale.US
    }

    private fun normalizedPlatformKey(platform: String?): String =
        platform?.trim()?.lowercase(Locale.ROOT).orEmpty()
}
