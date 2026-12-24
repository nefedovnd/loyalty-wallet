package io.github.nefedovnd.loyaltywallet

import android.app.Application
import android.content.res.Configuration

class WalletApplication : Application() {
    private var systemIsDark = false
    internal var taskHandoff: WalletTaskHandoff? = null

    internal fun takeTaskHandoff(token: String?): WalletTaskHandoff? {
        val handoff = taskHandoff?.takeIf { it.token == token }
        if (handoff != null) taskHandoff = null
        return handoff
    }

    override fun onCreate() {
        super.onCreate()
        systemIsDark = resources.configuration.isNightMode
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val dark = newConfig.isNightMode
        if (systemIsDark == dark) return
        systemIsDark = dark
        val preferences = getSharedPreferences(WalletPreferencesFile, MODE_PRIVATE)
        if (preferences.readThemeMode() == ThemeMode.SYSTEM) {
            updateLauncherIcon(LauncherIcon.forTheme(preferences.readThemePalette(), dark))
        }
    }
}
