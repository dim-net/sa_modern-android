package com.samodern.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class LogViewerActivity : AppCompatActivity() {
    private lateinit var logText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(24, 20, 24, 20)
        }

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val title = TextView(this).apply {
            text = "Log: ${SaModernApp.logFile.name}"
            setTextColor(Color.WHITE)
            textSize = 15f
        }
        val copyBtn = Button(this).apply {
            text = "Salin"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("sa_modern_log", logText.text))
                Toast.makeText(this@LogViewerActivity, "Log disalin", Toast.LENGTH_SHORT).show()
            }
        }
        val clearBtn = Button(this).apply {
            text = "Hapus"
            setOnClickListener {
                SaModernApp.logFile.writeText("")
                refreshLog()
            }
        }
        val backBtn = Button(this).apply {
            text = "Tutup"
            setOnClickListener { finish() }
        }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(copyBtn)
        bar.addView(clearBtn)
        bar.addView(backBtn)
        root.addView(bar)

        val scroll = ScrollView(this)
        logText = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(Color.parseColor("#E0E0E0"))
            setPadding(8, 12, 8, 12)
        }
        scroll.addView(logText)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        refreshLog()
    }

    private fun refreshLog() {
        val sb = StringBuilder()
        val mainLog = SaModernApp.logFile
        if (mainLog.exists()) {
            val content = mainLog.readText()
            // Batasi 64 KB terakhir agar tidak lambat dibuka di ponsel
            val tail = if (content.length > 65536) "...(dipotong)...\n" + content.takeLast(65536) else content
            sb.append("=== ").append(mainLog.absolutePath).append(" ===\n")
            sb.append(tail).append("\n")
        } else {
            sb.append("Belum ada log.\n")
        }

        val userDir = File(getExternalFilesDir(null) ?: filesDir, "user")
        val crashFiles = userDir?.listFiles { f ->
            f.isFile && (f.name.startsWith("crash-") || f.name.startsWith("hang-"))
        }?.sortedByDescending { it.lastModified() }?.take(2).orEmpty()

        for (cf in crashFiles) {
            sb.append("\n=== ").append(cf.name).append(" ===\n")
            sb.append(cf.readText().take(16384)).append("\n")
        }

        logText.text = sb.toString()
    }
}
