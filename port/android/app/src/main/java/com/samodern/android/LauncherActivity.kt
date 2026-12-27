package com.samodern.android

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File

class LauncherActivity : AppCompatActivity() {
    private val prefsName = "sa_modern_prefs"
    private val keyDataDir = "data_dir"

    private lateinit var permStatus: TextView
    private lateinit var folderStatus: TextView
    private lateinit var playBtn: Button
    private lateinit var permBtn: Button

    private val folderPickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val path = result.data?.getStringExtra(FolderPickerActivity.EXTRA_SELECTED_PATH)
                if (!path.isNullOrBlank()) {
                    saveDataDir(path)
                    refreshState()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 36, 48, 36)
        }

        val title = TextView(this).apply {
            text = "sa_modern — Android Launcher"
            textSize = 22f
            setTextColor(Color.WHITE)
        }
        val subtitle = TextView(this).apply {
            text = "Mendukung data GTA San Andreas PC 1.0 (bukan versi mobile). User dir: ${File(getExternalFilesDir(null) ?: filesDir, "user").absolutePath}"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, 6, 0, 20)
        }
        root.addView(title)
        root.addView(subtitle)

        permStatus = TextView(this).apply {
            textSize = 13f
            setPadding(0, 4, 0, 8)
        }
        folderStatus = TextView(this).apply {
            textSize = 13f
            setPadding(0, 4, 0, 20)
        }
        root.addView(permStatus)
        root.addView(folderStatus)

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        playBtn = Button(this).apply {
            text = "MAIN"
            setOnClickListener { launchGame() }
        }
        val folderBtn = Button(this).apply {
            text = "Ganti Folder"
            setOnClickListener { openFolderPicker() }
        }
        val controlsBtn = Button(this).apply {
            text = "Atur Kontrol"
            setOnClickListener {
                startActivity(Intent(this@LauncherActivity, VpadEditorActivity::class.java))
            }
        }
        val logBtn = Button(this).apply {
            text = "Lihat Log"
            setOnClickListener {
                startActivity(Intent(this@LauncherActivity, LogViewerActivity::class.java))
            }
        }
        row1.addView(playBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(folderBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(controlsBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row1.addView(logBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 16, 0, 0)
        }
        permBtn = Button(this).apply {
            text = "Berikan Izin Penyimpanan"
            setOnClickListener { requestStoragePermission() }
        }
        val exportSaveBtn = Button(this).apply {
            text = "Ekspor Save"
            setOnClickListener { exportSaves() }
        }
        val importSaveBtn = Button(this).apply {
            text = "Impor Save"
            setOnClickListener { importSaves() }
        }
        row2.addView(permBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(exportSaveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row2.addView(importSaveBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row2)

        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    private fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val r = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
            val w = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            r == PackageManager.PERMISSION_GRANTED && w == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (_: Throwable) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                1001
            )
        }
    }

    private fun getSavedDataDir(): String? =
        getSharedPreferences(prefsName, MODE_PRIVATE).getString(keyDataDir, null)

    private fun saveDataDir(path: String) {
        getSharedPreferences(prefsName, MODE_PRIVATE).edit().putString(keyDataDir, path).apply()
        SaModernApp.log("Launcher saved data dir: $path")
    }

    private fun refreshState() {
        val granted = hasStoragePermission()
        if (granted) {
            permStatus.setTextColor(Color.parseColor("#66BB6A"))
            permStatus.text = "Izin penyimpanan: AKTIF"
            permBtn.isEnabled = false
        } else {
            permStatus.setTextColor(Color.parseColor("#FFB74D"))
            permStatus.text = "Izin penyimpanan: BELUM AKTIF (wajib agar fopen/pread bisa baca folder data)"
            permBtn.isEnabled = true
        }

        val saved = getSavedDataDir()
        if (saved.isNullOrBlank()) {
            folderStatus.setTextColor(Color.parseColor("#EF5350"))
            folderStatus.text = "Folder data: belum dipilih"
            playBtn.isEnabled = false
        } else {
            val res = DataValidator.validate(File(saved))
            if (res.isValid) {
                folderStatus.setTextColor(Color.parseColor("#66BB6A"))
                folderStatus.text = "Folder data VALID: $saved"
                playBtn.isEnabled = granted
            } else {
                folderStatus.setTextColor(Color.parseColor("#EF5350"))
                folderStatus.text = "Folder tidak lengkap ($saved) — kurang: ${res.missing.joinToString(", ")}"
                playBtn.isEnabled = false
            }
        }
    }

    private fun openFolderPicker() {
        val intent = Intent(this, FolderPickerActivity::class.java)
        getSavedDataDir()?.let { intent.putExtra(FolderPickerActivity.EXTRA_INITIAL_PATH, it) }
        folderPickerLauncher.launch(intent)
    }

    private fun launchGame() {
        val dataDir = getSavedDataDir() ?: return
        val res = DataValidator.validate(File(dataDir))
        if (!res.isValid) {
            Toast.makeText(this, "Kurang: ${res.missing.joinToString(", ")}", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(this, GameActivity::class.java).apply {
            putExtra(GameActivity.EXTRA_DATA_DIR, dataDir)
        }
        startActivity(intent)
    }

    private fun saveBackupDir(): File =
        File(Environment.getExternalStorageDirectory(), "GTASA-PC/save_backup")

    private fun isSaveOrConfigFile(f: File): Boolean =
        f.isFile && (
            f.name.lowercase().startsWith("gtasasf") && f.name.lowercase().endsWith(".b") ||
                f.name.equals("sa.ini", ignoreCase = true) ||
                f.name.equals("settings.ini", ignoreCase = true)
            )

    private fun exportSaves() {
        if (!hasStoragePermission()) {
            Toast.makeText(this, "Berikan izin penyimpanan dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val userDir = File(getExternalFilesDir(null) ?: filesDir, "user").apply { mkdirs() }
        val dst = saveBackupDir()
        dst.mkdirs()
        var count = 0
        userDir.listFiles()?.filter { isSaveOrConfigFile(it) }?.forEach { src ->
            src.copyTo(File(dst, src.name), overwrite = true)
            count++
        }
        Toast.makeText(this, "Ekspor $count file ke ${dst.absolutePath}", Toast.LENGTH_LONG).show()
    }

    private fun importSaves() {
        if (!hasStoragePermission()) {
            Toast.makeText(this, "Berikan izin penyimpanan dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val srcDir = saveBackupDir()
        if (!srcDir.exists()) {
            Toast.makeText(this, "Folder backup tidak ada: ${srcDir.absolutePath}", Toast.LENGTH_LONG).show()
            return
        }
        val userDir = File(getExternalFilesDir(null) ?: filesDir, "user").apply { mkdirs() }
        userDir.mkdirs()
        var count = 0
        srcDir.listFiles()?.filter { isSaveOrConfigFile(it) }?.forEach { src ->
            src.copyTo(File(userDir, src.name), overwrite = true)
            count++
        }
        Toast.makeText(this, "Impor $count file ke folder aplikasi", Toast.LENGTH_LONG).show()
    }
}
