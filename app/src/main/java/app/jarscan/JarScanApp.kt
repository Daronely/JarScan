package app.jarscan

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import app.jarscan.data.Prefs
import app.jarscan.ocr.LanguagePackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class JarScanApp : Application() {

    override fun onCreate() {
        super.onCreate()

        val prefs = Prefs(this)
        AppCompatDelegate.setDefaultNightMode(prefs.themeMode)
        AppCompatDelegate.setApplicationLocales(
            if (prefs.uiLanguage.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(prefs.uiLanguage)
            }
        )

        // Tesseract cannot read traineddata from inside the APK, so unpack the bundled packs once.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            LanguagePackManager(this@JarScanApp).ensureBundled()
        }
    }
}
