package com.lagcheck.desktop.location

import com.lagcheck.desktop.LocalData
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration

data class ApproxLocation(val city: String?, val country: String?, val lat: Double, val lon: Double)

fun interface IpLocationTransport { fun get(uri: URI): HttpResponse<String> }

class IpLocationClient(
    private val transport: IpLocationTransport = HttpTransport,
    private val legacyCacheFile: Path? = LocalData.directory.resolve("approx-location.properties")
) {
    @Volatile
    private var cachedLocation: ApproxLocation? = null

    init {
        deleteLegacyCache()
    }

    fun cached(): ApproxLocation? = cachedLocation

    fun fetch(): ApproxLocation? = runCatching {
        val response = transport.get(URI.create(ENDPOINT))
        if (response.statusCode() !in 200..299) null else decode(response.body())?.also { cachedLocation = it }
    }.getOrNull()

    fun clearCache() {
        cachedLocation = null
        deleteLegacyCache()
    }

    private fun deleteLegacyCache() {
        legacyCacheFile?.let { file ->
            runCatching { Files.deleteIfExists(file) }
        }
    }

    internal fun decode(body: String): ApproxLocation? {
        fun string(name: String) = Regex("\\\"$name\\\"\\s*:\\s*(null|\\\"([^\\\"]*)\\\")").find(body)?.let { if (it.groupValues[1] == "null") null else it.groupValues[2] }
        fun number(name: String) = Regex("\\\"$name\\\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?)").find(body)?.groupValues?.get(1)?.toDoubleOrNull()
        val lat = number("lat") ?: return null; val lon = number("lon") ?: return null
        return valid(ApproxLocation(string("city"), string("country"), lat, lon))
    }

    private fun valid(value: ApproxLocation) = value.takeIf {
        it.lat.isFinite() && it.lon.isFinite() && it.lat in -90.0..90.0 && it.lon in -180.0..180.0
    }

    companion object {
        const val ENDPOINT = "https://lagcheck.signallq.com/v1/approx-location"
    }
}

private object HttpTransport : IpLocationTransport {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()
    override fun get(uri: URI): HttpResponse<String> = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3))
        .header("User-Agent", "lagcheck-desktop/1.0").GET().build(), HttpResponse.BodyHandlers.ofString())
}
