package com.lagcheck.desktop.location

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpHeaders
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.util.Optional
import javax.net.ssl.SSLSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class IpLocationClientTest {
    private val client = IpLocationClient(legacyCacheFile = null)

    private fun response(uri: URI, status: Int, body: String): HttpResponse<String> = object : HttpResponse<String> {
        override fun statusCode(): Int = status
        override fun request(): HttpRequest = HttpRequest.newBuilder(uri).build()
        override fun previousResponse(): Optional<HttpResponse<String>> = Optional.empty()
        override fun headers(): HttpHeaders = HttpHeaders.of(emptyMap()) { _, _ -> true }
        override fun body(): String = body
        override fun sslSession(): Optional<SSLSession> = Optional.empty()
        override fun uri(): URI = uri
        override fun version(): HttpClient.Version = HttpClient.Version.HTTP_1_1
    }

    @Test fun `accepts a complete worker response`() {
        val value = client.decode("{\"city\":\"Rio\",\"country\":\"BR\",\"lat\":-22.5,\"lon\":-43.0}")
        assertEquals("Rio", value?.city)
        assertEquals(-22.5, value?.lat)
    }

    @Test fun `rejects malformed and out of range worker responses`() {
        assertNull(client.decode("{bad}"))
        assertNull(client.decode("{\"city\":null,\"country\":null,\"lat\":91,\"lon\":0}"))
    }

    @Test fun `keeps location in memory only and deletes legacy cache file`() {
        val dir = Files.createTempDirectory("lc_location_test")
        try {
            val legacyFile = dir.resolve("approx-location.properties")
            Files.writeString(legacyFile, "Rio\nBR\n-22.5\n-43.0")

            val firstClient = IpLocationClient(
                transport = IpLocationTransport { uri ->
                    response(uri, 200, """{"city":"São Paulo","country":"BR","lat":-23.5,"lon":-46.6}""")
                },
                legacyCacheFile = legacyFile,
            )

            assertFalse(Files.exists(legacyFile))
            assertNull(firstClient.cached())

            val fetched = firstClient.fetch()
            assertEquals(ApproxLocation("São Paulo", "BR", -23.5, -46.6), fetched)
            assertEquals(fetched, firstClient.cached())
            assertFalse(Files.exists(legacyFile))

            val nextProcessClient = IpLocationClient(
                transport = IpLocationTransport { uri -> response(uri, 500, "") },
                legacyCacheFile = legacyFile,
            )
            assertNull(nextProcessClient.cached())
            assertNull(nextProcessClient.fetch())

            firstClient.clearCache()
            assertNull(firstClient.cached())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test fun `failed fetch keeps previous memory cache untouched or null`() {
        val failing = IpLocationClient(
            transport = IpLocationTransport { uri -> response(uri, 503, "") },
            legacyCacheFile = null,
        )
        assertNull(failing.fetch())
        assertNull(failing.cached())
    }
}
