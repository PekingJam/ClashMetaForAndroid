package com.github.kr328.clash.design.store

import android.content.Context

class PrivilegeStore(context: Context) {
    private val prefs =
        context.applicationContext.getSharedPreferences("privilege_settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var packages: Set<String>
        get() = prefs.getStringSet(KEY_PACKAGES, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_PACKAGES, value).apply()

    var interfaceRenameEnabled: Boolean
        get() = prefs.getBoolean(KEY_RENAME, false)
        set(value) = prefs.edit().putBoolean(KEY_RENAME, value).apply()

    var interfacePrefix: String
        get() = prefs.getString(KEY_PREFIX, "en") ?: "en"
        set(value) = prefs.edit().putString(KEY_PREFIX, value).apply()

    private companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_PACKAGES = "packages"
        private const val KEY_RENAME = "interface_rename"
        private const val KEY_PREFIX = "interface_prefix"
    }
}
