package com.samodern.android

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class FolderPickerActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_INITIAL_PATH = "initial_path"
        const val EXTRA_SELECTED_PATH = "selected_path"
    }

    private lateinit var currentDir: File
    private lateinit var pathView: TextView
    private lateinit var statusView: TextView
    private lateinit var useBtn: Button
    private lateinit var listView: ListView
    private var entries: List<File> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initPath = intent.getStringExtra(EXTRA_INITIAL_PATH)
        currentDir = initPath?.let { File(it) }?.takeIf { it.exists() && it.isDirectory }
            ?: Environment.getExternalStorageDirectory()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(32, 24, 32, 24)
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val rootsBtn = Button(this).apply {
            text = "Storage"
            setOnClickListener { showStorageRoots() }
        }
        val upBtn = Button(this).apply {
            text = "Naik"
            setOnClickListener {
                currentDir.parentFile?.takeIf { it.canRead() }?.let { navigateTo(it) }
            }
        }
        pathView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(24, 0, 16, 0)
        }
        topRow.addView(rootsBtn)
        topRow.addView(upBtn)
        topRow.addView(pathView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(topRow)

        statusView = TextView(this).apply {
            textSize = 13f
            setPadding(8, 12, 8, 12)
        }
        root.addView(statusView)

        listView = ListView(this).apply {
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setOnItemClickListener { _, _, position, _ ->
                entries.getOrNull(position)?.let { navigateTo(it) }
            }
        }
        root.addView(listView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, 16, 0, 0)
        }
        val cancelBtn = Button(this).apply {
            text = "Batal"
            setOnClickListener { finish() }
        }
        useBtn = Button(this).apply {
            text = "Pilih Folder Ini"
            setOnClickListener {
                val res = DataValidator.validate(currentDir)
                if (!res.isValid) {
                    Toast.makeText(
                        this@FolderPickerActivity,
                        "Kurang: ${res.missing.joinToString(", ")}",
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
                setResult(
                    Activity.RESULT_OK,
                    Intent().putExtra(EXTRA_SELECTED_PATH, currentDir.absolutePath)
                )
                finish()
            }
        }
        bottomRow.addView(cancelBtn)
        bottomRow.addView(useBtn)
        root.addView(bottomRow)

        setContentView(root)
        navigateTo(currentDir)
    }

    private fun showStorageRoots() {
        val roots = linkedSetOf<File>()
        roots += Environment.getExternalStorageDirectory()
        getExternalFilesDirs(null).forEach { appDir ->
            if (appDir != null) {
                // Potong "/Android/data/..." untuk mendapatkan root SD card
                val path = appDir.absolutePath
                val idx = path.indexOf("/Android/data/")
                if (idx > 0) {
                    val volRoot = File(path.substring(0, idx))
                    if (volRoot.exists() && volRoot.canRead()) roots += volRoot
                }
            }
        }
        entries = roots.toList()
        pathView.text = "Pilih Penyimpanan (Internal / SD Card)"
        val labels = entries.map { it.absolutePath }
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        statusView.setTextColor(Color.LTGRAY)
        statusView.text = "Pilih penyimpanan lalu buka folder data GTA San Andreas PC 1.0."
        useBtn.isEnabled = false
    }

    private fun navigateTo(dir: File) {
        currentDir = dir
        pathView.text = dir.absolutePath

        val dirs = (dir.listFiles() ?: emptyArray())
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .sortedBy { it.name.lowercase() }
        entries = dirs

        val labels = dirs.map { "📁 ${it.name}" }
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)

        val res = DataValidator.validate(dir)
        if (res.isValid) {
            statusView.setTextColor(Color.parseColor("#66BB6A"))
            statusView.text = "VALID (data PC 1.0 lengkap): ${res.found.joinToString(", ")}"
            useBtn.isEnabled = true
        } else {
            statusView.setTextColor(Color.parseColor("#EF5350"))
            statusView.text = "Belum lengkap — kurang: ${res.missing.joinToString(", ")} (harus data PC 1.0, bukan versi mobile)"
            useBtn.isEnabled = false
        }
    }
}
