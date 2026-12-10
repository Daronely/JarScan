package app.jarscan.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import app.jarscan.R
import app.jarscan.data.Prefs
import app.jarscan.data.Scan
import app.jarscan.data.ScanRepository
import app.jarscan.databinding.ActivityMainBinding
import app.jarscan.model.ScanSession
import app.jarscan.util.FileUtils
import app.jarscan.util.PdfUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Home: pick a source, see recent scans, jump to languages and settings. */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs
    private lateinit var repository: ScanRepository
    private lateinit var adapter: ScanAdapter

    private val pickFiles =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) importUris(uris)
        }

    private val requestCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) openCamera() else longToast(R.string.camera_permission_rationale)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = Prefs(this)
        repository = ScanRepository(this)

        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_settings) {
                startActivity(Intent(this, SettingsActivity::class.java))
                true
            } else {
                false
            }
        }

        binding.cardCamera.setOnClickListener { openCameraWithPermission() }
        binding.cardFile.setOnClickListener {
            ScanSession.clear()
            pickFiles.launch(arrayOf("image/*", "application/pdf"))
        }
        binding.cardLanguages.setOnClickListener {
            startActivity(Intent(this, LanguagesActivity::class.java))
        }
        binding.btnSeeAll.setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        adapter = ScanAdapter(
            onClick = { openScan(it) },
            onDelete = { confirmDelete(it) }
        )
        binding.rvRecent.layoutManager = LinearLayoutManager(this)
        binding.rvRecent.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val recent = repository.recent(RECENT_LIMIT)
        adapter.submit(recent)
        binding.tvEmpty.isVisible = recent.isEmpty()
        binding.rvRecent.isVisible = recent.isNotEmpty()
        binding.btnSeeAll.isVisible = recent.isNotEmpty()
        binding.tvLangsSummary.text = prefs.languages.joinToString(" + ") { getString(it.displayName) }
    }

    private fun openCameraWithPermission() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            openCamera()
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun openCamera() {
        ScanSession.clear()
        startActivity(Intent(this, CameraActivity::class.java))
    }

    private fun openScan(scan: Scan) {
        startActivity(ResultActivity.intent(this, scan.id))
    }

    private fun confirmDelete(scan: Scan) {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.delete_confirm)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                repository.delete(scan.id)
                refresh()
            }
            .show()
    }

    /** Copies images into the page cache and renders PDF pages, then opens the review screen. */
    private fun importUris(uris: List<Uri>) {
        val dialog = MaterialAlertDialogBuilder(this)
            .setMessage(R.string.preparing)
            .setCancelable(false)
            .create()
        dialog.show()

        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    // A single unreadable file should not sink the whole import.
                    runCatching {
                        if (FileUtils.isPdf(this@MainActivity, uri)) {
                            PdfUtils.renderPages(this@MainActivity, uri)
                                .forEach { ScanSession.addPage(it.absolutePath) }
                        } else {
                            FileUtils.copyToPages(this@MainActivity, uri)
                                ?.let { ScanSession.addPage(it.absolutePath) }
                        }
                    }
                }
            }
            dialog.dismiss()

            if (ScanSession.pages.isEmpty()) {
                toast(R.string.error_open_file)
            } else {
                startActivity(Intent(this@MainActivity, ReviewActivity::class.java))
            }
        }
    }

    private companion object {
        const val RECENT_LIMIT = 5
    }
}
