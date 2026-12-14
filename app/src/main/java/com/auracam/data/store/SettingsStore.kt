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

    /** Encoded patrol steps (see PatrolStep.encodeAll). */
    var patrolSteps: String
        get() = prefs.getString(KEY_PATROL_STEPS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PATROL_STEPS, value).apply()

    /** Measured turning speed of the camera at the patrol rotation speed, in degrees per second. */
    var degreesPerSecond: Float
        get() = prefs.getFloat(KEY_DPS, DEFAULT_DEGREES_PER_SECOND)
        set(value) = prefs.edit().putFloat(KEY_DPS, value).apply()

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
        const val DEFAULT_DEGREES_PER_SECOND = 10f
        private const val NAME = "aura_settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_HOST = "host"
        private const val KEY_USER = "username"
        private const val KEY_REMEMBER = "remember_password"
        private const val KEY_PASSWORD = "password_encrypted"
        private const val KEY_PATROL_STEPS = "patrol_steps"
        private const val KEY_DPS = "degrees_per_second"

        private fun open(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

        /** Used from attachBaseContext, before the Application-level container exists for this context. */
        fun readLanguage(context: Context): String =
            open(context).getString(KEY_LANGUAGE, DEFAULT_LANGUAGE) ?: DEFAULT_LANGUAGE
    }
}
