package com.anygallery

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

/** Runs once when the app process starts: loads the owner's theme choice before any screen is drawn. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val p = Prefs(this)
        C.apply(p)
        AppCompatDelegate.setDefaultNightMode(if (C.light) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES)
    }
}
