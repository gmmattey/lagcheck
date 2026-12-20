package com.lagcheck.enginehost

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.lagcheck.catalog.RemoteCatalogTransport
import com.lagcheck.desktop.analytics.Ga4Config
import com.lagcheck.desktop.analytics.Ga4Transport
import com.lagcheck.desktop.library.artwork.ArtworkFetcher
import com.lagcheck.desktop.library.artwork.FetchResult
import com.lagcheck.desktop.library.info.InfoFetch
import com.lagcheck.desktop.library.info.InfoFetcher
import com.lagcheck.desktop.location.IpLocationTransport
import com.lagcheck.desktop.update.UpdateSourceConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class QrCodeGeneratorTest {
    @Test
    fun `QrCodeGenerator produces square bit matrix that ZXing decodes back cleanly`() {
        val url = "https://lagcheck.signallq.com"
        val matrix = QrCodeGenerator.encode(url)

        assertTrue(matrix.size >= 21)
        assertEquals(matrix.size, matrix.rows.size)
        assertTrue(matrix.rows.all { it.length == matrix.size && it.all { ch -> ch == '0' || ch == '1' } })

        val decoded = decodeMatrix(matrix)
        assertEquals(url, decoded)
    }

    @Test
    fun `QrCodeGenerator rejects blank and oversized inputs`() {
        assertFailsWith<IllegalArgumentException> { QrCodeGenerator.encode("") }
        assertFailsWith<IllegalArgumentException> { QrCodeGenerator.encode("   ") }
        assertFailsWith<IllegalArgumentException> {
            QrCodeGenerator.encode("https://lagcheck.signallq.com/" + "a".repeat(QrCodeGenerator.MAX_CONTENT_LENGTH))
        }
    }

    @Test
    fun `qr encode command works in v1 and v2 and validates content`() {
        val tempDir = Files.createTempDirectory("lc_qr_test")
        try {
            val out = ByteArrayOutputStream()
            val lines = listOf(
                """{"type":"hello"}""",
                """{"type":"qr.encode","requestId":"qr-v1","content":"https://lagcheck.signallq.com"}""",
                """{"type":"qr.encode","requestId":"qr-v1-bad","content":"  "}""",
                """{"type":"hello","requestId":"h2","clientVersion":"2.0.0"}""",
                """{"type":"qr.encode","requestId":"qr-v2","content":"https://lagcheck.signallq.com/vs?p=50&g=cs2"}""",
                """{"type":"qr.encode","requestId":"qr-v2-bad","content":123}""",
            ).iterator()

            val host = EngineHost(
                input = { if (lines.hasNext()) lines.next() else null },
                output = { line ->
                    synchronized(out) {
                        out.write(line.toByteArray())
                        out.write('\n'.code)
                    }
                },
                dataDir = tempDir,
                historyDir = tempDir,
                catalogTransport = RemoteCatalogTransport { _, _ -> throw IOException("offline") },
                catalogArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
                libraryArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
                libraryInfoFetcher = InfoFetcher { InfoFetch.NotFound },
                libraryScanners = emptyList(),
                locationTransport = IpLocationTransport { throw IOException("offline") },
                updateSource = UpdateSourceConfig("", "", emptySet()),
                ga4Config = Ga4Config(false, "", ""),
                ga4Transport = Ga4Transport { _, _ -> },
            )
            host.run()

            val messages = out.toString(Charsets.UTF_8)
                .lineSequence()
                .filter { it.isNotBlank() }
                .map { HostJson.parse(it) }
                .toList()

            val qrV1 = messages.first { it.stringField("requestId") == "qr-v1" }
            assertEquals("qr.encode", qrV1.stringField("type"))
            assertEquals("https://lagcheck.signallq.com", decodeJsonQr(qrV1["qr"]!!.jsonObject))

            val qrV1Bad = messages.first { it.stringField("requestId") == "qr-v1-bad" }
            assertEquals("error", qrV1Bad.stringField("type"))
            assertEquals(ErrorCodes.INVALID_REQUEST, qrV1Bad.stringField("code"))

            val qrV2 = messages.first { it.stringField("requestId") == "qr-v2" }
            assertEquals("qr.encode", qrV2.stringField("type"))
            assertEquals("https://lagcheck.signallq.com/vs?p=50&g=cs2", decodeJsonQr(qrV2["qr"]!!.jsonObject))

            val qrV2Bad = messages.first { it.stringField("requestId") == "qr-v2-bad" }
            assertEquals("error", qrV2Bad.stringField("type"))
            assertEquals(ErrorCodes.INVALID_REQUEST, qrV2Bad.stringField("code"))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    internal companion object {
        fun decodeJsonQr(qrObj: JsonObject): String {
            val size = assertNotNull((qrObj["size"] as? JsonPrimitive)?.intOrNull)
            val rows = (qrObj["rows"] as? JsonArray)?.map { row ->
                assertNotNull((row as? JsonPrimitive)?.contentOrNull)
            } ?: error("missing rows")
            return decodeMatrix(QrMatrixData(size = size, rows = rows))
        }

        fun decodeMatrix(matrix: QrMatrixData): String {
            val scale = 4
            val quiet = 4
            val total = (matrix.size + quiet * 2) * scale
            val pixels = IntArray(total * total) { 0xFFFFFF }
            for (y in 0 until matrix.size) {
                val row = matrix.rows[y]
                for (x in 0 until matrix.size) {
                    if (row[x] == '1') {
                        val baseY = (quiet + y) * scale
                        val baseX = (quiet + x) * scale
                        for (dy in 0 until scale) {
                            val rowOffset = (baseY + dy) * total
                            for (dx in 0 until scale) {
                                pixels[rowOffset + baseX + dx] = 0x000000
                            }
                        }
                    }
                }
            }
            val source = RGBLuminanceSource(total, total, pixels)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            return QRCodeReader().decode(bitmap).text
        }

        private fun JsonObject.stringField(name: String): String? =
            (this[name] as? JsonPrimitive)?.contentOrNull
    }
}
