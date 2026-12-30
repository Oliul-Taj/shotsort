package com.sorteragent.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.sorteragent.app.data.Prefs

/** Applies the saved theme choice (system / light / dark) before any screen is drawn. */
class ShotSortApp : Application() {
    override fun onCreate() {
        super.onCreate()
        applyTheme(Prefs(this).themeMode)
    }

    companion object {
        fun applyTheme(mode: String) = AppCompatDelegate.setDefaultNightMode(when (mode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })
    }
}
