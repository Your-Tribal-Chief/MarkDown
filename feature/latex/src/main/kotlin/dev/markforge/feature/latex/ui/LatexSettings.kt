package dev.markforge.feature.latex.ui

import android.content.Context

/** LaTeX studio preferences. */
object LatexSettings {
    private const val PREFS = "latex_settings"
    private const val AUTO_DOWNLOAD = "auto_download_packages"

    /** Download missing TeX packages from TeX Live while compiling (on by default). */
    fun autoDownload(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(AUTO_DOWNLOAD, true)

    fun setAutoDownload(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(AUTO_DOWNLOAD, on).apply()
    }
}
