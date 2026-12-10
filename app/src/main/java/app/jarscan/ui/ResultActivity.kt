package app.jarscan.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import app.jarscan.R
import app.jarscan.data.CorrectionRepository
import app.jarscan.data.Prefs
import app.jarscan.data.Scan
import app.jarscan.data.ScanRepository
import app.jarscan.databinding.ActivityResultBinding
import app.jarscan.export.DocxWriter
import app.jarscan.export.TxtWriter
import app.jarscan.model.ScanSession
import app.jarscan.ocr.ImagePreprocessor
import app.jarscan.ocr.OcrBlock
import app.jarscan.ocr.OcrLanguage
import app.jarscan.util.TextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

/** Editable OCR output with copy / share / TXT / Word export and an overlay mode. */
class ResultActivity : AppCompatActivity() {

    private lateinit var binding: ActivityResultBinding
    private lateinit var repository: ScanRepository

    private var scanId: Long = NO_ID
    private var scan: Scan? = null
    private var savedText: String = ""
    private var pageIndex = 0

    private val createTxt =
        registerForActivityResult(ActivityResultContracts.CreateDocument(MIME_TXT)) { uri ->
            uri?.let { writeTo(it) { out -> TxtWriter.write(currentText(), out) } }
        }

    private val createDocx =
        registerForActivityResult(ActivityResultContracts.CreateDocument(MIME_DOCX)) { uri ->
            uri?.let { writeTo(it) { out -> DocxWriter.write(currentText(), out, title()) } }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityResultBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        repository = ScanRepository(this)
        scanId = intent.getLongExtra(EXTRA_SCAN_ID, NO_ID)
        scan = if (scanId == NO_ID) null else repository.byId(scanId)

        binding.toolbar.setNavigationOnClickListener { finish() }

        val loaded = scan
        if (loaded == null) {
            toast(R.string.error_generic)
            finish()
            return
        }

        savedText = loaded.text
        binding.etText.setText(loaded.text)
        if (loaded.text.isBlank()) longToast(R.string.no_text)
        binding.tvMeta.text = getString(
            R.string.meta_line,
            loaded.engine,
            loaded.durationMs,
            loaded.confidence?.let { "$it%" } ?: getString(R.string.confidence_na)
        )
        updateStats(loaded.text)

        binding.etText.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                updateStats(s?.toString().orEmpty())
            }
        })

        setUpOverlay()

        binding.btnCopy.setOnClickListener { copyText() }
        binding.btnShare.setOnClickListener { shareText() }
        binding.btnTxt.setOnClickListener { createTxt.launch("${TextUtils.slug(title())}.txt") }
        binding.btnDocx.setOnClickListener { createDocx.launch("${TextUtils.slug(title())}.docx") }
    }

    /** Overlay mode needs the page images of the session that produced this scan. */
    private fun setUpOverlay() {
        val available = ScanSession.hasOverlayData()
        binding.toggleMode.isVisible = available
        if (!available) {
            binding.overlayGroup.isVisible = false
            binding.textGroup.isVisible = true
            return
        }

        binding.btnModeText.isChecked = true
        binding.toggleMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            showOverlay(checkedId == R.id.btnModeOverlay)
        }

        binding.overlayView.onBlockLongPressed = { block -> copyBlock(block) }
        binding.btnPrev.setOnClickListener {
            if (pageIndex > 0) {
                pageIndex--
                loadOverlayPage()
            }
        }
        binding.btnNext.setOnClickListener {
            if (pageIndex < ScanSession.pages.lastIndex) {
                pageIndex++
                loadOverlayPage()
            }
        }
    }

    private fun showOverlay(overlay: Boolean) {
        binding.textGroup.isVisible = !overlay
        binding.overlayGroup.isVisible = overlay
        if (overlay) loadOverlayPage()
    }

    private fun loadOverlayPage() {
        val page = ScanSession.pages.getOrNull(pageIndex) ?: return
        val result = ScanSession.results.getOrNull(pageIndex) ?: return

        lifecycleScope.launch {
            // Use the filter the page was actually read with, so the boxes line up exactly.
            val bitmap = withContext(Dispatchers.IO) {
                ImagePreprocessor.prepare(page.imagePath, page.rotation, result.filter)
            }
            if (bitmap == null) {
                toast(R.string.overlay_unavailable)
                binding.btnModeText.isChecked = true
                showOverlay(false)
                return@launch
            }
            binding.overlayView.setImage(bitmap)
            binding.overlayView.setBlocks(result.blocks)
            binding.tvPage.text = getString(R.string.page_of, pageIndex + 1, ScanSession.pages.size)
            binding.btnPrev.isEnabled = pageIndex > 0
            binding.btnNext.isEnabled = pageIndex < ScanSession.pages.lastIndex
        }
    }

    private fun copyBlock(block: OcrBlock) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), block.text))
        val preview = block.text.replace('\n', ' ').take(40)
        toast(getString(R.string.overlay_copied, preview))
    }

    override fun onStop() {
        super.onStop()
        // Persist edits made in the text box, and learn from them.
        val current = currentText()
        if (scanId != NO_ID && current != savedText) {
            repository.updateText(scanId, current)
            val prefs = Prefs(this)
            if (prefs.learningEnabled) {
                val languageKey = scan?.languages.orEmpty().ifEmpty { OcrLanguage.ENG.code }
                lifecycleScope.launch(Dispatchers.IO) {
                    CorrectionRepository(this@ResultActivity).learn(languageKey, savedText, current)
                }
            }
            savedText = current
        }
    }

    private fun title(): String = scan?.title ?: getString(R.string.app_name)

    private fun currentText(): String = binding.etText.text?.toString().orEmpty()

    private fun updateStats(text: String) {
        val stats = TextUtils.stats(text)
        binding.tvStats.text = getString(R.string.stats, stats.chars, stats.words, stats.lines)
    }

    private fun copyText() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), currentText()))
        toast(R.string.copied)
    }

    private fun shareText() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, currentText())
            putExtra(Intent.EXTRA_SUBJECT, title())
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_chooser)))
    }

    private fun writeTo(uri: Uri, writer: (OutputStream) -> Unit) {
        val ok = runCatching {
            contentResolver.openOutputStream(uri)?.use(writer) ?: error("no output stream")
        }.isSuccess
        toast(if (ok) R.string.saved else R.string.save_failed)
    }

    companion object {
        private const val EXTRA_SCAN_ID = "scan_id"
        private const val NO_ID = -1L
        private const val MIME_TXT = "text/plain"
        private const val MIME_DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

        fun intent(context: Context, scanId: Long): Intent =
            Intent(context, ResultActivity::class.java).putExtra(EXTRA_SCAN_ID, scanId)
    }
}
