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
        const val CHANNEL_ID = "wifi_scanner_channel"

        var isRunning = false
        var foundCount = 0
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
                processScanResults()
                ScannerWidgetProvider.updateAllWidgets(this@ScannerService)
                handler.postDelayed(this, 5_000)
            }
        }
    }

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            processScanResults()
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    1,
                    createNotification(),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(1, createNotification())
            }

            // Cez root udelí GPS oprávnenia a zapne lokalizáciu
            thread {
                try {
                    val cmds = arrayOf(
                        "su", "-c",
                        "pm grant sk.wifiscanner.app android.permission.ACCESS_FINE_LOCATION; " +
                        "pm grant sk.wifiscanner.app android.permission.ACCESS_COARSE_LOCATION; " +
                        "pm grant sk.wifiscanner.app android.permission.ACCESS_BACKGROUND_LOCATION; " +
                        "settings put secure location_mode 3"
                    )
                    Runtime.getRuntime().exec(cmds).waitFor()
                } catch (_: Exception) {}
            }

            registerReceiver(wifiScanReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
            handler.post(scanRunnable)
            ScannerWidgetProvider.updateAllWidgets(this)
        }
        return START_STICKY
    }

    // Načíta aktuálny zoznam ignorovaných slov priamo z nastavení aplikácie
    private fun getIgnoreKeywords(): List<String> {
        val prefs = getSharedPreferences("wifi_scanner_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("ignore_list", "DIRECT-\nVodafone\n") ?: ""
        return raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    @SuppressLint("MissingPermission")
    private fun processScanResults() {
        val results: List<ScanResult> = try {
            wifiManager.scanResults ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val now = timeFormat.format(Date())
        var updatedWidget = false
        val currentIgnoreList = getIgnoreKeywords()

        for (network in results) {
            val cap = network.capabilities.uppercase()
            val isOpen = !cap.contains("WEP") && !cap.contains("WPA") && !cap.contains("EAP") && !cap.contains("SAE")

            if (!isOpen || network.SSID.isNullOrEmpty()) continue

            // Kontrola ignore listu (nerozlišuje veľké/malé písmená)
            val isIgnored = currentIgnoreList.any { keyword ->
                network.SSID.contains(keyword, ignoreCase = true)
            }
            if (isIgnored) continue

            recentNetworks.removeAll { it.contains("  ${network.SSID}  (") }
            recentNetworks.add(0, "$now  ${network.SSID}  (${network.level})")
            if (recentNetworks.size > 3) {
                recentNetworks.removeAt(recentNetworks.lastIndex)
            }
            updatedWidget = true

            if (!reportedBssids.contains(network.BSSID)) {
                reportedBssids.add(network.BSSID)
                foundCount++

                val loc = getLastKnownLocation()
                val lat = loc?.latitude ?: 0.0
                val lon = loc?.longitude ?: 0.0

                val safeSsid = network.SSID.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                val mapUrl = "https://maps.google." + "com/?q=$lat,$lon"
                val telegramMsg = "<b>$safeSsid</b> (${network.level} dBm)\n<a href=\"$mapUrl\">$lat, $lon</a>"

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
        val prefs = getSharedPreferences("wifi_scanner_prefs", Context.MODE_PRIVATE)
        val token = prefs.getString("tg_token", "")?.trim() ?: ""
        val chatId = prefs.getString("tg_chat_id", "")?.trim() ?: ""

        if (token.isEmpty() || chatId.isEmpty()) return

        thread {
            try {
                val encodedText = URLEncoder.encode(message, "UTF-8")
                val baseUrl = "https://api." + "telegram.org/bot"
                val urlString = baseUrl + token + "/sendMessage?chat_id=" + chatId + "&text=" + encodedText + "&parse_mode=HTML"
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
            val channel = NotificationChannel(CHANNEL_ID, "WiFi Scanner", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("WiFi Scanner")
            .setContentText("Aktívny")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .build()
    }
}
