package com.lagcheck.android.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Receiver oficial do widget Lagcheck (`ComponentName` preservado no AndroidManifest.xml).
 * Não baixa arte, não lê rede e não mede: só publica o snapshot já validado via Jetpack Glance.
 */
class LagCheckWidgetProvider : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = LagCheckGlanceWidget()

    companion object {
        private const val MAX_BINDER_BITMAP_DIM = 480
        private val refreshMutex = Mutex()
        private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        suspend fun refresh(context: Context) {
            val appContext = context.applicationContext
            refreshMutex.withLock {
                LagCheckGlanceWidget().updateAll(appContext)
            }
        }

        fun refreshAsync(context: Context) {
            val appContext = context.applicationContext
            refreshScope.launch {
                runCatching { refresh(appContext) }
            }
        }

        fun refreshFromReceiver(context: Context, pendingResult: BroadcastReceiver.PendingResult) {
            val appContext = context.applicationContext
            refreshScope.launch {
                try {
                    runCatching { refresh(appContext) }
                } finally {
                    pendingResult.finish()
                }
            }
        }

        internal fun decodeSafeWidgetBitmap(artworkPath: String?): Bitmap? {
            if (artworkPath.isNullOrBlank()) return null
            val file = File(artworkPath)
            if (!file.isFile || file.length() !in 1..WidgetSnapshotStore.MAX_ARTWORK_BYTES.toLong()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth !in 1..MAX_BINDER_BITMAP_DIM || bounds.outHeight !in 1..MAX_BINDER_BITMAP_DIM) {
                return null
            }
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inSampleSize = WidgetSnapshotStore.calculateInSampleSize(
                    bounds.outWidth,
                    bounds.outHeight,
                    WidgetSnapshotStore.MAX_ARTWORK_WIDTH,
                    WidgetSnapshotStore.MAX_ARTWORK_HEIGHT
                )
            }
            return BitmapFactory.decodeFile(file.absolutePath, options)
        }
    }
}
