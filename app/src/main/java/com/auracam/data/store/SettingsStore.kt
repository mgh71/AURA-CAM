package com.auracam.data.store

import android.content.Context
import android.content.SharedPreferences

/** Small key-value store for the user's choices. The password is stored only if the user opts in, encrypted. */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences = open(context)

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, DEFAULT_LANGUAGE) ?: DEFAULT_LANGUAGE
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value).apply()

    var host: String
        get() = prefs.getString(KEY_HOST, "") ?: ""
        set(value) = prefs.edit().putString(KEY_HOST, value).apply()

    var username: String
        get() = prefs.getString(KEY_USER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_USER, value).apply()

    var rememberPassword: Boolean
        get() = prefs.getBoolean(KEY_REMEMBER, false)
        set(value) = prefs.edit().putBoolean(KEY_REMEMBER, value).apply()

    var dwellMinutes: Int
        get() = prefs.getInt(KEY_DWELL, 15)
        set(value) = prefs.edit().putInt(KEY_DWELL, value).apply()

    var patrolPresetTokens: Set<String>
        get() = prefs.getStringSet(KEY_PATROL_TOKENS, emptySet())?.toSet() ?: emptySet()
        set(value) = prefs.edit().putStringSet(KEY_PATROL_TOKENS, value.toSet()).apply()

    fun savedPassword(): String? {
        if (!rememberPassword) return null
        val token = prefs.getString(KEY_PASSWORD, null) ?: return null
        return SecretBox.decrypt(token)
    }

    /** Pass null to forget the stored password. */
    fun savePassword(password: String?) {
        val editor = prefs.edit()
        val encrypted = password?.let { SecretBox.encrypt(it) }
        if (encrypted == null) editor.remove(KEY_PASSWORD) else editor.putString(KEY_PASSWORD, encrypted)
        editor.apply()
    }

    fun forgetCredentials() {
        prefs.edit().remove(KEY_PASSWORD).putBoolean(KEY_REMEMBER, false).apply()
    }

    companion object {
        const val DEFAULT_LANGUAGE = "fa"
        private const val NAME = "aura_settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_HOST = "host"
        private const val KEY_USER = "username"
        private const val KEY_REMEMBER = "remember_password"
        private const val KEY_PASSWORD = "password_encrypted"
        private const val KEY_DWELL = "dwell_minutes"
        private const val KEY_PATROL_TOKENS = "patrol_preset_tokens"

        private fun open(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

        /** Used from attachBaseContext, before the Application-level container exists for this context. */
        fun readLanguage(context: Context): String =
            open(context).getString(KEY_LANGUAGE, DEFAULT_LANGUAGE) ?: DEFAULT_LANGUAGE
    }
}
