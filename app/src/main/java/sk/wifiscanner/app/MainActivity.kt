package sk.wifiscanner.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    companion object {
        // Vlož svoje údaje z Telegramu
        const val TELEGRAM_BOT_TOKEN = "7571070098:AAEqDHawGXKXBYfDEdeBOSOEAA04Ot26Uyk"
        const val TELEGRAM_CHAT_ID = "5717798708"
        const val PERMISSION_REQUEST_CODE = 101
    }

    private lateinit var wifiManager: WifiManager
    private lateinit var locationManager: LocationManager
    private lateinit var statusText: TextView

    // Pamäť už nahlásených sietí (podľa MAC adresy BSSID), aby nespamovalo
    private val reportedBssids = mutableSetOf<String>()
    private var isScanning = false
    private val handler = Handler(Looper.getMainLooper())

    private val scanRunnable = object : Runnable {
        override fun run() {
            if (isScanning) {
                startWifiScan()
                // Opakovať sken každých 30 sekúnd (Android má limit max 4 skeny za 2 minúty)
                handler.postDelayed(this, 30_000)
            }
        }
    }

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val success = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
            if (success) {
                processScanResults()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Jednoduché rozhranie vytvorené priamo v kóde (netreba ani XML layout)
        val layout = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
        }

        val btnToggle = Button(this).apply { text = "Spustiť / Zastaviť skener" }
        statusText = TextView(this).apply {
            text = "Pripravený na skenovanie..."
            textSize = 16f
            setPadding(0, 30, 0, 0)
        }

        layout.addView(btnToggle)
        layout.addView(statusText)
        setContentView(layout)

        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        btnToggle.setOnClickListener {
            if (!hasPermissions()) {
                requestPermissions()
                return@setOnClickListener
            }

            isScanning = !isScanning
            if (isScanning) {
                statusText.text = "Skenovanie beží..."
                registerReceiver(wifiScanReceiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
                handler.post(scanRunnable)
            } else {
                statusText.text = "Skenovanie zastavené."
                handler.removeCallbacks(scanRunnable)
                try { unregisterReceiver(wifiScanReceiver) } catch (_: Exception) {}
            }
        }
    }

    private fun startWifiScan() {
        @Suppress("DEPRECATION")
        wifiManager.startScan()
    }

    @SuppressLint("MissingPermission")
    private fun processScanResults() {
        val results: List<ScanResult> = wifiManager.scanResults
        val openNetworks = results.filter { isOpenNetwork(it) }

        for (network in openNetworks) {
            // Ignoruj skryté siete bez názvu alebo už odoslané siete
            if (network.SSID.isNullOrEmpty() || reportedBssids.contains(network.BSSID)) continue

            reportedBssids.add(network.BSSID)
            val location = getLastKnownLocation()
            val lat = location?.latitude ?: 0.0
            val lon = location?.longitude ?: 0.0

            val logMsg = "Nájdená otvorená WiFi: ${network.SSID} (${network.level} dBm)"
            statusText.text = logMsg

            val telegramMsg = """
                📡 Otvorená WiFi sieť!
                Názov (SSID): ${network.SSID}
                BSSID: ${network.BSSID}
                Signál: ${network.level} dBm
                GPS: $lat, $lon
                Mapa: https://maps.google.com/?q=$lat,$lon
            """.trimIndent()

            sendToTelegram(telegramMsg)
        }
    }

    private fun isOpenNetwork(scanResult: ScanResult): Boolean {
        val cap = scanResult.capabilities.uppercase()
        // Otvorená sieť neobsahuje žiadny z týchto zabezpečovacích protokolov
        return !cap.contains("WEP") && !cap.contains("WPA") && !cap.contains("EAP") && !cap.contains("SAE")
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownLocation(): Location? {
        val providers = locationManager.getProviders(true)
        var bestLocation: Location? = null
        for (provider in providers) {
            val l = locationManager.getLastKnownLocation(provider) ?: continue
            if (bestLocation == null || l.accuracy < bestLocation.accuracy) {
                bestLocation = l
            }
        }
        return bestLocation
    }

    private fun sendToTelegram(message: String) {
        thread {
            try {
                val encodedText = URLEncoder.encode(message, "UTF-8")
                val urlString = "https://api.telegram.org/bot$TELEGRAM_BOT_TOKEN/sendMessage?chat_id=$TELEGRAM_CHAT_ID&text=$encodedText"
                val url = URL(urlString)
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.responseCode // Vykoná požiadavku
                conn.disconnect()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun hasPermissions(): Boolean {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermissions() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            PERMISSION_REQUEST_CODE
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(scanRunnable)
        try { unregisterReceiver(wifiScanReceiver) } catch (_: Exception) {}
    }
}
