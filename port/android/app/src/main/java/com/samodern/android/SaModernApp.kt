package com.samodern.android

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SaModernApp : Application() {
    override fun onCreate() {
        super.onCreate()
        logFile = resolveLogFile(this)
        log("===== APP START =====")
        log("Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        log("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        log("Log file: ${logFile.absolutePath}")

        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            log("FATAL EXCEPTION on thread '${thread.name}':\n$sw")
            prevHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        lateinit var logFile: File
            private set

        private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

        fun resolveLogFile(context: Context): File {
            val publicDir = File(Environment.getExternalStorageDirectory(), "GTASA-PC")
            try {
                if (publicDir.exists() || publicDir.mkdirs()) {
                    val probe = File(publicDir, ".write_test")
                    probe.writeText("ok")
                    probe.delete()
                    return File(publicDir, "sa_modern_log.txt")
                }
            } catch (_: Throwable) {
                // Fallback bila izin penyimpanan publik belum diberikan
            }
            val appDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "GTASA-PC")
            appDir.mkdirs()
            return File(appDir, "sa_modern_log.txt")
        }

        @Synchronized
        fun log(msg: String) {
            if (!::logFile.isInitialized) return
            try {
                FileWriter(logFile, true).use { fw ->
                    fw.write("[${fmt.format(Date())}] $msg\n")
                }
            } catch (_: Throwable) {
            }
        }
    }
}
