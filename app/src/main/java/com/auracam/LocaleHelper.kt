package com.auracam

import android.content.Context
import android.content.res.Configuration
import com.auracam.data.store.SettingsStore
import java.util.Locale

/**
 * In-app Persian/English switch without extra libraries: the Activity/Service base context is
 * wrapped with the chosen locale (which also sets RTL for Persian), and the Activity is recreated
 * after a change.
 */
object LocaleHelper {
    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(SettingsStore.readLanguage(base))
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}
