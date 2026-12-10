package app.jarscan.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.jarscan.R
import app.jarscan.data.Scan
import app.jarscan.data.ScanRepository
import app.jarscan.databinding.ActivityResultBinding
import app.jarscan.export.DocxWriter
import app.jarscan.export.TxtWriter
import app.jarscan.util.TextUtils
import java.io.OutputStream

/** Editable OCR output with copy / share / TXT / Word export. */
class ResultActivity : AppCompatActivity() {

    private lateinit var binding: ActivityResultBinding
    private lateinit var repository: ScanRepository

    private var scanId: Long = NO_ID
    private var scan: Scan? = null
    private var savedText: String = ""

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

        binding.btnCopy.setOnClickListener { copyText() }
        binding.btnShare.setOnClickListener { shareText() }
        binding.btnTxt.setOnClickListener { createTxt.launch("${TextUtils.slug(title())}.txt") }
        binding.btnDocx.setOnClickListener { createDocx.launch("${TextUtils.slug(title())}.docx") }
    }

    override fun onStop() {
        super.onStop()
        // Persist edits made in the text box.
        val current = currentText()
        if (scanId != NO_ID && current != savedText) {
            repository.updateText(scanId, current)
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
