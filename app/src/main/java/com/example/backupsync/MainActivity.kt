package com.example.backupsync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.CompoundButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.backupsync.data.BackupRepository
import com.example.backupsync.worker.AutoBackupWorker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var repository: BackupRepository
    private lateinit var autoBackupSwitch: SwitchMaterial
    private var latestBackup: File? = null
    private var pendingCloudFile: File? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) exportContacts()
            else statusText.setText(R.string.permission_denied)
        }

    private val autoBackupPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                autoBackupSwitch.isChecked = true
                setAutomaticBackupEnabled(true)
                statusText.setText(R.string.auto_backup_enabled)
            } else {
                autoBackupSwitch.isChecked = false
                statusText.setText(R.string.permission_denied)
            }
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
        autoBackupSwitch = findViewById(R.id.autoBackupSwitch)

        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_title)
                .setMessage(R.string.settings_message)
                .setPositiveButton(R.string.settings_close, null)
                .show()
        }

        val autoEnabled = getPreferences(MODE_PRIVATE).getBoolean(PREF_AUTO_BACKUP, false)
        autoBackupSwitch.isChecked = autoEnabled
        if (autoEnabled && hasContactsPermission()) scheduleAutomaticBackup()

        autoBackupSwitch.setOnCheckedChangeListener { _: CompoundButton, checked: Boolean ->
            if (checked && !hasContactsPermission()) {
                autoBackupSwitch.isChecked = false
                autoBackupPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            } else {
                setAutomaticBackupEnabled(checked)
                statusText.setText(if (checked) R.string.auto_backup_enabled else R.string.auto_backup_disabled)
            }
        }

        findViewById<Button>(R.id.exportButton).setOnClickListener {
            if (hasContactsPermission()) exportContacts()
            else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }

        findViewById<Button>(R.id.cloudSaveButton).setOnClickListener {
            val file = latestBackup
            if (file == null || !file.isFile) statusText.setText(R.string.export_before_cloud)
            else {
                pendingCloudFile = file
                createCloudDocument.launch(file.name)
            }
        }

        findViewById<Button>(R.id.shareButton).setOnClickListener {
            val file = latestBackup
            if (file == null || !file.isFile) statusText.setText(R.string.export_before_share)
            else shareBackup(file)
        }
    }

    private fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun setAutomaticBackupEnabled(enabled: Boolean) {
        getPreferences(MODE_PRIVATE).edit().putBoolean(PREF_AUTO_BACKUP, enabled).apply()
        if (enabled) scheduleAutomaticBackup()
        else WorkManager.getInstance(applicationContext).cancelUniqueWork(AUTO_BACKUP_WORK)
    }

    private fun scheduleAutomaticBackup() {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(applicationContext).apply {
            enqueueUniqueWork(
                AUTO_BACKUP_WORK + "_initial",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<AutoBackupWorker>().build()
            )
            enqueueUniquePeriodicWork(
                AUTO_BACKUP_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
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
                    statusText.text = getString(R.string.export_failed, it.localizedMessage ?: getString(R.string.unknown_error))
                }
        }
    }

    companion object {
        private const val PREF_AUTO_BACKUP = "automatic_contacts_backup"
        private const val AUTO_BACKUP_WORK = "phones_backups_daily_contacts"
    }
}
