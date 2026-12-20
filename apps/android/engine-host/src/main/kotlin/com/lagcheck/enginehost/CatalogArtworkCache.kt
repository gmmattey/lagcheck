package com.lagcheck.enginehost

import com.lagcheck.desktop.library.artwork.ArtworkDiskCache
import com.lagcheck.desktop.library.artwork.ArtworkFetcher
import com.lagcheck.desktop.library.artwork.ArtworkType
import com.lagcheck.desktop.library.artwork.FetchResult
import com.lagcheck.desktop.library.artwork.HttpArtworkFetcher
import com.lagcheck.desktop.library.artwork.ImageBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Cache local de capas e artes horizontais do IGDB vindas do catálogo remoto (`/v2/catalog`).
 * Só aceita URLs `https://images.igdb.com/...` já validadas pelo contrato do catálogo,
 * respeita `artworkDownloadEnabled` e entrega apenas caminhos locais em disco.
 */
internal class CatalogArtworkCache(
    cacheDir: Path,
    private val scope: CoroutineScope,
    private val fetcher: ArtworkFetcher = HttpArtworkFetcher(allowedHosts = setOf(IGDB_HOST)),
    private val remoteEnabled: () -> Boolean = { true },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    maxParallelDownloads: Int = 3,
    clock: () -> Long = { System.currentTimeMillis() },
) {
    private val disk = ArtworkDiskCache(dir = cacheDir, clock = clock)
    private val inFlight = ConcurrentHashMap<String, Deferred<String?>>()
    private val downloadGate = Semaphore(maxParallelDownloads)

    suspend fun resolveCover(gameId: String, coverUrl: String?): String? =
        resolve(gameId, coverUrl, ArtworkType.COVER)

    suspend fun resolveWide(gameId: String, wideUrl: String?): String? =
        resolve(gameId, sharpest(wideUrl), ArtworkType.HERO)

    fun cachedCoverPath(gameId: String, coverUrl: String?): String? =
        cachedPath(gameId, coverUrl, ArtworkType.COVER)

    fun cachedWidePath(gameId: String, wideUrl: String?): String? =
        cachedPath(gameId, sharpest(wideUrl), ArtworkType.HERO)

    private fun cachedPath(gameId: String, url: String?, type: ArtworkType): String? {
        val validUrl = url?.takeIf(IGDB_URL_PATTERN::matches) ?: return null
        val cacheKey = "${ArtworkDiskCache.key(gameId)}_${sha256Prefix(validUrl)}"
        return disk.get(cacheKey, type)?.toAbsolutePath()?.toString()
    }

    private suspend fun resolve(gameId: String, url: String?, type: ArtworkType): String? {
        val validUrl = url?.takeIf(IGDB_URL_PATTERN::matches) ?: return null
        val cacheKey = "${ArtworkDiskCache.key(gameId)}_${sha256Prefix(validUrl)}"
        val jobKey = "$cacheKey.${type.key}"
        val job = inFlight.computeIfAbsent(jobKey) {
            scope.async(ioDispatcher, start = CoroutineStart.LAZY) {
                try {
                    load(cacheKey, validUrl, type)
                } finally {
                    inFlight.remove(jobKey)
                }
            }
        }
        job.start()
        return job.await()
    }

    private suspend fun load(cacheKey: String, url: String, type: ArtworkType): String? {
        return try {
            disk.get(cacheKey, type)?.let { return it.toAbsolutePath().toString() }
            if (!remoteEnabled() || disk.isMissActive(cacheKey, type)) return null
            when (val result = downloadGate.withPermit { fetcher.fetch(url) }) {
                is FetchResult.Bytes -> {
                    if (ImageBytes.looksLikeImage(result.data)) {
                        disk.put(cacheKey, type, result.data).toAbsolutePath().toString()
                    } else {
                        disk.markMiss(cacheKey, type, permanent = false)
                        null
                    }
                }
                is FetchResult.NotFound -> {
                    disk.markMiss(cacheKey, type, permanent = true)
                    null
                }
                is FetchResult.Failed -> {
                    disk.markMiss(cacheKey, type, permanent = false)
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun sha256Prefix(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it) }

    /** O catálogo entrega a arte horizontal em 1080p; a janela maximizada pede a versão 2x do IGDB. */
    private fun sharpest(url: String?): String? = url?.replace("/t_1080p/", "/t_1080p_2x/")

    companion object {
        const val IGDB_HOST = "images.igdb.com"
        private val IGDB_URL_PATTERN = Regex(
            "^https://images\\.igdb\\.com/igdb/image/upload/t_[a-z0-9_]+/[A-Za-z0-9_-]+\\.(jpg|png|webp)$"
        )
    }
}
