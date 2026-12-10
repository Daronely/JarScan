package app.jarscan.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.jarscan.R
import app.jarscan.databinding.ActivityCropBinding
import app.jarscan.model.ScanSession
import app.jarscan.ocr.DocumentDetector
import app.jarscan.ocr.ImageFilter
import app.jarscan.ocr.ImagePreprocessor
import app.jarscan.ocr.PerspectiveWarp
import app.jarscan.ocr.Quad
import app.jarscan.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Step between "photo taken" and "OCR": the vision engine proposes the document outline and the
 * user fine-tunes the four corners before the page is flattened.
 */
class CropActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCropBinding

    private var pageIndex = 0
    private var launchReview = false
    private var source: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCropBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        pageIndex = intent.getIntExtra(EXTRA_PAGE_INDEX, 0)
        launchReview = intent.getBooleanExtra(EXTRA_LAUNCH_REVIEW, false)

        val page = ScanSession.pages.getOrNull(pageIndex)
        if (page == null) {
            finish()
            return
        }

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnAuto.setOnClickListener { source?.let(::detect) }
        binding.btnFull.setOnClickListener {
            binding.cropView.setQuad(Quad.full())
            binding.tvHint.setText(R.string.crop_hint)
        }
        binding.btnConfirm.setOnClickListener { confirm() }

        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                ImagePreprocessor.prepare(page.originalPath, page.rotation, ImageFilter.ORIGINAL)
            }
            if (bitmap == null) {
                toast(R.string.error_open_file)
                finish()
                return@launch
            }
            source = bitmap
            binding.cropView.setImage(bitmap)
            detect(bitmap)
        }
    }

    /** Runs the detector on a small copy - the full page would only cost time. */
    private fun detect(bitmap: Bitmap) {
        binding.tvHint.setText(R.string.crop_detecting)
        lifecycleScope.launch {
            val quad = withContext(Dispatchers.Default) {
                val longest = max(bitmap.width, bitmap.height)
                val small = if (longest > DETECTION_SIDE) {
                    val scale = DETECTION_SIDE.toFloat() / longest
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * scale).toInt().coerceAtLeast(16),
                        (bitmap.height * scale).toInt().coerceAtLeast(16),
                        true
                    )
                } else {
                    bitmap
                }
                val pixels = IntArray(small.width * small.height)
                small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
                DocumentDetector.detect(pixels, small.width, small.height)
            }

            if (quad == null) {
                binding.cropView.setQuad(Quad.full(0.06f))
                binding.tvHint.setText(R.string.crop_none)
            } else {
                binding.cropView.setQuad(quad)
                binding.tvHint.setText(R.string.crop_hint)
            }
        }
    }

    private fun confirm() {
        val bitmap = source ?: return
        val quad = binding.cropView.getQuad()
        binding.btnConfirm.isEnabled = false

        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                val warped = PerspectiveWarp.warp(bitmap, quad)
                val target = FileUtils.newPageFile(this@CropActivity)
                target.outputStream().use { stream ->
                    warped.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                }
                warped.recycle()
                target
            }

            ScanSession.applyCrop(pageIndex, file.absolutePath)
            if (launchReview) {
                startActivity(Intent(this@CropActivity, ReviewActivity::class.java))
            }
            finish()
        }
    }

    companion object {
        private const val EXTRA_PAGE_INDEX = "page_index"
        private const val EXTRA_LAUNCH_REVIEW = "launch_review"
        private const val DETECTION_SIDE = 900

        fun intent(context: Context, pageIndex: Int, launchReview: Boolean): Intent =
            Intent(context, CropActivity::class.java)
                .putExtra(EXTRA_PAGE_INDEX, pageIndex)
                .putExtra(EXTRA_LAUNCH_REVIEW, launchReview)
    }
}
