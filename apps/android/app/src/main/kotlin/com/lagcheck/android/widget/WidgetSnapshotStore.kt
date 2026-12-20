package com.lagcheck.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.data.GameCover
import com.lagcheck.android.data.RemoteArtworkRepository
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.session.CheckMode
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

data class WidgetSnapshotState(
    val gameId: String,
    val gameName: String,
    val platform: String,
    val declaredExternalLink: String?,
    val regionLabel: String,
    val verdict: String,
    val pingMs: Double,
    val capturedAt: Long,
    val artworkDrawableName: String? = null,
    val artworkPath: String? = null,
    val jitterMs: Double? = null,
    val packetLossPercent: Double? = null
)

sealed interface WidgetReadResult {
    data class Fresh(val state: WidgetSnapshotState) : WidgetReadResult
    data object Expired : WidgetReadResult
    data object Empty : WidgetReadResult
}

internal object WidgetSnapshotEvaluator {
    const val FOUR_HOURS = 4 * 60 * 60 * 1000L

    fun evaluate(
        capturedAt: Long,
        gameId: String?,
        gameName: String?,
        platform: String?,
        declaredExternalLink: String?,
        regionLabel: String?,
        verdict: String?,
        pingMs: Double,
        artworkDrawableName: String?,
        artworkPath: String?,
        now: Long,
        jitterMs: Double? = null,
        packetLossPercent: Double? = null
    ): WidgetReadResult {
        if (capturedAt <= 0) return WidgetReadResult.Empty
        val validGameId = gameId?.takeIf { it.isNotBlank() } ?: return WidgetReadResult.Empty
        val validGameName = gameName?.takeIf { it.isNotBlank() } ?: return WidgetReadResult.Empty
        val validPlatform = platform?.takeIf { it.isNotBlank() } ?: return WidgetReadResult.Empty
        val validVerdict = verdict?.takeIf { it.isNotBlank() } ?: return WidgetReadResult.Empty
        if (validVerdict == GameReadinessVerdict.INCONCLUSIVE.name) return WidgetReadResult.Empty
        if (!pingMs.isFinite() || pingMs <= 0) return WidgetReadResult.Empty

        val elapsed = now - capturedAt
        if (elapsed !in 0 until FOUR_HOURS) return WidgetReadResult.Expired

        val sanitizedJitter = jitterMs?.takeIf { it.isFinite() && it >= 0.0 }
        val sanitizedLoss = packetLossPercent?.takeIf { it.isFinite() && it >= 0.0 }

        return WidgetReadResult.Fresh(
            WidgetSnapshotState(
                gameId = validGameId,
                gameName = validGameName,
                platform = validPlatform,
                declaredExternalLink = declaredExternalLink,
                regionLabel = regionLabel?.takeIf { it.isNotBlank() } ?: "—",
                verdict = validVerdict,
                pingMs = pingMs,
                capturedAt = capturedAt,
                artworkDrawableName = artworkDrawableName?.takeIf { it.isNotBlank() },
                artworkPath = artworkPath?.takeIf { it.isNotBlank() },
                jitterMs = sanitizedJitter,
                packetLossPercent = sanitizedLoss
            )
        )
    }

    fun isSaveable(verdict: GameReadinessVerdict, pingMs: Double?): Boolean =
        verdict != GameReadinessVerdict.INCONCLUSIVE && pingMs != null && pingMs.isFinite() && pingMs > 0
}

internal enum class WidgetTerminalAction { SAVE, CLEAR, KEEP }

internal object WidgetCompletionPolicy {
    fun decide(
        mode: CheckMode,
        hasAbortReason: Boolean,
        threwError: Boolean,
        verdict: GameReadinessVerdict?,
        pingMs: Double?
    ): WidgetTerminalAction {
        if (mode != CheckMode.COMPLETE) return WidgetTerminalAction.KEEP
        if (hasAbortReason || threwError) return WidgetTerminalAction.CLEAR
        if (verdict == null || !WidgetSnapshotEvaluator.isSaveable(verdict, pingMs)) {
            return WidgetTerminalAction.CLEAR
        }
        return WidgetTerminalAction.SAVE
    }
}

/**
 * Persistência privada do widget Android.
 * Nunca baixa imagens na rede nem envia drawables brutos de vários MB ao RemoteViews:
 * materializa miniatura local <= 360×225 px e <= 200 KB quando há arte já em cache/APK,
 * ou mantém o snapshot válido sem arte (placa neutra).
 */
class WidgetSnapshotStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("lagcheck_widget_snapshot", Context.MODE_PRIVATE)

    fun currentGameId(): String? = prefs.getString("game_id", null)?.takeIf { it.isNotBlank() }

    fun save(game: CatalogGame, item: CheckHistoryItem, regionLabel: String) {
        val ping = item.pingMs
        if (!WidgetSnapshotEvaluator.isSaveable(item.verdict, ping) || ping == null) {
            clear()
            return
        }
        val artworkFile = persistThumbnailIfAvailable(game)
        val editor = prefs.edit()
            .putString("game_id", item.gameId)
            .putString("game_name", item.gameName)
            .putString("platform", item.platform)
            .putString("external_link", item.declaredExternalLink)
            .putString("region", regionLabel)
            .putString("verdict", item.verdict.name)
            .putFloat("ping", ping.toFloat())
            .putLong("captured_at", item.timestamp)
            .putString("artwork", game.drawableResName.takeIf { it.isNotBlank() })
            .putString("artwork_path", artworkFile?.absolutePath)

        val jitter = item.jitterMs?.takeIf { it.isFinite() && it >= 0.0 }
        if (jitter != null) {
            editor.putFloat("jitter_ms", jitter.toFloat())
        } else {
            editor.remove("jitter_ms")
        }

        val loss = item.packetLossPercentage?.takeIf { it.isFinite() && it >= 0.0 }
        if (loss != null) {
            editor.putFloat("packet_loss_pct", loss.toFloat())
        } else {
            editor.remove("packet_loss_pct")
        }

        editor.commit()
        WidgetExpiryScheduler.schedule(context, item.timestamp + FOUR_HOURS)
        LagCheckWidgetProvider.refreshAsync(context)
    }

    fun clear() {
        runCatching { thumbnailFile(context).delete() }
        prefs.edit().clear().commit()
        WidgetExpiryScheduler.cancel(context)
        LagCheckWidgetProvider.refreshAsync(context)
    }

    fun loadState(now: Long = System.currentTimeMillis()): WidgetReadResult = WidgetSnapshotEvaluator.evaluate(
        capturedAt = prefs.getLong("captured_at", 0),
        gameId = prefs.getString("game_id", null),
        gameName = prefs.getString("game_name", null),
        platform = prefs.getString("platform", null),
        declaredExternalLink = prefs.getString("external_link", null),
        regionLabel = prefs.getString("region", "—"),
        verdict = prefs.getString("verdict", null),
        pingMs = prefs.getFloat("ping", Float.NaN).toDouble(),
        artworkDrawableName = prefs.getString("artwork", null),
        artworkPath = prefs.getString("artwork_path", null),
        now = now,
        jitterMs = if (prefs.contains("jitter_ms")) prefs.getFloat("jitter_ms", Float.NaN).toDouble() else null,
        packetLossPercent = if (prefs.contains("packet_loss_pct")) prefs.getFloat("packet_loss_pct", Float.NaN).toDouble() else null
    )

    fun loadFresh(now: Long = System.currentTimeMillis()): WidgetSnapshotState? =
        (loadState(now) as? WidgetReadResult.Fresh)?.state

    private fun persistThumbnailIfAvailable(game: CatalogGame): File? {
        val targetFile = thumbnailFile(context)
        val jpegBytes = materializeThumbnailBytes(game)
        if (jpegBytes == null || jpegBytes.isEmpty() || jpegBytes.size > MAX_ARTWORK_BYTES) {
            runCatching { targetFile.delete() }
            return null
        }
        return runCatching {
            targetFile.parentFile?.mkdirs()
            val temp = File.createTempFile("widget-art-", ".tmp", targetFile.parentFile)
            try {
                temp.writeBytes(jpegBytes)
                if (!temp.renameTo(targetFile)) {
                    targetFile.writeBytes(jpegBytes)
                }
            } finally {
                temp.delete()
            }
            targetFile
        }.getOrNull()
    }

    private fun materializeThumbnailBytes(game: CatalogGame): ByteArray? {
        val cachedFile = RemoteArtworkRepository.cachedFileIfPresent(context, GameCover.url(game), game.artworkRevision)
        if (cachedFile != null) {
            decodeFileDownsampled(cachedFile)?.let { bitmap ->
                val encoded = encodeThumbnailJpeg(bitmap)
                bitmap.recycle()
                if (encoded != null) return encoded
            }
        }
        val resName = game.drawableResName.takeIf { it.isNotBlank() } ?: return null
        val resId = context.resources.getIdentifier(resName, "drawable", context.packageName)
        if (resId == 0) return null
        return decodeResourceDownsampled(resId)?.let { bitmap ->
            val encoded = encodeThumbnailJpeg(bitmap)
            bitmap.recycle()
            encoded
        }
    }

    private fun decodeFileDownsampled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_ARTWORK_WIDTH, MAX_ARTWORK_HEIGHT)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }

    private fun decodeResourceDownsampled(resId: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, bounds)
        if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_ARTWORK_WIDTH, MAX_ARTWORK_HEIGHT)
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeResource(context.resources, resId, options)
    }

    companion object {
        const val FOUR_HOURS = 4 * 60 * 60 * 1000L
        const val MAX_ARTWORK_DIM = 360
        const val MAX_ARTWORK_WIDTH = MAX_ARTWORK_DIM
        const val MAX_ARTWORK_HEIGHT = MAX_ARTWORK_DIM
        const val MAX_ARTWORK_BYTES = 200_000
        private val JPEG_QUALITIES = intArrayOf(72, 56, 40, 28)

        private fun thumbnailFile(context: Context): File = File(File(context.filesDir, "widget"), "latest_artwork.jpg")

        internal fun calculateInSampleSize(srcWidth: Int, srcHeight: Int, reqWidth: Int, reqHeight: Int): Int {
            var sampleSize = 1
            if (srcHeight > reqHeight || srcWidth > reqWidth) {
                val halfHeight = srcHeight / 2
                val halfWidth = srcWidth / 2
                while ((halfHeight / sampleSize) >= reqHeight && (halfWidth / sampleSize) >= reqWidth) {
                    sampleSize *= 2
                }
            }
            return sampleSize
        }

        internal fun encodeThumbnailJpeg(source: Bitmap): ByteArray? {
            if (source.width <= 0 || source.height <= 0) return null
            val longest = max(source.width, source.height).toFloat()
            val scale = kotlin.math.min(1.0f, MAX_ARTWORK_DIM.toFloat() / longest)
            val targetW = max(1, (source.width * scale).roundToInt())
            val targetH = max(1, (source.height * scale).roundToInt())
            val scaled = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.RGB_565)
            try {
                Canvas(scaled).drawBitmap(
                    source,
                    null,
                    Rect(0, 0, targetW, targetH),
                    null
                )
                val stream = ByteArrayOutputStream()
                for (quality in JPEG_QUALITIES) {
                    stream.reset()
                    if (scaled.compress(Bitmap.CompressFormat.JPEG, quality, stream)) {
                        val bytes = stream.toByteArray()
                        if (bytes.isNotEmpty() && bytes.size <= MAX_ARTWORK_BYTES) return bytes
                    }
                }
                return null
            } finally {
                scaled.recycle()
            }
        }
    }
}
