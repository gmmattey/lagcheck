package com.lagcheck.android.data

import android.content.Context
import com.lagcheck.catalog.HttpUrlConnectionRemoteCatalogTransport
import com.lagcheck.catalog.PageFailurePolicy
import com.lagcheck.catalog.RemoteCatalogClient
import com.lagcheck.catalog.RemoteCatalogTransport
import com.lagcheck.domain.catalog.CatalogCacheV2
import java.io.File

interface CatalogHttpTransport {
    data class Response(val statusCode: Int, val body: ByteArray, val etag: String?)
    fun fetch(url: String, etag: String?): Response
}

class HttpUrlConnectionCatalogTransport : CatalogHttpTransport {
    private val delegate = HttpUrlConnectionRemoteCatalogTransport()

    override fun fetch(url: String, etag: String?): CatalogHttpTransport.Response {
        val response = delegate.fetch(url, etag)
        return CatalogHttpTransport.Response(response.statusCode, response.body, response.etag)
    }
}

/**
 * Único catálogo do app (Decisão 177): vem da rota `/v2/catalog` e fica em cache persistido, renovado a cada 24 h.
 * Não há lista embarcada. Sem rede, o cache vencido continua valendo; sem cache, a tela mostra erro e tentar de novo.
 */
class LagcheckCatalogRepository(
    cacheFile: File,
    baseUrl: String = DEFAULT_URL,
    transport: CatalogHttpTransport = HttpUrlConnectionCatalogTransport(),
    nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }
) {
    constructor(context: Context, baseUrl: String = DEFAULT_URL) :
        this(File(context.filesDir, "catalog-v2.json"), baseUrl)

    private val client = RemoteCatalogClient(
        cacheFile = cacheFile,
        baseUrl = baseUrl,
        transport = RemoteCatalogTransport { url, etag ->
            val response = transport.fetch(url, etag)
            RemoteCatalogTransport.Response(response.statusCode, response.body, response.etag)
        },
        initialPages = INITIAL_PAGES,
        pageSize = PAGE_SIZE,
        maxPinned = MAXIMUM_PINNED,
        maxCachedGames = MAXIMUM_CACHED_GAMES,
        pageFailurePolicy = PageFailurePolicy.ABORT_AND_KEEP_PREVIOUS,
        requireCompleteCache = false,
        nowSeconds = nowSeconds
    )

    /** Cache de qualquer idade. Arquivo ilegível ou fora da regra é ignorado. */
    fun cached(): CatalogCacheV2? = client.cached()

    /**
     * Renova quando o cache venceu (ou `force`). `pinned` são os jogos que a pessoa usa e precisam continuar, mesmo
     * fora das primeiras páginas. Qualquer falha mantém o cache anterior e devolve `null`.
     */
    fun refresh(pinned: Set<String> = emptySet(), force: Boolean = false): CatalogCacheV2? =
        client.refresh(pinned = pinned, force = force)

    /** Próxima página da lista por popularidade. */
    fun loadMore(): CatalogCacheV2? = client.loadMore()

    /** Busca no servidor; o que for achado passa a valer no cache. */
    fun search(query: String): CatalogCacheV2? = client.search(query)

    companion object {
        const val DEFAULT_URL = "https://lagcheck.signallq.com/v2/catalog"
        const val PAGE_SIZE = 50
        const val INITIAL_PAGES = 4
        const val MAXIMUM_PINNED = 40
        const val MAXIMUM_CACHED_GAMES = 2_000
    }
}
