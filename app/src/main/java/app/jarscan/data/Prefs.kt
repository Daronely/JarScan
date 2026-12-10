package app.jarscan.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import app.jarscan.ocr.AccuracyMode
import app.jarscan.ocr.EngineMode
import app.jarscan.ocr.OcrLanguage
import java.util.Locale

/** Thin SharedPreferences wrapper. Everything the user can tweak lives here. */
class Prefs(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        set(value) = prefs.edit().putInt(KEY_THEME, value).apply()

    /** Empty string means "follow the system locale". */
    var uiLanguage: String
        get() = prefs.getString(KEY_UI_LANGUAGE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_UI_LANGUAGE, value).apply()

    var engineMode: EngineMode
        get() = runCatching {
            EngineMode.valueOf(prefs.getString(KEY_ENGINE, EngineMode.AUTO.name).orEmpty())
        }.getOrDefault(EngineMode.AUTO)
        set(value) = prefs.edit().putString(KEY_ENGINE, value.name).apply()

    /** How many candidates the OCR coordinator may try per page. */
    var accuracyMode: AccuracyMode
        get() = runCatching {
            AccuracyMode.valueOf(prefs.getString(KEY_ACCURACY, AccuracyMode.ACCURATE.name).orEmpty())
        }.getOrDefault(AccuracyMode.ACCURATE)
        set(value) = prefs.edit().putString(KEY_ACCURACY, value.name).apply()

    /** Whether the app may remember winning candidates and the user's word corrections. */
    var learningEnabled: Boolean
        get() = prefs.getBoolean(KEY_LEARNING, true)
        set(value) = prefs.edit().putBoolean(KEY_LEARNING, value).apply()

    var languages: List<OcrLanguage>
        get() {
            val stored = prefs.getStringSet(KEY_LANGUAGES, null)
                ?.mapNotNull(OcrLanguage::fromCode)
                .orEmpty()
            return stored.ifEmpty { defaultLanguages() }
        }
        set(value) {
            val safe = value.ifEmpty { defaultLanguages() }
            prefs.edit().putStringSet(KEY_LANGUAGES, safe.map { it.code }.toSet()).apply()
        }

    /**
     * A Persian or Arabic device gets Persian + English out of the box, everyone else gets English.
     * The user can change this on the languages screen at any time.
     */
    private fun defaultLanguages(): List<OcrLanguage> =
        when (Locale.getDefault().language) {
            "fa", "ar" -> listOf(OcrLanguage.ENG, OcrLanguage.FAS)
            else -> listOf(OcrLanguage.ENG)
        }

    private companion object {
        const val NAME = "jarscan_prefs"
        const val KEY_THEME = "theme_mode"
        const val KEY_UI_LANGUAGE = "ui_language"
        const val KEY_ENGINE = "engine_mode"
        const val KEY_ACCURACY = "accuracy_mode"
        const val KEY_LEARNING = "learning_enabled"
        const val KEY_LANGUAGES = "languages"
    }
}
