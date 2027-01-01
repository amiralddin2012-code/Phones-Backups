package com.example.backupsync

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.backupsync.data.BackupRepository
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var repository: BackupRepository

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) exportContacts()
            else statusText.setText(R.string.permission_denied)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        repository = BackupRepository(applicationContext)
        statusText = findViewById(R.id.statusText)

        findViewById<Button>(R.id.exportButton).setOnClickListener {
            val granted = ContextCompat.checkSelfPermission(
                this, Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED

            if (granted) exportContacts()
            else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    private fun exportContacts() {
        statusText.setText(R.string.exporting)
        lifecycleScope.launch {
            runCatching { repository.exportContactsJson() }
                .onSuccess { file ->
                    statusText.text = getString(
                        R.string.export_success,
                        file.absolutePath
                    )
                }
                .onFailure {
                    statusText.text = getString(
                        R.string.export_failed,
                        it.localizedMessage ?: getString(R.string.unknown_error)
                    )
                }
        }
    }
}
