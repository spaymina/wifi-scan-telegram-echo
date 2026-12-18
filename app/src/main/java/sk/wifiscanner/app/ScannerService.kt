package sk.wifiscanner.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class ScannerService : Service() {

    companion object {
        const val TELEGRAM_BOT_TOKEN = "TVOJ_BOT_TOKEN_Z_BOTFATHER"
        const val TELEGRAM_CHAT_ID = "TVOJE_CHAT_ID"
        const val CHANNEL_ID = "wifi_scanner_channel"

        var isRunning = false
        var foundCount = 0
        // Zoznam posledných 3 nájdených sietí vo formáte "HH:mm - SSID"
        val recentNetworks = mutableListOf<String>()
    }

    private lateinit var wifiManager: WifiManager
    private lateinit var locationManager: LocationManager
    private val reportedBssids = mutableSetOf<String>()
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val scanRunnable = object : Runnable {
        override fun run() {
            if (isRunning) {
                @Suppress("DEPRECATION")
                wifiManager.startScan()
                handler.postDelayed(this, 15_000)
            }
        }
    }

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)) {
                processScanResults()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isRunning) {
            isRunning = true
            startForeground(1, createNotification())
            registerReceiver(wifiScanReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
            handler.post(scanRunnable)
            ScannerWidgetProvider.updateAllWidgets(this)
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun processScanResults() {
        val results: List<ScanResult> = wifiManager.scanResults
        val now = timeFormat.format(Date())
        var updatedWidget = false

        for (network in results) {
            val cap = network.capabilities.uppercase()
            val isOpen = !cap.contains("WEP") && !cap.contains("WPA") && !cap.contains("EAP") && !cap.contains("SAE")

            if (!isOpen || network.SSID.isNullOrEmpty()) continue
            
            // Odstráni starší záznam tej istej siete (podľa jej názvu)
            recentNetworks.removeAll { it.contains("  ${network.SSID}  (") }
            // Pridá nový záznam na prvú pozíciu bez pomlčky: "HH:mm  SSID  (-dBm)"
            recentNetworks.add(0, "$now  ${network.SSID}  (${network.level})")
            if (recentNetworks.size > 3) {
                recentNetworks.removeAt(recentNetworks.lastIndex)
            }
            updatedWidget = true

            // Na Telegram pošle len vtedy, ak túto konkrétnu MAC (BSSID) ešte neposlal
            if (!reportedBssids.contains(network.BSSID)) {
                reportedBssids.add(network.BSSID)
                foundCount++

                val loc = getLastKnownLocation()
                val lat = loc?.latitude ?: 0.0
                val lon = loc?.longitude ?: 0.0

                val safeSsid = network.SSID.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                val telegramMsg = "<b>$safeSsid</b> (${network.level} dBm)\n<a href=\"https://maps . google . com/?q=$lat,$lon\">$lat, $lon</a>"

                sendToTelegram(telegramMsg)
            }
        }

        if (updatedWidget) {
            ScannerWidgetProvider.updateAllWidgets(this)
        }
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLocation(): Location? {
        var bestLocation: Location? = null
        for (provider in locationManager.getProviders(true)) {
            val l = locationManager.getLastKnownLocation(provider) ?: continue
            if (bestLocation == null || l.accuracy < bestLocation.accuracy) bestLocation = l
        }
        return bestLocation
    }

    private fun sendToTelegram(message: String) {
        thread {
            try {
                val encodedText = URLEncoder.encode(message, "UTF-8")
                val urlString = "https://api . telegram . org/bot$TELEGRAM_BOT_TOKEN/sendMessage?chat_id=$TELEGRAM_CHAT_ID&text=$encodedText&parse_mode=HTML&disable_web_page_preview=true"
                val conn = URL(urlString).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.responseCode
                conn.disconnect()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(scanRunnable)
        try { unregisterReceiver(wifiScanReceiver) } catch (_: Exception) {}
        ScannerWidgetProvider.updateAllWidgets(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "WiFi Scanner", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WiFi Scanner beží")
            .setContentText("Hľadám otvorené siete na pozadí...")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .build()
    }
}
