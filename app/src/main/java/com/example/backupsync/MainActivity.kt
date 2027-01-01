package com.example.backupsync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.backupsync.data.BackupRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var repository: BackupRepository
    private var latestBackup: File? = null
    private var pendingCloudFile: File? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) exportContacts()
            else statusText.setText(R.string.permission_denied)
        }

    private val createCloudDocument =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
            val source = pendingCloudFile
            pendingCloudFile = null
            if (uri == null || source == null) {
                statusText.setText(R.string.cloud_save_cancelled)
                return@registerForActivityResult
            }
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openOutputStream(uri, "wt")?.use { output ->
                            source.inputStream().use { input -> input.copyTo(output) }
                        } ?: error(getString(R.string.cloud_destination_error))
                    }
                }
                statusText.text = result.fold(
                    onSuccess = { getString(R.string.cloud_save_success) },
                    onFailure = { getString(R.string.cloud_save_failed, it.localizedMessage ?: getString(R.string.unknown_error)) }
                )
            }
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

        findViewById<Button>(R.id.cloudSaveButton).setOnClickListener {
            val file = latestBackup
            if (file == null || !file.isFile) {
                statusText.setText(R.string.export_before_cloud)
            } else {
                pendingCloudFile = file
                createCloudDocument.launch(file.name)
            }
        }

        findViewById<Button>(R.id.shareButton).setOnClickListener {
            val file = latestBackup
            if (file == null || !file.isFile) {
                statusText.setText(R.string.export_before_share)
            } else shareBackup(file)
        }
    }

    private fun shareBackup(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                this, "${applicationContext.packageName}.fileprovider", file
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(sendIntent, getString(R.string.share_backup_title)))
        }.onFailure {
            statusText.text = getString(R.string.share_failed, it.localizedMessage ?: getString(R.string.unknown_error))
        }
    }

    private fun exportContacts() {
        statusText.setText(R.string.exporting)
        lifecycleScope.launch {
            runCatching { repository.exportContactsJson() }
                .onSuccess { file ->
                    latestBackup = file
                    statusText.text = getString(R.string.export_success, file.name)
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
