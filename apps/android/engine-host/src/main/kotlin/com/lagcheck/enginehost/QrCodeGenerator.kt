package com.lagcheck.enginehost

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal data class QrMatrixData(
    val size: Int,
    val rows: List<String>,
)

internal object QrCodeGenerator {
    const val MAX_CONTENT_LENGTH = 1024

    fun encode(content: String): QrMatrixData {
        val trimmed = content.trim()
        require(trimmed.isNotEmpty()) { "Conteúdo do QR vazio" }
        require(trimmed.length <= MAX_CONTENT_LENGTH) { "Conteúdo do QR excede o limite" }

        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 0,
        )
        val matrix = QRCodeWriter().encode(trimmed, BarcodeFormat.QR_CODE, 0, 0, hints)
        val size = maxOf(matrix.width, matrix.height)
        val rows = ArrayList<String>(size)
        for (y in 0 until size) {
            val sb = StringBuilder(size)
            for (x in 0 until size) {
                val dark = x < matrix.width && y < matrix.height && matrix.get(x, y)
                sb.append(if (dark) '1' else '0')
            }
            rows.add(sb.toString())
        }
        return QrMatrixData(size = size, rows = rows)
    }

    fun toJson(data: QrMatrixData): JsonObject = buildJsonObject {
        put("size", data.size)
        put("rows", buildJsonArray {
            data.rows.forEach { row -> add(JsonPrimitive(row)) }
        })
    }
}
