package com.lagcheck.desktop

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Preferências persistidas consumidas pelo host WinUI. */
class DesktopPreferencesStore(private val file: Path) {
    private val lock = fileLock(file)

    private fun values() = synchronized(lock) {
        Properties().apply { runCatching { Files.newInputStream(file).use { load(it) } } }
    }

    private fun write(key: String, value: String?) {
        synchronized(lock) {
            runCatching {
                val props = Properties().apply { runCatching { Files.newInputStream(file).use { load(it) } } }
                if (value == null) props.remove(key) else props.setProperty(key, value)
                file.parent?.let { Files.createDirectories(it) }
                val tmp = file.resolveSibling("${file.fileName}.${UUID.randomUUID()}.tmp")
                try {
                    Files.newOutputStream(tmp).use { props.store(it, null) }
                    try {
                        Files.move(
                            tmp,
                            file,
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE,
                        )
                    } catch (_: AtomicMoveNotSupportedException) {
                        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
                    }
                } finally {
                    runCatching { Files.deleteIfExists(tmp) }
                }
            }
        }
    }

    fun locationEnabled() = values().getProperty("approximateLocation", "true").toBoolean()
    fun setLocationEnabled(value: Boolean) = write("approximateLocation", value.toString())
    fun analyticsEnabled() = !values().getProperty("analyticsExcluded", "false").toBoolean()
    fun changeAnalyticsEnabled(value: Boolean) = write("analyticsExcluded", (!value).toString())
    fun artworkDownloadEnabled() = values().getProperty("artworkDownload", "true").toBoolean()
    fun setArtworkDownloadEnabled(value: Boolean) = write("artworkDownload", value.toString())
    fun analyticsNoticeSeen() = values().getProperty("analyticsNoticeSeen", "false").toBoolean()
    fun setAnalyticsNoticeSeen() = write("analyticsNoticeSeen", "true")

    fun reduceMotion() = values().getProperty("reduceMotion", "false").toBoolean()
    fun setReduceMotion(value: Boolean) = write("reduceMotion", value.toString())
    fun language(): String = values().getProperty("language", "pt-BR").takeIf { it in SUPPORTED_LANGUAGES } ?: "pt-BR"
    fun setLanguage(value: String) = write("language", value)
    fun defaultCheckMode(): String = values().getProperty("defaultCheckMode", "complete").takeIf { it in SUPPORTED_MODES } ?: "complete"
    fun setDefaultCheckMode(value: String) = write("defaultCheckMode", value)
    fun manualRegionId(): String? = values().getProperty("manualRegionId")?.trim()?.takeIf { it.isNotEmpty() && it != "automatic" }
    fun setManualRegionId(value: String?) = write("manualRegionId", value?.trim()?.takeIf { it.isNotEmpty() && it != "automatic" })
    fun onboardingCompleted() = values().getProperty("onboardingCompleted", "false").toBoolean()
    fun setOnboardingCompleted(value: Boolean) = write("onboardingCompleted", value.toString())
    fun gamerNick(): String = values().getProperty("gamerNick", "")
    fun setGamerNick(value: String) = write("gamerNick", value)
    fun reminderEnabled() = values().getProperty("reminderEnabled", "false").toBoolean()
    fun setReminderEnabled(value: Boolean) = write("reminderEnabled", value.toString())
    fun reminderHour(): Int = values().getProperty("reminderHour")?.toIntOrNull()?.takeIf { it in 0..23 } ?: 20
    fun setReminderHour(value: Int) = write("reminderHour", value.toString())
    fun reminderMinute(): Int = values().getProperty("reminderMinute")?.toIntOrNull()?.takeIf { it in 0..59 } ?: 0
    fun setReminderMinute(value: Int) = write("reminderMinute", value.toString())
    fun reminderGameId(): String? = values().getProperty("reminderGameId")?.trim()?.takeIf { it.isNotEmpty() }
    fun setReminderGameId(value: String?) = write("reminderGameId", value?.trim()?.takeIf { it.isNotEmpty() })
    fun rememberedRegion(gameId: String): String? = values().getProperty(REMEMBERED_PREFIX + gameId)?.trim()?.takeIf { it.isNotEmpty() }
    fun setRememberedRegion(gameId: String, choiceId: String?) = write(REMEMBERED_PREFIX + gameId, choiceId?.trim()?.takeIf { it.isNotEmpty() })
    fun quickAccessIds(): List<String> = values().getProperty("quickAccessIds", "")
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.equals("generic-gaming", ignoreCase = true) }
        .distinct()
        .take(3)
    fun setQuickAccessIds(ids: List<String>) {
        val normalized = ids.map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("generic-gaming", ignoreCase = true) }
            .distinct()
            .take(3)
        write("quickAccessIds", if (normalized.isEmpty()) null else normalized.joinToString(","))
    }

    companion object {
        private const val REMEMBERED_PREFIX = "rememberedRegion."
        private val SUPPORTED_LANGUAGES = setOf("pt-BR", "en", "es")
        private val SUPPORTED_MODES = setOf("complete", "quick")
        private val FILE_LOCKS = ConcurrentHashMap<Path, Any>()

        private fun fileLock(file: Path): Any =
            FILE_LOCKS.computeIfAbsent(file.toAbsolutePath().normalize()) { Any() }
    }
}

object DesktopPreferences {
    private val store by lazy { DesktopPreferencesStore(LocalData.directory.resolve("desktop-preferences.properties")) }

    fun locationEnabled() = store.locationEnabled()
    fun setLocationEnabled(value: Boolean) = store.setLocationEnabled(value)
    fun analyticsEnabled() = store.analyticsEnabled()
    fun changeAnalyticsEnabled(value: Boolean) = store.changeAnalyticsEnabled(value)
    fun artworkDownloadEnabled() = store.artworkDownloadEnabled()
    fun setArtworkDownloadEnabled(value: Boolean) = store.setArtworkDownloadEnabled(value)
    fun analyticsNoticeSeen() = store.analyticsNoticeSeen()
    fun setAnalyticsNoticeSeen() = store.setAnalyticsNoticeSeen()
}
