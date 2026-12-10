package app.jarscan.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.jarscan.R
import app.jarscan.data.Prefs
import app.jarscan.databinding.ActivityLanguagesBinding
import app.jarscan.ocr.LanguagePackManager
import app.jarscan.ocr.OcrLanguage
import kotlinx.coroutines.launch

/** Language selection plus one-tap downloading of extra Tesseract packs. */
class LanguagesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLanguagesBinding
    private lateinit var prefs: Prefs
    private lateinit var packs: LanguagePackManager
    private lateinit var adapter: LanguageAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLanguagesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        prefs = Prefs(this)
        packs = LanguagePackManager(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = LanguageAdapter(
            onToggle = ::onToggle,
            onDownload = ::onDownload,
            onDelete = ::onDelete
        )
        binding.rvLanguages.adapter = adapter
        refresh()
    }

    private fun refresh() {
        adapter.update(
            selected = prefs.languages.map { it.code }.toSet(),
            installed = packs.installedLanguages().map { it.code }.toSet()
        )
    }

    private fun onToggle(language: OcrLanguage, checked: Boolean) {
        val current = prefs.languages.toMutableList()
        if (checked) {
            if (language !in current) current += language
        } else {
            if (current.size <= 1) {
                toast(R.string.at_least_one_language)
                refresh()
                return
            }
            current -= language
        }
        prefs.languages = current
        refresh()
    }

    private fun onDownload(language: OcrLanguage) {
        lifecycleScope.launch {
            adapter.setProgress(language, 0)
            val result = packs.download(language) { percent ->
                runOnUiThread { adapter.setProgress(language, percent) }
            }
            adapter.setProgress(language, null)
            if (result.isFailure) {
                longToast(R.string.download_failed)
            } else {
                // Downloaded packs are useful right away, but do not silently change the selection.
                refresh()
            }
        }
    }

    private fun onDelete(language: OcrLanguage) {
        if (packs.delete(language)) {
            val remaining = prefs.languages.filterNot { it == language }
            if (remaining.isNotEmpty()) prefs.languages = remaining
            toast(R.string.delete_pack)
        }
        refresh()
    }
}
