package org.openwild.app.ui

import android.content.Context

/**
 * A random id the app makes once for itself (not a device ID, no account). The Pl@ntNet relay uses it to
 * rate-limit per install; the photo inbox only ever sees a one-way hash of it (IdSubmission.submitterHash),
 * so a sender's track record can count without knowing who they are.
 */
object InstallId {
    private const val PREFS = "plantnet"
    private const val KEY = "install"
    private val VALID = Regex("[0-9a-f]{32}")

    @Synchronized
    fun get(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY, null)?.takeIf { VALID.matches(it) }?.let { return it }
        val id = java.util.UUID.randomUUID().toString().replace("-", "")
        prefs.edit().putString(KEY, id).apply()
        return id
    }
}
