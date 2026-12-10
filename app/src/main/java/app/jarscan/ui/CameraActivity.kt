package app.jarscan.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import app.jarscan.R
import app.jarscan.databinding.ActivityCameraBinding
import app.jarscan.model.ScanSession
import app.jarscan.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Capture screen.
 *
 * One shutter press adds a page and hands it straight to [CropActivity] - the camera does not sit
 * there waiting for another shot. Multi-page scans are built from the review screen instead.
 */
class CameraActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCameraBinding

    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null
    private var flashOn = false
    private var permissionAsked = false
    private var launchReview = true

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                binding.permissionOverlay.isVisible = false
                startCamera()
            } else {
                showPermissionOverlay()
            }
        }

    private val pickImages =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) importUris(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCameraBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        launchReview = intent.getBooleanExtra(EXTRA_LAUNCH_REVIEW, true)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnFlash.setOnClickListener { toggleFlash() }
        binding.btnCapture.setOnClickListener { capture() }
        binding.btnGallery.setOnClickListener { pickImages.launch(arrayOf("image/*")) }
        binding.btnDone.setOnClickListener { finishWithPages() }

        // Tap anywhere on the preview to focus (and meter exposure) on that spot.
        binding.previewView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                focusAt(event.x, event.y)
                true
            } else {
                false
            }
        }

        updateCount()

        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            startCamera()
        } else {
            permissionAsked = true
            requestPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = runCatching { providerFuture.get() }.getOrNull()
            if (provider == null) {
                toast(R.string.camera_error)
                finish()
                return@addListener
            }

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.previewView.surfaceProvider)
            }
            val capture = ImageCapture.Builder()
                // Quality over speed: OCR lives or dies by how clean the page is.
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
            imageCapture = capture

            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture
                )
                // Start locked on the middle of the frame instead of waiting for the first tap.
                binding.previewView.post {
                    focusAt(binding.previewView.width / 2f, binding.previewView.height / 2f)
                }
            } catch (e: Exception) {
                toast(R.string.camera_error)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun focusAt(x: Float, y: Float) {
        val control = camera?.cameraControl ?: return
        val point = runCatching { binding.previewView.meteringPointFactory.createPoint(x, y) }
            .getOrNull() ?: return
        val action = FocusMeteringAction.Builder(point)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        runCatching { control.startFocusAndMetering(action) }
        showFocusRing(x, y)
    }

    private fun showFocusRing(x: Float, y: Float) {
        val ring = binding.focusRing
        ring.translationX = x - ring.width / 2f
        ring.translationY = y - ring.height / 2f
        ring.alpha = 1f
        ring.animate()
            .alpha(0f)
            .setStartDelay(600)
            .setDuration(400)
            .start()
    }

    private fun capture() {
        val capture = imageCapture ?: return
        val file = FileUtils.newPageFile(this)
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(
            options,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    ScanSession.addPage(file.absolutePath)
                    startActivity(
                        CropActivity.intent(this@CameraActivity, ScanSession.pages.lastIndex, launchReview)
                    )
                    finish()
                }

                override fun onError(exception: ImageCaptureException) {
                    toast(R.string.capture_failed)
                }
            }
        )
    }

    private fun toggleFlash() {
        flashOn = !flashOn
        imageCapture?.flashMode =
            if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        binding.btnFlash.setImageResource(
            if (flashOn) R.drawable.ic_flash_on else R.drawable.ic_flash_off
        )
        binding.btnFlash.contentDescription = getString(
            if (flashOn) R.string.flash_on else R.string.flash_off
        )
    }

    private fun updateCount() {
        val count = ScanSession.pages.size
        binding.tvCount.text = if (count == 0) "" else getString(R.string.pages_count, count)
        binding.btnDone.visibility = if (count == 0) View.INVISIBLE else View.VISIBLE
    }

    private fun finishWithPages() {
        if (ScanSession.pages.isEmpty()) {
            toast(R.string.no_pages)
            return
        }
        if (launchReview) {
            startActivity(Intent(this, ReviewActivity::class.java))
        }
        finish()
    }

    private fun importUris(uris: List<Uri>) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    runCatching {
                        FileUtils.copyToPages(this@CameraActivity, uri)
                            ?.let { ScanSession.addPage(it.absolutePath) }
                    }
                }
            }
            updateCount()
            if (ScanSession.pages.isNotEmpty() && launchReview) {
                startActivity(Intent(this@CameraActivity, ReviewActivity::class.java))
                finish()
            }
        }
    }

    private fun showPermissionOverlay() {
        binding.permissionOverlay.isVisible = true
        val permanentlyDenied = permissionAsked &&
            !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        binding.btnGrant.text = getString(
            if (permanentlyDenied) R.string.open_settings else R.string.grant_permission
        )
        binding.btnGrant.setOnClickListener {
            if (permanentlyDenied) {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.fromParts("package", packageName, null))
                )
            } else {
                permissionAsked = true
                requestPermission.launch(Manifest.permission.CAMERA)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateCount()
        // Coming back from the system settings screen with the permission granted.
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted && binding.permissionOverlay.isVisible) {
            binding.permissionOverlay.isVisible = false
            startCamera()
        }
    }

    companion object {
        const val EXTRA_LAUNCH_REVIEW = "launch_review"
    }
}
