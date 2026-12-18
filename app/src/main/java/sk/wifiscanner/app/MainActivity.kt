package sk.wifiscanner.app

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        thread {
            try {
                // Vyžiada root oprávnenie hneď pri prvom otvorení
                val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
                p.waitFor()
            } catch (_: Exception) {}

            runOnUiThread {
                Toast.makeText(this, "Root pripravený! Pridaj si WiFi Scanner widget na plochu.", Toast.LENGTH_LONG).show()
                finish() // Okamžite sa sama zavrie
            }
        }
    }
}
