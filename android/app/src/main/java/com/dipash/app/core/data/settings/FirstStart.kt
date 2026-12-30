package com.dipash.app.core.data.settings

import android.content.Context
import android.content.res.Configuration

/**
 * Cinema Journal on for new installs (phones and tablets; owner: "Build with the magazine look on for new installs").
 *
 * Decided once, by [SettingsRepository] in its first settings read (off the main thread, before the first value is
 * handed to the screen), and stored: on a new install the Journal key is written as on, and a "decided" marker is
 * written on every device, so the question is never asked again. Anyone updating keeps what they see today: an
 * updater has a settings file or the look copy ([LookMirror], written on every start since 2.13.x), and an older
 * updater who never changed a setting has been updated since install and has the library database. Clear data counts
 * as a new install (nothing is left); a reinstall that Android's Auto Backup restored has the old settings back, so
 * the restored choice wins. TVs are left as they are (the classic look unless the user turned the Journal on).
 * Tablets get the key too, but MainActivity draws the Journal only below 600 dp smallest width, as before (a folded
 * foldable shows it; a tablet stays classic).
 */
class FirstStart(
    val isTv: () -> Boolean,
    /** Signs of an earlier install on this device besides the settings store (see [of]). */
    val usedBefore: () -> Boolean,
) {
    /**
     * Asked only when the settings store is empty and undecided: the Journal value to write, true on a new install
     * (phones and tablets), or null to write none (an earlier install, or a TV).
     */
    fun journalIfNewInstall(): Boolean? = if (usedBefore() || isTv()) null else true

    companion object {
        /** The device's own answers: the TV checks MainActivity and WatchNext use, the look copy, the install times, the library. */
        fun of(context: Context): FirstStart {
            val app = context.applicationContext
            return FirstStart(
                isTv = {
                    (app.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
                        com.dipash.app.core.tv.WatchNext.isTv(app)
                },
                usedBefore = { LookMirror.hasAny(app) || (updatedSinceInstall(app) && app.getDatabasePath("dipash.db").exists()) },
            )
        }

        /** True once the app has been updated since it was first installed (a fresh install has both times equal). */
        private fun updatedSinceInstall(context: Context): Boolean = runCatching {
            val p = context.packageManager.getPackageInfo(context.packageName, 0)
            p.firstInstallTime != p.lastUpdateTime
        }.getOrDefault(true)
    }
}
