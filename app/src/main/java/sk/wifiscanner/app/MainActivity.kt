package sk.wifiscanner.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("wifi_scanner_prefs", Context.MODE_PRIVATE)

        val etToken = findViewById<EditText>(R.id.etToken)
        val etChatId = findViewById<EditText>(R.id.etChatId)
        val btnSave = findViewById<Button>(R.id.btnSave)
        val btnStart = findViewById<Button>(R.id.btnStart)
        val btnStop = findViewById<Button>(R.id.btnStop)

        // Načítanie už uložených hodnôt
        etToken.setText(prefs.getString("tg_token", ""))
        etChatId.setText(prefs.getString("tg_chat_id", ""))

        btnSave.setOnClickListener {
            val token = etToken.text.toString().trim()
            val chatId = etChatId.text.toString().trim()

            prefs.edit()
                .putString("tg_token", token)
                .putString("tg_chat_id", chatId)
                .apply()

            Toast.makeText(this, "Nastavenia uložené", Toast.LENGTH_SHORT).show()
        }

        btnStart.setOnClickListener {
            val intent = Intent(this, ScannerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            Toast.makeText(this, "Skener spustený", Toast.LENGTH_SHORT).show()
        }

        btnStop.setOnClickListener {
            stopService(Intent(this, ScannerService::class.java))
            Toast.makeText(this, "Skener zastavený", Toast.LENGTH_SHORT).show()
        }
    }
}
