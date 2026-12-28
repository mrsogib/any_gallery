package com.anygallery

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import java.io.File

/** Runs once when the app process starts: loads the owner's theme choice before any screen is drawn. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // What: catch any crash. How: open CrashActivity with the error text, then end this process.
        // Why: without this the app just closes and nobody knows the reason.
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            val mark = File(filesDir, "last_crash")
            if (System.currentTimeMillis() - mark.lastModified() > 5000) {   // never loop on repeated crashes
                mark.writeText("")
                val log = "Android ${Build.VERSION.RELEASE}\n" + Log.getStackTraceString(e).take(8000)
                startActivity(Intent(this, CrashActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("log", log))
            }
            Process.killProcess(Process.myPid())
        }
        val p = Prefs(this)
        C.apply(p)
        AppCompatDelegate.setDefaultNightMode(if (C.light) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES)
    }
}
