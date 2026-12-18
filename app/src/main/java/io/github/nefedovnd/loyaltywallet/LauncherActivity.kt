package io.github.nefedovnd.loyaltywallet

import android.app.Activity
import android.content.Intent
import android.os.Bundle

internal const val RefreshTaskIcon = "io.github.nefedovnd.loyaltywallet.REFRESH_TASK_ICON"

class LauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The visible wallet activity stays enabled when its launcher aliases change.
        val destination = Intent(intent).setClass(this, WalletActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(destination)
        finish()
    }
}
