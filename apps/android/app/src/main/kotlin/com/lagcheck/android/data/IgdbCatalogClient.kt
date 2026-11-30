package com.lagcheck.android.data

import com.lagcheck.domain.model.AutomaticProfileClassification
import com.lagcheck.domain.model.IgdbClassificationSignals
import com.lagcheck.domain.rules.AutomaticProfileClassifier
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Decisão 159/160 (só Android e iOS): cliente da rota `/v1/catalog/igdb`
 * publicada no Worker `lagcheck-site`. Usado para buscar/consultar metadados
 * IGDB para expandir o catálogo de descoberta (categoria, candidatos de arte,
 * sinais de classificação) — o Worker nunca decide `profileID`; a classificação
 * roda aqui no dispositivo via `AutomaticProfileClassifier v1` (Decisão 160),
 * puro e versionado. Um `IgdbCatalogEntry` é sempre candidato de descoberta,
 * nunca entra direto no catálogo de medição (`catalog-v3`) — isso é a próxima
 * fatia. Qualquer falha de rede/parse retorna vazio/nulo silenciosamente;
 * nunca derruba a tela que chamou.
 */
data class IgdbArtworkCandidate(val source: String, val url: String)

data class IgdbCatalogEntry(
    val igdbId: Int,
    val slug: String?,
    val name: String,
    val category: String,
    val isBaseGame: Boolean,
    val networkMultiplayer: Boolean,
    val allowlisted: Boolean,
    val platforms: List<String>,
    val artworkCandidates: List<IgdbArtworkCandidate>,
    val classification: AutomaticProfileClassification
)

interface IgdbCatalogHttpTransport {
    /** `null` em qualquer falha de rede; nunca lança. */
    fun fetch(url: String): IgdbCatalogHttpResponse?
}

data class IgdbCatalogHttpResponse(val statusCode: Int, val body: String)

class HttpUrlConnectionIgdbCatalogTransport(
    private val connectTimeoutMs: Int = 6_000,
    private val readTimeoutMs: Int = 8_000
) : IgdbCatalogHttpTransport {
    override fun fetch(url: String): IgdbCatalogHttpResponse? {
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use(BufferedReader::readText) ?: ""
                IgdbCatalogHttpResponse(code, body)
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Cliente de leitura (busca e detalhe de jogo) da rota IGDB do catálogo.
 * Não grava nada, não decide classificação final — o resultado é um
 * candidato para curadoria, não um jogo já elegível para medição.
 */
class IgdbCatalogClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val transport: IgdbCatalogHttpTransport = HttpUrlConnectionIgdbCatalogTransport()
) {
    /** Busca por nome. Retorna lista vazia em qualquer falha (rede, 503, 429, payload malformado). */
    fun search(query: String, limit: Int? = null): List<IgdbCatalogEntry> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = buildString {
            append(baseUrl).append("/search?q=").append(encodedQuery)
            if (limit != null) append("&limit=").append(limit)
        }
        val response = transport.fetch(url) ?: return emptyList()
        if (response.statusCode != 200) return emptyList()
        return runCatching { parseSearchResponse(response.body) }.getOrDefault(emptyList())
    }

    /** Detalhe de um jogo por id IGDB. `null` em qualquer falha ou jogo não elegível. */
    fun getGame(igdbId: Int): IgdbCatalogEntry? {
        val response = transport.fetch("$baseUrl/game/$igdbId") ?: return null
        if (response.statusCode != 200) return null
        return runCatching { parseGameResponse(response.body) }.getOrNull()
    }

    private fun parseSearchResponse(body: String): List<IgdbCatalogEntry> {
        val root = Json.parseToJsonElement(body).jsonObject
        if (root.boolean("ok") != true) return emptyList()
        val results = root.array("results") ?: return emptyList()
        return results.mapNotNull { element -> runCatching { parseEntry(element.jsonObject) }.getOrNull() }
    }

    private fun parseGameResponse(body: String): IgdbCatalogEntry? {
        val root = Json.parseToJsonElement(body).jsonObject
        if (root.boolean("ok") != true) return null
        val game = (root["game"] as? JsonObject) ?: return null
        return parseEntry(game)
    }

    private fun parseEntry(o: JsonObject): IgdbCatalogEntry {
        val platforms = o.array("platforms")?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
        val artworkCandidates = o.array("artworkCandidates")?.map { c ->
            val candidate = c.jsonObject
            IgdbArtworkCandidate(candidate.string("source")!!, candidate.string("url")!!)
        } ?: emptyList()
        val isBaseGame = o.boolean("isBaseGame") ?: false
        // `platforms` vem fora do bloco `classification` (é sinal de apresentação desde a
        // Decisão 159) mas também é sinal de confiança do classificador (achado do
        // Camillo/Renan: sem isto, o +10 de plataforma do AutomaticProfileClassifier nunca
        // dispara em aparelho real).
        val signals = parseClassificationSignals(o["classification"] as? JsonObject, isBaseGame, platforms)
        return IgdbCatalogEntry(
            igdbId = o.int("igdbId")!!,
            slug = o.string("slug"),
            name = o.string("name")!!,
            category = o.string("category")!!,
            isBaseGame = isBaseGame,
            networkMultiplayer = o.boolean("networkMultiplayer") ?: false,
            allowlisted = o.boolean("allowlisted") ?: false,
            platforms = platforms,
            artworkCandidates = artworkCandidates,
            classification = AutomaticProfileClassifier.classify(signals)
        )
    }

    /**
     * `classification` ausente (Worker antigo em cache ou campo omitido) nunca
     * derruba o parse: cai em sinais vazios, que o classificador trata como
     * inelegível (sem `onlineMax`/`onlineCoop`) — nunca finge confiança.
     */
    private fun parseClassificationSignals(o: JsonObject?, isBaseGame: Boolean, platforms: List<String>): IgdbClassificationSignals {
        if (o == null) return IgdbClassificationSignals(isBaseGame = isBaseGame, platforms = platforms)
        return IgdbClassificationSignals(
            genres = o.stringArray("genres"),
            themes = o.stringArray("themes"),
            keywords = o.stringArray("keywords"),
            gameModes = o.stringArray("gameModes"),
            playerPerspectives = o.stringArray("playerPerspectives"),
            platforms = platforms,
            franchises = o.stringArray("franchises"),
            isBaseGame = isBaseGame,
            onlineMax = o.int("onlineMax"),
            onlineCoop = o.boolean("onlineCoop")
        )
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.boolean(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.stringArray(key: String): List<String> =
        array(key)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

    companion object {
        const val DEFAULT_BASE_URL = "https://lagcheck.signallq.com/v1/catalog/igdb"
    }
}
