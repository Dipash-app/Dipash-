package com.dipash.app.core.data.settings

import android.content.Context
import com.dipash.app.core.design.Accent

/**
 * A tiny copy of the look settings (theme, accent, Journal and its colours) in SharedPreferences, read synchronously
 * when the app opens, so the first frame already has the user's look. Settings themselves stay in DataStore, which
 * answers a moment later; before this, a Journal user saw the classic Home and theme first, then the switch.
 *
 * To mirror another look setting, add one line to [FIELDS]: how to write it out and how to read it back.
 */
object LookMirror {
    private const val PREFS = "dipash_look"

    private class Field(val key: String, val write: (AppSettings) -> String, val read: (AppSettings, String) -> AppSettings)

    private val FIELDS = listOf(
        Field("theme", { it.themeMode.name }) { s, v -> s.copy(themeMode = ThemeMode.parse(v)) },
        Field("accent", { it.accent.name }) { s, v -> s.copy(accent = Accent.parse(v)) },
        Field("journal", { it.journal.toString() }) { s, v -> s.copy(journal = v == "true") },
        Field("journalPalette", { it.journalPalette.name }) { s, v -> s.copy(journalPalette = JournalPalette.from(v)) },
        // Mode, the light and dark palettes, as one value (see Look.encode).
        Field("look", { it.look.encode() }) { s, v -> s.copy(look = com.dipash.app.core.design.Look.decode(v) ?: s.look) },
    )

    /** The look keys and values of [s]. */
    fun snapshot(s: AppSettings): Map<String, String> = FIELDS.associate { it.key to it.write(s) }

    /** [base] with the mirrored look values applied (unknown or missing keys leave the default). */
    fun apply(base: AppSettings, values: Map<String, String?>): AppSettings =
        FIELDS.fold(base) { s, f -> values[f.key]?.let { f.read(s, it) } ?: s }

    /** Settings for the first frame: defaults with the last known look. */
    fun initial(context: Context): AppSettings = runCatching {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        apply(AppSettings(), FIELDS.associate { it.key to prefs.getString(it.key, null) })
    }.getOrDefault(AppSettings())

    /**
     * Like [initial], but null when nothing has been copied yet: the first start of a new install (or after Clear
     * data, or an update from before this copy existed). Then the first frame waits for the settings themselves, which
     * answer the new-install question first (see [FirstStart]), so a new phone never sees the classic look flash.
     */
    fun initialOrNull(context: Context): AppSettings? = runCatching {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val values = FIELDS.associate { it.key to prefs.getString(it.key, null) }
        if (values.values.all { it == null }) null else apply(AppSettings(), values)
    }.getOrDefault(AppSettings())

    /** Whether any look value has been copied on this device (a sign of an earlier start; see [FirstStart]). */
    fun hasAny(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).let { prefs -> FIELDS.any { prefs.getString(it.key, null) != null } }

    /** Keeps the copy up to date; writes only when a look value changed. */
    fun remember(context: Context, s: AppSettings) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = snapshot(s)
        if (now.all { (k, v) -> prefs.getString(k, null) == v }) return
        prefs.edit().apply { now.forEach { (k, v) -> putString(k, v) } }.apply()
    }
}
