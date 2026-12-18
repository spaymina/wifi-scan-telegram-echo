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

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScannerWidgetProvider::class.java))
            val running = ScannerService.isRunning
            val count = ScannerService.foundCount

            val views = RemoteViews(context.packageName, R.layout.widget_scanner)

            views.setTextViewText(R.id.txt_count, count.toString())

            if (running) {
                views.setTextViewText(R.id.txt_status, "●  SCANNING")
                views.setTextColor(R.id.txt_status, Color.parseColor("#00E676"))
                views.setTextColor(R.id.txt_recent, Color.parseColor("#F1F5F9"))

                val listText = if (ScannerService.recentNetworks.isEmpty()) {
                    "Hľadám otvorené siete..."
                } else {
                    ScannerService.recentNetworks.joinToString("\n")
                }
                views.setTextViewText(R.id.txt_recent, listText)
            } else {
                views.setTextViewText(R.id.txt_status, "○  SCANNER OFF")
                views.setTextColor(R.id.txt_status, Color.parseColor("#94A3B8"))
                views.setTextColor(R.id.txt_recent, Color.parseColor("#64748B"))
                views.setTextViewText(R.id.txt_recent, "Ťukni pre spustenie")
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
