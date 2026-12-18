package io.github.nefedovnd.loyaltywallet

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.core.graphics.drawable.toBitmap

internal enum class LauncherIcon(
    private val alias: String,
    val palette: ThemePalette,
    val dark: Boolean,
    val resource: Int,
    val background: Int,
) {
    PURPLE_LIGHT("MainActivity", ThemePalette.PURPLE, false, R.drawable.ic_wallet, 0xFF4A347F.toInt()),
    PURPLE_DARK("PurpleDarkLauncher", ThemePalette.PURPLE, true, R.drawable.ic_wallet_purple_dark, 0xFF261A3B.toInt()),
    BLUE_LIGHT("BlueLightLauncher", ThemePalette.BLUE, false, R.drawable.ic_wallet_blue_light, 0xFF0B57D0.toInt()),
    BLUE_DARK("BlueDarkLauncher", ThemePalette.BLUE, true, R.drawable.ic_wallet_blue_dark, 0xFF182B47.toInt());

    fun component(context: Context) = ComponentName(context.packageName, "${context.packageName}.$alias")

    companion object {
        fun forTheme(palette: ThemePalette, dark: Boolean) = entries.first { it.palette == palette && it.dark == dark }
    }
}

internal val Configuration.isNightMode: Boolean
    get() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

internal fun Context.updateLauncherIcon(selected: LauncherIcon): Boolean {
    val manager = packageManager
    // Enable the replacement before disabling the previous entry on older Android versions.
    val changes = (listOf(selected) + LauncherIcon.entries.filter { it != selected }).mapNotNull { icon ->
        val component = icon.component(this)
        val enabled = when (manager.getComponentEnabledSetting(component)) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == LauncherIcon.PURPLE_LIGHT
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }
        val shouldEnable = icon == selected
        if (enabled == shouldEnable) return@mapNotNull null
        component to if (shouldEnable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }
    if (changes.isEmpty()) return false

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        manager.setComponentEnabledSettings(changes.map { (component, state) ->
            PackageManager.ComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        })
    } else {
        for ((component, state) in changes) {
            manager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        }
    }
    return true
}

@Suppress("DEPRECATION")
internal fun Activity.updateTaskIcon(icon: LauncherIcon) {
    val drawable = getDrawable(icon.resource) ?: return
    val size = getSystemService(ActivityManager::class.java).launcherLargeIconSize
    val bitmap = drawable.toBitmap(size, size)
    // A bitmap also works with Recents implementations that ignore drawable resource IDs.
    setTaskDescription(ActivityManager.TaskDescription(applicationInfo.loadLabel(packageManager).toString(), bitmap, icon.background))
}
