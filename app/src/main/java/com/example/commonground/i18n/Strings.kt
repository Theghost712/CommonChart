package com.example.commonground.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import java.util.Locale

/**
 * The app's language. The user picks it on their profile; it is saved on the phone so every
 * screen uses the same language at launch, and the activity is recreated when it changes.
 *
 * Only languages with a full translation are listed in [SUPPORTED]. Any other code falls back
 * to English for the whole app, so one screen is never half in one language and half in another.
 */
object Strings {

    const val ENGLISH = "en"
    const val SWAHILI = "sw"
    val SUPPORTED = listOf(ENGLISH, SWAHILI)

    private const val PREFS = "app_prefs"
    private const val KEY = "language"

    @Volatile
    private var localized: Context? = null

    /** The saved language code, or English if none is saved or it isn't supported. */
    fun current(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        if (saved != null) return saved.takeIf { it in SUPPORTED } ?: ENGLISH
        // First launch, nothing chosen yet: follow the phone's language when we fully support it.
        val device = Resources.getSystem().configuration.locales[0].language
        return if (device in SUPPORTED) device else ENGLISH
    }

    /** Returns the saved language, or null when nothing is saved yet. */
    fun saved(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    /** Saves [code] as the app's language. Call [MainActivity] recreate afterwards to apply it. */
    fun save(context: Context, code: String) {
        val value = code.takeIf { it in SUPPORTED } ?: ENGLISH
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, value).apply()
    }

    /** Wraps a base context so its resources use the saved language. */
    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag(current(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    /** Called by the activity with its wrapped context, so code outside composables can translate. */
    fun init(context: Context) {
        localized = context
    }

    /** Text for [id] in the chosen language. Use this everywhere the app shows text. */
    fun t(@StringRes id: Int, vararg args: Any): String {
        val context = localized ?: error("Strings.init was not called")
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }
}
