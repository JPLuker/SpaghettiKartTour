package com.izzy.kart

import android.content.SharedPreferences

/** StartupPrompts' memory: two flags and a version number in the app's own prefs. */
internal class PrefsPromptStore(private val prefs: SharedPreferences) : StartupPrompts.Store {
    override fun getBoolean(key: String) = prefs.getBoolean(key, false)
    override fun putBoolean(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    override fun getLong(key: String) = prefs.getLong(key, 0L)
    override fun putLong(key: String, value: Long) { prefs.edit().putLong(key, value).apply() }
}
