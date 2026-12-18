package sk.wifiscanner.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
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
        val recentNetworks = mutableListOf<String>()
    }

    private val reportedBssids = mutableSetOf<String>()
    private val handler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val scanRunnable = object : Runnable {
        override fun run() {
            if (isRunning) {
                thread {
                    performRootScan()
                }
                ScannerWidgetProvider.updateAllWidgets(this@ScannerService)
                handler.postDelayed(this, 5_000) // Skenuje každých 5 sekúnd bez limitov
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isRunning) {
            isRunning = true
            startForeground(1, createNotification())
            handler.post(scanRunnable)
            ScannerWidgetProvider.updateAllWidgets(this)
        }
        return START_STICKY
    }

    private fun performRootScan() {
        // Spustí sken a prečíta výsledky priamo z wpa_supplicant cez root
        val output = runRootCommand("wpa_cli -i wlan0 scan >/dev/null 2>&1; sleep 1; wpa_cli -i wlan0 scan_results")
        if (output.isBlank()) return

        val now = timeFormat.format(Date())
        var updatedWidget = false

        // Formát riadku z wpa_cli: bssid / frequency / signal level / flags / ssid
        val lines = output.lines().drop(1) // Preskočí hlavičku
        for (line in lines) {
            val parts = line.split("\t")
            if (parts.size < 5) continue

            val bssid = parts[0].trim()
            val level = parts[2].trim()
            val flags = parts[3].uppercase()
            val rawSsid = parts[4].trim()

            // Ignoruj skryté siete
            if (rawSsid.isEmpty() || rawSsid.startsWith("\\x00")) continue

            // Dekódovanie escape sekvencií z wpa_cli (napr. \x20 -> medzera)
            val ssid = decodeWpaSsid(rawSsid)

            // Kontrola, či je sieť otvorená (nemá žiadne šifrovanie)
            val isOpen = !flags.contains("WPA") && !flags.contains("WEP") && !flags.contains("EAP") && !flags.contains("SAE")
            if (!isOpen) continue

            // Aktualizácia zoznamu na widgete
            recentNetworks.removeAll { it.contains("  $ssid  (") }
            recentNetworks.add(0, "$now  $ssid  ($level)")
            if (recentNetworks.size > 3) {
                recentNetworks.removeAt(recentNetworks.lastIndex)
            }
            updatedWidget = true

            // Odoslanie na Telegram (iba raz pre každé BSSID)
            if (!reportedBssids.contains(bssid)) {
                reportedBssids.add(bssid)
                foundCount++

                val (lat, lon) = getRootGpsCoordinates()
                val safeSsid = ssid.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                val telegramMsg = "<b>$safeSsid</b> ($level dBm)\n<a href=\"https://maps . google . com/?q=$lat,$lon\">$lat, $lon</a>"

                sendToTelegram(telegramMsg)
            }
        }

        if (updatedWidget) {
            ScannerWidgetProvider.updateAllWidgets(this)
        }
    }

    private fun getRootGpsCoordinates(): Pair<String, String> {
        // Vytiahne posledné súradnice priamo zo systémovej služby cez root
        val dump = runRootCommand("dumpsys location | grep -E 'Location\\[gps|Location\\[fused|Location\\[network' | head -n 1")
        val regex = Regex("([-+]?\\d+\\.\\d+),([-+]?\\d+\\.\\d+)")
        val match = regex.find(dump)
        return if (match != null) {
            Pair(match.groupValues[1], match.groupValues[2])
        } else {
            Pair("0.0", "0.0")
        }
    }

    private fun runRootCommand(cmd: String): String {
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            val result = process.inputStream.bufferedReader().readText()
            process.waitFor()
            result
        } catch (_: Exception) {
            ""
        }
    }

    private fun decodeWpaSsid(raw: String): String {
        return try {
            val bytes = mutableListOf<Byte>()
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '\\' && i + 3 < raw.length && raw[i + 1] == 'x') {
                    val hex = raw.substring(i + 2, i + 4)
                    bytes.add(hex.toInt(16).toByte())
                    i += 4
                } else {
                    bytes.add(raw[i].code.toByte())
                    i++
                }
            }
            String(bytes.toByteArray(), Charsets.UTF_8)
        } catch (_: Exception) {
            raw
        }
    }

    private fun sendToTelegram(message: String) {
        thread {
            try {
                val encodedText = URLEncoder.encode(message, "UTF-8")
                val urlString = "https://api . telegram . org/bot$TELEGRAM_BOT_TOKEN/sendMessage?chat_id=$TELEGRAM_CHAT_ID&text=$encodedText&parse_mode=HTML"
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
