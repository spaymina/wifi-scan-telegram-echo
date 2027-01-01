package sk.wifiscanner.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private var isEditing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        thread {
            try {
                val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
                p.waitFor()
            } catch (_: Exception) {}
        }

        val prefs = getSharedPreferences("wifi_scanner_prefs", Context.MODE_PRIVATE)

        val etToken = findViewById<EditText>(R.id.etToken)
        val etChatId = findViewById<EditText>(R.id.etChatId)
        val etIgnoreList = findViewById<EditText>(R.id.etIgnoreList)
        val btnSaveEdit = findViewById<Button>(R.id.btnSave)
        val btnStart = findViewById<Button>(R.id.btnStart)
        val btnStop = findViewById<Button>(R.id.btnStop)

        val savedToken = prefs.getString("tg_token", "") ?: ""
        val savedChatId = prefs.getString("tg_chat_id", "") ?: ""
        val savedIgnore = prefs.getString("ignore_list", "DIRECT-\nVodafone\n") ?: ""

        etToken.setText(savedToken)
        etChatId.setText(savedChatId)
        etIgnoreList.setText(savedIgnore)

        fun updateUiState(editing: Boolean) {
            isEditing = editing
            etToken.isEnabled = editing
            etChatId.isEnabled = editing
            etIgnoreList.isEnabled = editing

            if (editing) {
                btnSaveEdit.text = "Uložiť nastavenia"
                etIgnoreList.requestFocus()
            } else {
                btnSaveEdit.text = "Editovať"
                etToken.clearFocus()
                etChatId.clearFocus()
                etIgnoreList.clearFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(btnSaveEdit.windowToken, 0)
            }
        }

        updateUiState(savedToken.isEmpty() && savedChatId.isEmpty())

        btnSaveEdit.setOnClickListener {
            if (isEditing) {
                val token = etToken.text.toString().trim()
                val chatId = etChatId.text.toString().trim()
                val ignoreText = etIgnoreList.text.toString()

                prefs.edit()
                    .putString("tg_token", token)
                    .putString("tg_chat_id", chatId)
                    .putString("ignore_list", ignoreText)
                    .apply()

                // Okamžite vymaže ignorované siete z widgetu
                val keywords = ignoreText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (keywords.isNotEmpty()) {
                    val removed = ScannerService.recentNetworks.removeAll { entry ->
                        keywords.any { kw -> entry.contains(kw, ignoreCase = true) }
                    }
                    if (removed) {
                        ScannerWidgetProvider.updateAllWidgets(this)
                    }
                }

                updateUiState(false)
                Toast.makeText(this, "Nastavenia uložené", Toast.LENGTH_SHORT).show()
            } else {
                updateUiState(true)
            }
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
