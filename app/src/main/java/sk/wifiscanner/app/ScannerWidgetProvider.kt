package sk.wifiscanner.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.view.View
import android.widget.RemoteViews

class ScannerWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_START = "sk.wifiscanner.app.ACTION_START"
        const val ACTION_STOP = "sk.wifiscanner.app.ACTION_STOP"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScannerWidgetProvider::class.java))
            val running = ScannerService.isRunning
            val count = ScannerService.foundCount

            val views = RemoteViews(context.packageName, R.layout.widget_scanner)

            if (running) {
                views.setTextViewText(R.id.txt_status, "SCAN: ON ($count)")
                views.setTextColor(R.id.txt_status, Color.parseColor("#38BDF8"))
                views.setTextColor(R.id.btn_scan_on, Color.parseColor("#38BDF8"))
                views.setTextColor(R.id.btn_scan_off, Color.WHITE)

                // Zobrazenie posledných 3 sietí len keď je skener aktívny
                views.setViewVisibility(R.id.txt_recent, View.VISIBLE)
                val listText = if (ScannerService.recentNetworks.isEmpty()) {
                    "Čakám na siete..."
                } else {
                    ScannerService.recentNetworks.joinToString("\n")
                }
                views.setTextViewText(R.id.txt_recent, listText)
            } else {
                views.setTextViewText(R.id.txt_status, "SCAN: OFF ($count)")
                views.setTextColor(R.id.txt_status, Color.parseColor("#94A3B8"))
                views.setTextColor(R.id.btn_scan_on, Color.WHITE)
                views.setTextColor(R.id.btn_scan_off, Color.parseColor("#F87171"))
                views.setViewVisibility(R.id.txt_recent, View.GONE)
            }

            views.setOnClickPendingIntent(R.id.btn_scan_on, getPendingIntent(context, 1, ACTION_START))
            views.setOnClickPendingIntent(R.id.btn_scan_off, getPendingIntent(context, 2, ACTION_STOP))

            manager.updateAppWidget(ids, views)
        }

        private fun getPendingIntent(context: Context, code: Int, actionName: String): PendingIntent {
            val intent = Intent(context, ScannerWidgetProvider::class.java).apply { action = actionName }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            return PendingIntent.getBroadcast(context, code, intent, flags)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val serviceIntent = Intent(context, ScannerService::class.java)
        when (intent.action) {
            ACTION_START -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            }
            ACTION_STOP -> {
                context.stopService(serviceIntent)
            }
        }
    }
}
