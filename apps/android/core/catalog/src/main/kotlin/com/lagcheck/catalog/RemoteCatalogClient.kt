package com.lagcheck.catalog

import com.lagcheck.domain.catalog.CatalogCacheV2
import com.lagcheck.domain.catalog.CatalogGameV2
import com.lagcheck.domain.catalog.CatalogPageV2
import com.lagcheck.domain.catalog.RemoteCatalogV2
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

fun interface RemoteCatalogTransport {
    data class Response(val statusCode: Int, val body: ByteArray, val etag: String?)
    fun fetch(url: String, etag: String?): Response
}

class HttpUrlConnectionRemoteCatalogTransport : RemoteCatalogTransport {
    override fun fetch(url: String, etag: String?): RemoteCatalogTransport.Response {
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
            RemoteCatalogTransport.Response(code, bytes, connection.getHeaderField("ETag"))
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}

enum class PageFailurePolicy {
    /** Qualquer página que falhar cancela a atualização, preserva o cache anterior e devolve `null`. */
    ABORT_AND_KEEP_PREVIOUS,

    /** Se uma página posterior à primeira falhar, grava as páginas válidas já obtidas com o cursor pendente. */
    KEEP_COLLECTED_PAGES
}

/**
 * Cliente HTTP e cache persistido do catálogo remoto `/v2/catalog` (Decisão 177), compartilhado entre Android e
 * desktop/Windows sem dependência de Android.
 */
class RemoteCatalogClient(
    private val cacheFile: File,
    private val baseUrl: String = DEFAULT_URL,
    private val transport: RemoteCatalogTransport = HttpUrlConnectionRemoteCatalogTransport(),
    private val initialPages: Int = DEFAULT_INITIAL_PAGES,
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
    private val maxPinned: Int = DEFAULT_MAXIMUM_PINNED,
    private val maxCachedGames: Int = DEFAULT_MAXIMUM_CACHED_GAMES,
    private val pageFailurePolicy: PageFailurePolicy = PageFailurePolicy.ABORT_AND_KEEP_PREVIOUS,
    private val requireCompleteCache: Boolean = false,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }
) {
    init {
        require(initialPages >= 1) { "initialPages deve ser >= 1" }
        require(pageSize >= 1) { "pageSize deve ser >= 1" }
        require(maxPinned >= 0) { "maxPinned deve ser >= 0" }
        require(maxCachedGames >= 1) { "maxCachedGames deve ser >= 1" }
        require(!requireCompleteCache || pageFailurePolicy == PageFailurePolicy.ABORT_AND_KEEP_PREVIOUS) {
            "Catálogo completo exige PageFailurePolicy.ABORT_AND_KEEP_PREVIOUS"
        }
    }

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
     * Renova quando o cache venceu (ou `force`, ou quando o modo completo encontra cache parcial em disco).
     * `pinned` preserva jogos usados pelo jogador fora das primeiras páginas quando `maxPinned > 0`.
     */
    @Synchronized
    fun refresh(pinned: Set<String> = emptySet(), force: Boolean = false): CatalogCacheV2? {
        val current = cached()
        val now = nowSeconds()
        val currentIsComplete = current != null && current.page.nextCursor == null
        val freshEnough = current != null && now - current.fetchedAt < RemoteCatalogV2.REFRESH_SECONDS
        if (!force && freshEnough && (!requireCompleteCache || currentIsComplete)) return null

        val canUseNotModified = current != null && (!requireCompleteCache || currentIsComplete)
        val first = get("/games?limit=$pageSize", if (canUseNotModified) current?.etag else null) ?: return null
        if (first.statusCode == HttpURLConnection.HTTP_NOT_MODIFIED) {
            if (!canUseNotModified || current == null) return null
            return store(current.copy(fetchedAt = now))
        }

        var page = parse(first) ?: return null
        val games = page.games.toMutableList()
        var cursor = page.nextCursor
        var fetched = 1
        val seenCursors = mutableSetOf<String>()
        while (cursor != null && fetched < initialPages) {
            if (!seenCursors.add(cursor)) return null
            val next = get("/games?limit=$pageSize&cursor=${encode(cursor)}")?.let(::parse)
            if (next == null) {
                when (pageFailurePolicy) {
                    PageFailurePolicy.ABORT_AND_KEEP_PREVIOUS -> return null
                    PageFailurePolicy.KEEP_COLLECTED_PAGES -> break
                }
            }
            games += next.games
            cursor = next.nextCursor
            fetched++
        }

        if (requireCompleteCache && cursor != null) return null

        if (maxPinned > 0 && pinned.isNotEmpty()) {
            val missing = pinned - games.mapTo(mutableSetOf()) { it.id } - GENERIC
            for (id in missing.take(maxPinned)) {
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
        }

        page = page.copy(games = games.distinctBy { it.id }.take(maxCachedGames), nextCursor = cursor)
        if (page.games.isEmpty()) return null
        return store(CatalogCacheV2(now, first.etag, page))
    }

    /** Próxima página da lista por popularidade. */
    @Synchronized
    fun loadMore(): CatalogCacheV2? {
        val current = cached() ?: return null
        val cursor = current.page.nextCursor ?: return null
        val next = get("/games?limit=$pageSize&cursor=${encode(cursor)}")?.let(::parse) ?: return null
        return store(current.copy(page = merge(current.page, next.games).copy(nextCursor = next.nextCursor)))
    }

    /** Busca no servidor; o que for achado passa a valer no cache. */
    @Synchronized
    fun search(query: String): CatalogCacheV2? {
        val text = query.trim().take(60)
        if (text.length < 2) return null
        val current = cached() ?: return null
        val found = get("/search?q=${encode(text)}&limit=$pageSize")?.let(::parse)?.games ?: return null
        val known = current.page.games.mapTo(mutableSetOf()) { it.id }
        if (found.all { it.id in known }) return null
        return store(current.copy(page = merge(current.page, found)))
    }

    private fun merge(page: CatalogPageV2, games: List<CatalogGameV2>): CatalogPageV2 =
        page.copy(games = (page.games + games).distinctBy { it.id }.take(maxCachedGames))

    private fun get(path: String, etag: String? = null): RemoteCatalogTransport.Response? =
        runCatching { transport.fetch(baseUrl + path, etag) }.getOrNull()

    private fun parse(response: RemoteCatalogTransport.Response): CatalogPageV2? {
        if (response.statusCode != HttpURLConnection.HTTP_OK) return null
        return runCatching {
            RemoteCatalogV2.parse(response.body.toString(Charsets.UTF_8)).also { LagcheckCatalogMapping.payload(it) }
        }.getOrNull()
    }

    private fun store(cache: CatalogCacheV2): CatalogCacheV2 {
        memory = cache
        runCatching {
            val parent = cacheFile.absoluteFile.parentFile
            parent?.mkdirs()
            val tmp = File(parent ?: File("."), "${cacheFile.name}.${UUID.randomUUID()}.tmp")
            try {
                tmp.writeText(RemoteCatalogV2.encodeCache(cache))
                try {
                    Files.move(
                        tmp.toPath(),
                        cacheFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(tmp.toPath(), cacheFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                runCatching { tmp.delete() }
            }
        }
        return cache
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    companion object {
        const val DEFAULT_URL = "https://lagcheck.signallq.com/v2/catalog"
        const val DEFAULT_PAGE_SIZE = 50
        const val DEFAULT_INITIAL_PAGES = 4
        const val DEFAULT_MAXIMUM_PINNED = 40
        const val DEFAULT_MAXIMUM_CACHED_GAMES = 2_000
        private val GENERIC = setOf("generic-gaming", "check-geral", "generic_gaming")

        /**
         * Modo catálogo completo (Decisão 177): baixa até `nextCursor == null`, sem `pinned`, só grava se nenhuma
         * página falhar e só aceita `304` sobre cache completo em disco.
         */
        fun fullCatalog(
            cacheFile: File,
            baseUrl: String = DEFAULT_URL,
            transport: RemoteCatalogTransport = HttpUrlConnectionRemoteCatalogTransport(),
            nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }
        ): RemoteCatalogClient = RemoteCatalogClient(
            cacheFile = cacheFile,
            baseUrl = baseUrl,
            transport = transport,
            initialPages = Int.MAX_VALUE,
            pageSize = DEFAULT_PAGE_SIZE,
            maxPinned = 0,
            maxCachedGames = Int.MAX_VALUE,
            pageFailurePolicy = PageFailurePolicy.ABORT_AND_KEEP_PREVIOUS,
            requireCompleteCache = true,
            nowSeconds = nowSeconds
        )
    }
}
