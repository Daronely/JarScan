package app.jarscan.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import app.jarscan.BuildConfig
import app.jarscan.R
import app.jarscan.data.AdaptiveStore
import app.jarscan.data.CorrectionRepository
import app.jarscan.data.Prefs
import app.jarscan.data.ScanRepository
import app.jarscan.databinding.ActivitySettingsBinding
import app.jarscan.ocr.AccuracyMode
import app.jarscan.ocr.EngineMode
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: Prefs
    private lateinit var repository: ScanRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        prefs = Prefs(this)
        repository = ScanRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        // Set the initial state before attaching listeners so nothing fires on open.
        when (prefs.themeMode) {
            AppCompatDelegate.MODE_NIGHT_NO -> binding.rbThemeLight.isChecked = true
            AppCompatDelegate.MODE_NIGHT_YES -> binding.rbThemeDark.isChecked = true
            else -> binding.rbThemeSystem.isChecked = true
        }
        when (prefs.uiLanguage) {
            "fa" -> binding.rbLangFa.isChecked = true
            "en" -> binding.rbLangEn.isChecked = true
            else -> binding.rbLangSystem.isChecked = true
        }
        when (prefs.engineMode) {
            EngineMode.MLKIT -> binding.rbEngineMlkit.isChecked = true
            EngineMode.TESSERACT -> binding.rbEngineTesseract.isChecked = true
            EngineMode.AUTO -> binding.rbEngineAuto.isChecked = true
        }
        when (prefs.accuracyMode) {
            AccuracyMode.FAST -> binding.rbAccuracyFast.isChecked = true
            AccuracyMode.ACCURATE -> binding.rbAccuracyAccurate.isChecked = true
        }
        binding.switchLearning.isChecked = prefs.learningEnabled

        binding.rgTheme.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.rbThemeLight -> AppCompatDelegate.MODE_NIGHT_NO
                R.id.rbThemeDark -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            prefs.themeMode = mode
            AppCompatDelegate.setDefaultNightMode(mode)
        }

        binding.rgLang.setOnCheckedChangeListener { _, checkedId ->
            val language = when (checkedId) {
                R.id.rbLangFa -> "fa"
                R.id.rbLangEn -> "en"
                else -> ""
            }
            prefs.uiLanguage = language
            AppCompatDelegate.setApplicationLocales(
                if (language.isEmpty()) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(language)
                }
            )
        }

        binding.rgEngine.setOnCheckedChangeListener { _, checkedId ->
            prefs.engineMode = when (checkedId) {
                R.id.rbEngineMlkit -> EngineMode.MLKIT
                R.id.rbEngineTesseract -> EngineMode.TESSERACT
                else -> EngineMode.AUTO
            }
        }

        binding.btnClearHistory.setOnClickListener { confirmClear() }
        binding.tvVersion.text = getString(R.string.version, BuildConfig.VERSION_NAME)

        binding.rgAccuracy.setOnCheckedChangeListener { _, checkedId ->
            prefs.accuracyMode = if (checkedId == R.id.rbAccuracyFast) {
                AccuracyMode.FAST
            } else {
                AccuracyMode.ACCURATE
            }
        }

        binding.switchLearning.setOnCheckedChangeListener { _, checked ->
            prefs.learningEnabled = checked
        }

        binding.btnClearLearning.setOnClickListener { clearLearning() }
    }

    private fun clearLearning() {
        AdaptiveStore(this).clear()
        lifecycleScope.launch(Dispatchers.IO) {
            CorrectionRepository(this@SettingsActivity).clear()
        }
        toast(R.string.learning_cleared)
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.clear_history_confirm)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                repository.clear()
                toast(R.string.cleared)
            }
            .show()
    }
}
