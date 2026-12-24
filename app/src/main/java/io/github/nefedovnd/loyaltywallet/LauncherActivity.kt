package io.github.nefedovnd.loyaltywallet

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle

class WalletActivity : LauncherActivity()

open class LauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences(WalletPreferencesFile, MODE_PRIVATE)
        val dark = preferences.readThemeMode().usesDarkColors(resources.configuration.isNightMode)
        val icon = LauncherIcon.forTheme(preferences.readThemePalette(), dark)
        val activeWallet = getSystemService(ActivityManager::class.java).appTasks.firstNotNullOfOrNull { task ->
            task.taskInfo?.baseActivity?.takeIf { base -> LauncherIcon.entries.any { it.activity.name == base.className } }
        }
        val destination = Intent(intent).setClass(this, icon.activity)
        if (activeWallet != null) destination.component = activeWallet
        val uriFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        destination.flags = (intent.flags and uriFlags) or Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startActivity(destination)
        finish()
    }
}
