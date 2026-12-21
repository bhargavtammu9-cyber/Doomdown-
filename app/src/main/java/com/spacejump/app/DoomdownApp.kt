package com.spacejump.app

import android.app.Application
import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash on the phone, so Settings can show it. Android only says an
 * accessibility service is "Not working"; this tells why. Nothing leaves the phone.
 */
class DoomdownApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                crashFile(this).writeText(
                    "DOOMDOWN ${BuildConfig.VERSION_NAME}, Android ${android.os.Build.VERSION.RELEASE} " +
                        "(${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL})\n$stamp on ${thread.name}\n" +
                        error.stackTraceToString().take(12_000)
                )
            } catch (ignored: Throwable) {
                // Never let saving the report hide the crash itself.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        fun crashFile(context: Context) = File(context.filesDir, "last_crash.txt")
    }
}
