package com.lagcheck.android.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.net.HttpURLConnection

/**
 * Catálogo de descoberta separado do catálogo assinado de rotas. Ele só
 * contém sinais IGDB e nunca bloqueia uma medição se falhar.
 */
class ExpandedIgdbCatalogRepository(
    private val bundled: () -> ByteArray,
    private val cacheFile: File,
    private val client: IgdbCatalogClient = IgdbCatalogClient(),
    private val transport: IgdbCatalogHttpTransport = HttpUrlConnectionIgdbCatalogTransport(),
    private val remoteUrl: String = DEFAULT_URL,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val prefs: SharedPreferences? = null
) {
    @Volatile private var lastAttemptMs = 0L
    constructor(context: Context) : this(
        bundled = { readBundled(context) },
        cacheFile = File(context.filesDir, "expanded-igdb-v1.json"),
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    /** O bundle do build é o piso. Cache só vence quando traz revisão maior. */
    fun loadLocal(): ExpandedIgdbCatalog? {
        val bundledCatalog = read(bundled())
        val cachedCatalog = read(cacheFile.readBytesOrNull())
        return listOfNotNull(bundledCatalog, cachedCatalog).maxByOrNull { it.revision }
    }

    /** Atualiza no máximo a cada seis horas. Retorna somente uma versão maior. */
    @Synchronized
    fun syncIfNeeded(current: ExpandedIgdbCatalog?): ExpandedIgdbCatalog? {
        val now = nowMs()
        val persisted = prefs?.getLong(KEY_LAST_CHECKED_AT, 0L) ?: 0L
        if (now - maxOf(lastAttemptMs, persisted) < REFRESH_INTERVAL_MS) return null
        lastAttemptMs = now
        prefs?.edit()?.putLong(KEY_LAST_CHECKED_AT, now)?.apply()
        val response = runCatching { transport.fetch(remoteUrl) }.getOrNull() ?: return null
        if (response.statusCode != HttpURLConnection.HTTP_OK || response.body.toByteArray().size > MAX_BYTES) return null
        val candidate = read(response.body.toByteArray()) ?: return null
        if (candidate.revision <= (current?.revision ?: 0)) return null
        val committed = runCatching {
            cacheFile.parentFile?.mkdirs()
            val temporary = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            temporary.writeText(response.body)
            val renamed = temporary.renameTo(cacheFile)
            if (!renamed) temporary.delete()
            renamed
        }.getOrDefault(false)
        if (!committed) return null
        return candidate
    }

    private fun read(bytes: ByteArray?): ExpandedIgdbCatalog? {
        if (bytes == null || bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        return client.parseExpandedPayload(bytes.toString(Charsets.UTF_8))
    }

    private fun File.readBytesOrNull(): ByteArray? = if (isFile && length() <= MAX_BYTES) runCatching { readBytes() }.getOrNull() else null

    companion object {
        private fun readBundled(context: Context): ByteArray =
            runCatching { context.assets.open("expanded-v1.json").use { it.readBytes() } }
                .getOrDefault(ByteArray(0))
        const val DEFAULT_URL = "https://lagcheck.signallq.com/v1/catalog/igdb/expanded-v1.json"
        const val MAX_BYTES = 5 * 1024 * 1024
        const val REFRESH_INTERVAL_MS = 6L * 60L * 60L * 1000L
        private const val PREFS_NAME = "lagcheck_expanded_igdb_v1"
        private const val KEY_LAST_CHECKED_AT = "last_checked_at"
    }
}
