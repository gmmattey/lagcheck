package com.lagcheck.android.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Agenda expiração local pontual às 4 h sem acordar CPU com tela desligada (AlarmManager.RTC),
 * sem rede e sem exigir permissão SCHEDULE_EXACT_ALARM.
 */
internal object WidgetExpiryScheduler {
    private const val REQUEST_CODE = 51052

    fun schedule(context: Context, triggerAtMillis: Long) {
        runCatching {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            manager.setAndAllowWhileIdle(AlarmManager.RTC, triggerAtMillis, pendingIntent(context))
        }
    }

    fun cancel(context: Context) {
        runCatching {
            val manager = context.getSystemService(AlarmManager::class.java) ?: return
            manager.cancel(pendingIntent(context))
        }
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, WidgetExpiryReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

class WidgetExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        LagCheckWidgetProvider.refreshFromReceiver(context, pendingResult)
    }
}
