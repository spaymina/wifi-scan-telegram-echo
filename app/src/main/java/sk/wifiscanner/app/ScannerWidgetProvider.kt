package sk.wifiscanner.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.widget.RemoteViews

class ScannerWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE = "sk.wifiscanner.app.ACTION_TOGGLE"
        private var pulseBright = true

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScannerWidgetProvider::class.java))
            val running = ScannerService.isRunning
            val count = ScannerService.foundCount

            val views = RemoteViews(context.packageName, R.layout.widget_scanner)

            views.setTextViewText(R.id.txt_count, count.toString())

            if (running) {
                // Pulzujúca šípka medzi jasnou a tlmenou zelenou
                val dotColor = if (pulseBright) "#00E676" else "#007A3D"
                pulseBright = !pulseBright

                views.setTextViewText(R.id.txt_status, "➔\uFE0E")
                views.setTextColor(R.id.txt_status, Color.parseColor(dotColor))
                views.setTextColor(R.id.txt_recent, Color.parseColor("#F1F5F9"))
                views.setTextViewText(R.id.txt_recent, ScannerService.recentNetworks.joinToString("\n"))
            } else {
                // Zastavený stav (pauza v sivej farbe)
                views.setTextViewText(R.id.txt_status, "❚❚")
                views.setTextColor(R.id.txt_status, Color.parseColor("#475569"))
                views.setTextViewText(R.id.txt_recent, "")
            }

            views.setOnClickPendingIntent(R.id.widget_root, getToggleIntent(context))

            manager.updateAppWidget(ids, views)
        }

        private fun getToggleIntent(context: Context): PendingIntent {
            val intent = Intent(context, ScannerWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            return PendingIntent.getBroadcast(context, 1, intent, flags)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            val serviceIntent = Intent(context, ScannerService::class.java)
            if (ScannerService.isRunning) {
                context.stopService(serviceIntent)
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            }
        }
    }
}
