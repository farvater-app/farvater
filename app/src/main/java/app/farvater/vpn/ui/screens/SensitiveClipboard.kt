package app.farvater.vpn.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import app.farvater.vpn.R

internal fun Context.copySensitiveText(text: String) {
    val clip = ClipData.newPlainText(getString(R.string.app_name), text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
