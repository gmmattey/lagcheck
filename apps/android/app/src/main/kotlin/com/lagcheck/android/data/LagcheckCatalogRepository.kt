package com.lagcheck.android.data

import android.content.Context
import com.lagcheck.catalog.LagcheckCatalogMapping
import com.lagcheck.domain.catalog.CatalogCacheV2
import com.lagcheck.domain.catalog.CatalogGameV2
import com.lagcheck.domain.catalog.CatalogPageV2
import com.lagcheck.domain.catalog.RemoteCatalogV2
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

interface CatalogHttpTransport {
    data class Response(val statusCode: Int, val body: ByteArray, val etag: String?)
    fun fetch(url: String, etag: String?): Response
}

class HttpUrlConnectionCatalogTransport : CatalogHttpTransport {
    override fun fetch(url: String, etag: String?): CatalogHttpTransport.Response {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            useCaches = false
            requestMethod = "GET"
            if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readNBytesCompat(RemoteCatalogV2.MAXIMUM_BYTES + 1) } ?: ByteArray(0)
            CatalogHttpTransport.Response(code, bytes, connection.getHeaderField("ETag"))
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}

/**
 * Único catálogo do app (Decisão 177): vem da rota `/v2/catalog` e fica em cache persistido, renovado a cada 24 h.
 * Não há lista embarcada. Sem rede, o cache vencido continua valendo; sem cache, a tela mostra erro e tentar de novo.
 */
class LagcheckCatalogRepository(
    private val cacheFile: File,
    private val baseUrl: String = DEFAULT_URL,
    private val transport: CatalogHttpTransport = HttpUrlConnectionCatalogTransport(),
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }
) {
    constructor(context: Context, baseUrl: String = DEFAULT_URL) :
        this(File(context.filesDir, "catalog-v2.json"), baseUrl)

    @Volatile private var memory: CatalogCacheV2? = null

    /** Cache de qualquer idade. Arquivo ilegível ou fora da regra é ignorado. */
    @Synchronized
    fun cached(): CatalogCacheV2? {
        memory?.let { return it }
        val read = runCatching {
            RemoteCatalogV2.decodeCache(cacheFile.readText()).also { LagcheckCatalogMapping.payload(it.page) }
        }.getOrNull()
        memory = read
        return read
    }

    /**
     * Renova quando o cache venceu (ou `force`). `pinned` são os jogos que a pessoa usa e precisam continuar, mesmo
     * fora das primeiras páginas. Qualquer falha mantém o cache anterior e devolve `null`.
     */
    @Synchronized
    fun refresh(pinned: Set<String> = emptySet(), force: Boolean = false): CatalogCacheV2? {
        val current = cached()
        val now = nowSeconds()
        if (!force && current != null && now - current.fetchedAt < RemoteCatalogV2.REFRESH_SECONDS) return null

        val first = get("/games?limit=$PAGE_SIZE", current?.etag) ?: return null
        if (first.statusCode == HttpURLConnection.HTTP_NOT_MODIFIED && current != null) {
            return store(current.copy(fetchedAt = now))
        }
        var page = parse(first) ?: return null
        val games = page.games.toMutableList()
        var cursor = page.nextCursor
        var fetched = 1
        while (cursor != null && fetched < INITIAL_PAGES) {
            val next = get("/games?limit=$PAGE_SIZE&cursor=${encode(cursor)}")?.let(::parse) ?: return null
            games += next.games
            cursor = next.nextCursor
            fetched++
        }

        val missing = pinned - games.mapTo(mutableSetOf()) { it.id } - GENERIC
        for (id in missing.take(MAXIMUM_PINNED)) {
            val response = get("/games/${encode(id)}")
            when {
                // Saiu do catálogo: não volta do cache.
                response?.statusCode == HttpURLConnection.HTTP_NOT_FOUND -> Unit
                else -> {
                    val found = response?.let(::parse)?.games
                        ?: current?.page?.games?.filter { it.id == id }.orEmpty()
                    games += found
                }
            }
        }
        page = page.copy(games = games.distinctBy { it.id }, nextCursor = cursor)
        if (page.games.isEmpty()) return null
        return store(CatalogCacheV2(now, first.etag, page))
    }

    /** Próxima página da lista por popularidade. */
    @Synchronized
    fun loadMore(): CatalogCacheV2? {
        val current = cached() ?: return null
        val cursor = current.page.nextCursor ?: return null
        val next = get("/games?limit=$PAGE_SIZE&cursor=${encode(cursor)}")?.let(::parse) ?: return null
        return store(current.copy(page = merge(current.page, next.games).copy(nextCursor = next.nextCursor)))
    }

    /** Busca no servidor; o que for achado passa a valer no cache. */
    @Synchronized
    fun search(query: String): CatalogCacheV2? {
        val text = query.trim().take(60)
        if (text.length < 2) return null
        val current = cached() ?: return null
        val found = get("/search?q=${encode(text)}&limit=$PAGE_SIZE")?.let(::parse)?.games ?: return null
        val known = current.page.games.mapTo(mutableSetOf()) { it.id }
        if (found.all { it.id in known }) return null
        return store(current.copy(page = merge(current.page, found)))
    }

    private fun merge(page: CatalogPageV2, games: List<CatalogGameV2>): CatalogPageV2 =
        page.copy(games = (page.games + games).distinctBy { it.id }.take(MAXIMUM_CACHED_GAMES))

    private fun get(path: String, etag: String? = null): CatalogHttpTransport.Response? =
        runCatching { transport.fetch(baseUrl + path, etag) }.getOrNull()

    private fun parse(response: CatalogHttpTransport.Response): CatalogPageV2? {
        if (response.statusCode != HttpURLConnection.HTTP_OK) return null
        return runCatching {
            RemoteCatalogV2.parse(response.body.toString(Charsets.UTF_8)).also { LagcheckCatalogMapping.payload(it) }
        }.getOrNull()
    }

    private fun store(cache: CatalogCacheV2): CatalogCacheV2 {
        memory = cache
        runCatching {
            cacheFile.parentFile?.mkdirs()
            val tmp = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
            tmp.writeText(RemoteCatalogV2.encodeCache(cache))
            if (!tmp.renameTo(cacheFile)) {
                tmp.copyTo(cacheFile, overwrite = true)
                tmp.delete()
            }
        }
        return cache
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    companion object {
        const val DEFAULT_URL = "https://lagcheck.signallq.com/v2/catalog"
        const val PAGE_SIZE = 50
        const val INITIAL_PAGES = 4
        const val MAXIMUM_PINNED = 40
        const val MAXIMUM_CACHED_GAMES = 2_000
        private val GENERIC = setOf("generic-gaming", "check-geral", "generic_gaming")
    }
}
