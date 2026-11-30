package com.lagcheck.android.data

import com.lagcheck.catalog.CatalogArtworkCandidate
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Resultado de uma busca de bytes de imagem validados, sem decodificar bitmap (Decisão 159). */
sealed class ArtworkFetchResult {
    data class Loaded(val bytes: ByteArray, val source: String) : ArtworkFetchResult()
    data object Unavailable : ArtworkFetchResult()
}

/**
 * Transporte HTTP injetável para a cascata de arte do catálogo (Decisão 159).
 * Separado de bitmap: decodificar `android.graphics.Bitmap` fica só na camada de UI,
 * para este carregador continuar testável em JVM puro, sem Robolectric.
 */
interface ArtworkHttpTransport {
    /** `null` em qualquer falha de rede; nunca lança. */
    fun fetch(url: String): ArtworkHttpResponse?
}

data class ArtworkHttpResponse(val statusCode: Int, val contentType: String?, val bytes: ByteArray)

class HttpUrlConnectionArtworkTransport(
    private val connectTimeoutMs: Int = 6_000,
    private val readTimeoutMs: Int = 8_000
) : ArtworkHttpTransport {
    override fun fetch(url: String): ArtworkHttpResponse? {
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("Accept", "image/png,image/jpeg,image/webp")
            }
            try {
                val code = connection.responseCode
                val contentLength = connection.contentLength
                if (contentLength in 1..CascadingCatalogArtworkLoader.MAXIMUM_ARTWORK_BYTES) {
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val bytes = stream?.use { readCapped(it, CascadingCatalogArtworkLoader.MAXIMUM_ARTWORK_BYTES) } ?: ByteArray(0)
                    ArtworkHttpResponse(code, connection.contentType, bytes)
                } else if (contentLength <= 0) {
                    // Sem Content-Length declarado: ainda assim limita o stream lido.
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val bytes = stream?.use { readCapped(it, CascadingCatalogArtworkLoader.MAXIMUM_ARTWORK_BYTES) } ?: ByteArray(0)
                    ArtworkHttpResponse(code, connection.contentType, bytes)
                } else {
                    null
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readCapped(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            total += read
            if (total > maxBytes) return ByteArray(0)
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }
}

/**
 * Carrega a primeira arte oficial válida na cascata IGDB → Steam → Apple
 * (Decisão 159, só Android e iOS). Nunca decide fallback para a arte autoral
 * local — isso é responsabilidade da UI, que sempre tem o recurso local como
 * piso garantido, mesmo com a lista de candidatos vazia ou toda inválida.
 */
class CascadingCatalogArtworkLoader(
    private val cacheDir: File,
    private val transport: ArtworkHttpTransport = HttpUrlConnectionArtworkTransport(),
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS
) {
    fun load(candidates: List<CatalogArtworkCandidate>): ArtworkFetchResult {
        for (candidate in candidates) {
            if (!isHttps(candidate.url)) continue
            fetchValidated(candidate.url, candidate.source)?.let {
                return ArtworkFetchResult.Loaded(it, candidate.source)
            }
        }
        return ArtworkFetchResult.Unavailable
    }

    private fun fetchValidated(url: String, source: String): ByteArray? {
        val file = cacheFile(url)
        val cached = runCatching { file.takeIf { it.exists() }?.readBytes() }.getOrNull()
        if (cached != null && cached.isNotEmpty() && System.currentTimeMillis() - file.lastModified() < cacheTtlMs) {
            return cached
        }

        val response = transport.fetch(url) ?: return cached
        if (response.statusCode !in 200..299) return cached
        if (response.contentType?.substringBefore(';')?.trim() !in ALLOWED_MIME_TYPES) return cached
        if (response.bytes.isEmpty() || response.bytes.size > MAXIMUM_ARTWORK_BYTES) return cached

        runCatching {
            cacheDir.mkdirs()
            file.writeBytes(response.bytes)
        }
        return response.bytes
    }

    private fun cacheFile(url: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(cacheDir, name)
    }

    private fun isHttps(url: String): Boolean = url.startsWith("https://")

    companion object {
        const val MAXIMUM_ARTWORK_BYTES = 8 * 1024 * 1024
        const val DEFAULT_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
        val ALLOWED_MIME_TYPES = setOf("image/png", "image/jpeg", "image/webp")
    }
}
