package app.jarscan.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import app.jarscan.R
import app.jarscan.data.Scan
import app.jarscan.data.ScanRepository
import app.jarscan.databinding.ActivityHistoryBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Full scan history. */
class HistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistoryBinding
    private lateinit var repository: ScanRepository
    private lateinit var adapter: ScanAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        repository = ScanRepository(this)
        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = ScanAdapter(
            onClick = { startActivity(ResultActivity.intent(this, it.id)) },
            onDelete = { confirmDelete(it) }
        )
        binding.rvHistory.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val scans = repository.all()
        adapter.submit(scans)
        binding.tvEmpty.isVisible = scans.isEmpty()
        binding.rvHistory.isVisible = scans.isNotEmpty()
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
}
