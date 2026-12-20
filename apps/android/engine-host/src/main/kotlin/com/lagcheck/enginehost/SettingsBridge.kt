package com.lagcheck.enginehost

import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.desktop.DesktopPreferencesStore
import com.lagcheck.desktop.update.UpdateCoordinator
import com.lagcheck.desktop.update.UpdateSourceConfig
import com.lagcheck.desktop.update.UpdateState
import com.lagcheck.desktop.update.UpdateStore
import com.lagcheck.domain.catalog.RemoteRegionRule
import com.lagcheck.domain.presentation.ReadinessLanguage
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Path

/**
 * Preferências persistidas do host (`desktop-preferences.properties` e `update.properties`).
 * No v1 mantém as 5 chaves originais; no v2 expõe e valida todos os campos do esquema fechado.
 */
internal class SettingsBridge(
    dataDir: Path,
    private val updateSource: UpdateSourceConfig,
) {
    private val preferences = DesktopPreferencesStore(dataDir.resolve("desktop-preferences.properties"))
    private val updates = UpdateCoordinator(
        source = updateSource,
        store = UpdateStore(dataDir.resolve("update.properties").toFile()),
    )

    fun snapshotV1(): JsonObject = buildJsonObject {
        put("reduceMotion", preferences.reduceMotion())
        put("artworkDownloadEnabled", preferences.artworkDownloadEnabled())
        put("approximateLocationEnabled", preferences.locationEnabled())
        put("analyticsEnabled", preferences.analyticsEnabled())
        put("automaticUpdates", updates.automatic)
    }

    fun snapshotV2(): JsonObject = buildJsonObject {
        put("reduceMotion", preferences.reduceMotion())
        put("artworkDownloadEnabled", preferences.artworkDownloadEnabled())
        put("approximateLocationEnabled", preferences.locationEnabled())
        put("analyticsEnabled", preferences.analyticsEnabled())
        put("automaticUpdates", updates.automatic)
        put("language", preferences.language())
        put("defaultCheckMode", preferences.defaultCheckMode())
        preferences.manualRegionId()?.let { put("manualRegionId", it) }
        put("onboardingCompleted", preferences.onboardingCompleted())
        put("gamerNick", preferences.gamerNick())
        put("reminderEnabled", preferences.reminderEnabled())
        put("reminderHour", preferences.reminderHour())
        put("reminderMinute", preferences.reminderMinute())
        preferences.reminderGameId()?.let { put("reminderGameId", it) }
    }

    fun applyV1(values: JsonObject) {
        values.boolean("reduceMotion")?.let { preferences.setReduceMotion(it) }
        values.boolean("artworkDownloadEnabled")?.let { preferences.setArtworkDownloadEnabled(it) }
        values.boolean("approximateLocationEnabled")?.let { preferences.setLocationEnabled(it) }
        values.boolean("analyticsEnabled")?.let { preferences.changeAnalyticsEnabled(it) }
        values.boolean("automaticUpdates")?.let { updates.changeAutomatic(it) }
    }

    /** Valida todos os campos antes de persistir qualquer mudança. Retorna mensagem de erro ou `null`. */
    fun applyV2(values: JsonObject): String? {
        var reduceMotion: Boolean? = null
        var artworkDownload: Boolean? = null
        var approxLocation: Boolean? = null
        var analytics: Boolean? = null
        var automaticUpdates: Boolean? = null
        var language: String? = null
        var defaultCheckMode: String? = null
        var updateManualRegion = false
        var manualRegionId: String? = null
        var onboardingCompleted: Boolean? = null
        var gamerNick: String? = null
        var reminderEnabled: Boolean? = null
        var reminderHour: Int? = null
        var reminderMinute: Int? = null
        var updateReminderGame = false
        var reminderGameId: String? = null

        if ("reduceMotion" in values) {
            reduceMotion = values.strictBoolean("reduceMotion") ?: return "reduceMotion deve ser booleano"
        }
        if ("artworkDownloadEnabled" in values) {
            artworkDownload = values.strictBoolean("artworkDownloadEnabled") ?: return "artworkDownloadEnabled deve ser booleano"
        }
        if ("approximateLocationEnabled" in values) {
            approxLocation = values.strictBoolean("approximateLocationEnabled") ?: return "approximateLocationEnabled deve ser booleano"
        }
        if ("analyticsEnabled" in values) {
            analytics = values.strictBoolean("analyticsEnabled") ?: return "analyticsEnabled deve ser booleano"
        }
        if ("automaticUpdates" in values) {
            automaticUpdates = values.strictBoolean("automaticUpdates") ?: return "automaticUpdates deve ser booleano"
        }
        if ("language" in values) {
            val lang = values.strictString("language")?.takeIf { it in SUPPORTED_LANGUAGES }
                ?: return "language deve ser pt-BR, en ou es"
            language = lang
        }
        if ("defaultCheckMode" in values) {
            val mode = values.strictString("defaultCheckMode")?.takeIf { it in SUPPORTED_CHECK_MODES }
                ?: return "defaultCheckMode deve ser complete ou quick"
            defaultCheckMode = mode
        }
        if ("manualRegionId" in values) {
            updateManualRegion = true
            if (values.isExplicitNull("manualRegionId")) {
                manualRegionId = null
            } else {
                val raw = values.strictString("manualRegionId") ?: return "manualRegionId inválido"
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed == RemoteRegionRule.AUTOMATIC) {
                    manualRegionId = null
                } else if (trimmed in GlobalProbeRegions.allowedRegionIds) {
                    manualRegionId = trimmed
                } else {
                    return "manualRegionId desconhecido"
                }
            }
        }
        if ("onboardingCompleted" in values) {
            onboardingCompleted = values.strictBoolean("onboardingCompleted") ?: return "onboardingCompleted deve ser booleano"
        }
        if ("gamerNick" in values) {
            val nick = values.strictString("gamerNick") ?: return "gamerNick deve ser texto"
            gamerNick = nick.trim().take(32)
        }
        if ("reminderEnabled" in values) {
            reminderEnabled = values.strictBoolean("reminderEnabled") ?: return "reminderEnabled deve ser booleano"
        }
        if ("reminderHour" in values) {
            val h = values.strictInt("reminderHour")?.takeIf { it in 0..23 } ?: return "reminderHour deve estar entre 0 e 23"
            reminderHour = h
        }
        if ("reminderMinute" in values) {
            val m = values.strictInt("reminderMinute")?.takeIf { it in 0..59 } ?: return "reminderMinute deve estar entre 0 e 59"
            reminderMinute = m
        }
        if ("reminderGameId" in values) {
            updateReminderGame = true
            if (values.isExplicitNull("reminderGameId")) {
                reminderGameId = null
            } else {
                val raw = values.strictString("reminderGameId") ?: return "reminderGameId inválido"
                reminderGameId = raw.trim().takeIf { it.isNotEmpty() }
            }
        }

        reduceMotion?.let { preferences.setReduceMotion(it) }
        artworkDownload?.let { preferences.setArtworkDownloadEnabled(it) }
        approxLocation?.let { preferences.setLocationEnabled(it) }
        analytics?.let { preferences.changeAnalyticsEnabled(it) }
        automaticUpdates?.let { updates.changeAutomatic(it) }
        language?.let { preferences.setLanguage(it) }
        defaultCheckMode?.let { preferences.setDefaultCheckMode(it) }
        if (updateManualRegion) preferences.setManualRegionId(manualRegionId)
        onboardingCompleted?.let { preferences.setOnboardingCompleted(it) }
        gamerNick?.let { preferences.setGamerNick(it) }
        reminderEnabled?.let { preferences.setReminderEnabled(it) }
        reminderHour?.let { preferences.setReminderHour(it) }
        reminderMinute?.let { preferences.setReminderMinute(it) }
        if (updateReminderGame) preferences.setReminderGameId(reminderGameId)
        return null
    }

    fun artworkDownloadEnabled(): Boolean = preferences.artworkDownloadEnabled()
    fun analyticsEnabled(): Boolean = preferences.analyticsEnabled()
    fun locationEnabled(): Boolean = preferences.locationEnabled()
    fun language(): String = preferences.language()
    fun readinessLanguage(): ReadinessLanguage = toReadinessLanguage(preferences.language())
    fun manualRegionId(): String? = preferences.manualRegionId()
    fun rememberedRegion(gameId: String): String? = preferences.rememberedRegion(gameId)
    fun setRememberedRegion(gameId: String, choiceId: String?) = preferences.setRememberedRegion(gameId, choiceId)
    fun gamerNick(): String = preferences.gamerNick()
    fun quickAccessIds(): List<String> = preferences.quickAccessIds()
    fun setQuickAccessIds(ids: List<String>) = preferences.setQuickAccessIds(ids)
    fun checkUpdate(force: Boolean) = updates.check(force)
    fun automaticUpdates(): Boolean = updates.automatic

    fun updateSnapshot(): JsonObject = buildJsonObject {
        put("configured", updateSource.configured)
        updates.lastChecked?.let { put("lastCheckedEpochMs", it.toEpochMilli()) }
        when (val state = updates.state) {
            UpdateState.Nenhuma -> put("state", "none")
            UpdateState.Falha -> put("state", "failed")
            is UpdateState.Disponivel -> { put("state", "available"); put("version", state.release.version) }
            is UpdateState.Baixando -> { put("state", "downloading"); put("version", state.release.version) }
            is UpdateState.Pronta -> { put("state", "ready"); put("version", state.release.version) }
        }
    }

    companion object {
        private val SUPPORTED_LANGUAGES = setOf("pt-BR", "en", "es")
        private val SUPPORTED_CHECK_MODES = setOf("complete", "quick")
    }
}
