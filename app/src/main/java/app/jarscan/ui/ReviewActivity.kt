package app.jarscan.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import app.jarscan.R
import app.jarscan.data.Prefs
import app.jarscan.data.Scan
import app.jarscan.data.ScanRepository
import app.jarscan.databinding.ActivityReviewBinding
import app.jarscan.model.ScanSession
import app.jarscan.ocr.EngineMode
import app.jarscan.ocr.ImagePreprocessor
import app.jarscan.ocr.MissingLanguagePackException
import app.jarscan.ocr.OcrCoordinator
import app.jarscan.util.FileUtils
import app.jarscan.util.TextUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Page queue: crop, rotate, filter, then run OCR over everything. */
class ReviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReviewBinding
    private lateinit var prefs: Prefs
    private lateinit var repository: ScanRepository
    private lateinit var coordinator: OcrCoordinator
    private lateinit var adapter: PageAdapter

    private var selected = 0
    private var previewJob: Job? = null

    private val pickMore =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) importUris(uris)
        }

    private val captureMore =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            refreshPages()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ScanSession.pages.isEmpty()) {
            finish()
            return
        }

        binding = ActivityReviewBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        prefs = Prefs(this)
        repository = ScanRepository(this)
        coordinator = OcrCoordinator(this)

        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = PageAdapter { index ->
            selected = index
            adapter.setSelected(index)
            showPreview()
        }
        binding.rvPages.adapter = adapter

        binding.btnRotateLeft.setOnClickListener { rotate(-90) }
        binding.btnRotateRight.setOnClickListener { rotate(90) }
        binding.btnFilter.setOnClickListener { cycleFilter() }
        binding.btnCrop.setOnClickListener { cropPage() }
        binding.btnDelete.setOnClickListener { deletePage() }
        binding.btnAdd.setOnClickListener { showAddDialog() }
        binding.chipLangs.setOnClickListener {
            startActivity(Intent(this, LanguagesActivity::class.java))
        }
        binding.chipEngine.setOnClickListener { showEngineDialog() }
        binding.btnRunOcr.setOnClickListener { runOcr() }

        refreshPages()
    }

    override fun onResume() {
        super.onResume()
        if (ScanSession.pages.isEmpty()) {
            finish()
            return
        }
        // Coming back from the crop or camera screen: pages may have changed.
        refreshPages()
    }

    override fun onDestroy() {
        super.onDestroy()
        // onCreate can bail out before the coordinator exists (empty session).
        if (::coordinator.isInitialized) coordinator.close()
    }

    private fun refreshPages() {
        if (ScanSession.pages.isEmpty()) {
            finish()
            return
        }
        selected = selected.coerceIn(0, ScanSession.pages.lastIndex)
        adapter.notifyDataSetChanged()
        adapter.setSelected(selected)
        showPreview()
        updateChips()
    }

    private fun updateChips() {
        val languages = prefs.languages
        binding.chipLangs.text = languages.joinToString(" + ") { getString(it.displayName) }
        val mode = prefs.engineMode
        val effective = coordinator.effectiveEngine(languages, mode)
        binding.chipEngine.text = getString(
            when (effective) {
                EngineMode.MLKIT -> R.string.engine_mlkit
                EngineMode.TESSERACT -> R.string.engine_tesseract
                EngineMode.AUTO -> R.string.engine_auto
            }
        )
    }

    private fun showPreview() {
        val page = ScanSession.pages.getOrNull(selected) ?: return
        previewJob?.cancel()
        previewJob = lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                ImagePreprocessor.prepare(page.imagePath, page.rotation, page.filter)
            }
            if (bitmap != null) {
                binding.ivPreview.setImageBitmap(bitmap)
                binding.tvFilter.text = getString(page.filter.label)
            } else {
                toast(R.string.error_open_file)
            }
        }
    }

    private fun rotate(degrees: Int) {
        val page = ScanSession.pages.getOrNull(selected) ?: return
        page.rotation = ((page.rotation + degrees) % 360 + 360) % 360
        showPreview()
    }

    private fun cycleFilter() {
        val page = ScanSession.pages.getOrNull(selected) ?: return
        page.filter = page.filter.next()
        showPreview()
    }

    private fun cropPage() {
        if (ScanSession.pages.isEmpty()) return
        startActivity(CropActivity.intent(this, selected, launchReview = false))
    }

    private fun deletePage() {
        if (ScanSession.pages.isEmpty()) return
        ScanSession.removePage(selected)
        selected = selected.coerceAtMost(ScanSession.pages.lastIndex.coerceAtLeast(0))
        refreshPages()
    }

    private fun showAddDialog() {
        MaterialAlertDialogBuilder(this)
            .setItems(
                arrayOf(getString(R.string.action_camera), getString(R.string.action_file))
            ) { _, which ->
                if (which == 0) {
                    captureMore.launch(
                        Intent(this, CameraActivity::class.java)
                            .putExtra(CameraActivity.EXTRA_LAUNCH_REVIEW, false)
                    )
                } else {
                    pickMore.launch(arrayOf("image/*"))
                }
            }
            .show()
    }

    private fun showEngineDialog() {
        val labels = arrayOf(
            getString(R.string.engine_auto),
            getString(R.string.engine_mlkit),
            getString(R.string.engine_tesseract)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.engine)
            .setSingleChoiceItems(labels, prefs.engineMode.ordinal) { dialog, which ->
                prefs.engineMode = EngineMode.entries[which]
                updateChips()
                dialog.dismiss()
            }
            .show()
    }

    private fun importUris(uris: List<Uri>) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching {
                        FileUtils.copyToPages(this@ReviewActivity, uri)
                            ?.let { ScanSession.addPage(it.absolutePath) }
                    }
                }
            }
            refreshPages()
        }
    }

    private fun runOcr() {
        if (ScanSession.pages.isEmpty()) {
            toast(R.string.no_pages)
            return
        }

        val languages = prefs.languages
        val mode = prefs.engineMode
        binding.progressOverlay.isVisible = true
        binding.btnRunOcr.isEnabled = false

        lifecycleScope.launch {
            val results = mutableListOf<ScanSession.PageResult>()
            var failure: Exception? = null
            try {
                ScanSession.pages.forEachIndexed { index, page ->
                    binding.tvProgress.text = getString(
                        R.string.processing_page,
                        index + 1,
                        ScanSession.pages.size
                    )
                    val recognized = coordinator.recognizePage(
                        imagePath = page.imagePath,
                        rotation = page.rotation,
                        filter = page.filter,
                        languages = languages,
                        mode = mode,
                        accuracy = prefs.accuracyMode,
                        applyCorrections = prefs.learningEnabled
                    )
                    results += ScanSession.PageResult(
                        text = TextUtils.normalizeOcrText(recognized.text),
                        blocks = recognized.blocks,
                        confidence = recognized.confidence,
                        engineId = recognized.engineId,
                        durationMs = recognized.durationMs,
                        filter = recognized.filter
                    )
                }
            } catch (e: MissingLanguagePackException) {
                failure = e
            } catch (e: Exception) {
                failure = e
            }

            binding.progressOverlay.isVisible = false
            binding.btnRunOcr.isEnabled = true

            val error = failure
            if (error != null) {
                if (error is MissingLanguagePackException) {
                    longToast(R.string.download_failed)
                    startActivity(Intent(this@ReviewActivity, LanguagesActivity::class.java))
                } else {
                    toast(R.string.error_generic)
                }
                return@launch
            }

            ScanSession.results = results
            val scanId = saveScan()
            startActivity(ResultActivity.intent(this@ReviewActivity, scanId))
        }
    }

    /** Every successful OCR run is stored right away, so nothing is lost if the app is killed. */
    private fun saveScan(): Long {
        val title = getString(
            R.string.scan_title_default,
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        )
        val scan = Scan(
            title = title,
            text = ScanSession.joinedText(),
            createdAt = System.currentTimeMillis(),
            languages = prefs.languages.joinToString("+") { it.code },
            engine = ScanSession.engineIds(),
            pageCount = ScanSession.pages.size,
            confidence = ScanSession.averageConfidence(),
            durationMs = ScanSession.totalDurationMs()
        )
        return repository.insert(scan)
    }
}
