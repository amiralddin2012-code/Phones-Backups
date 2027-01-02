package com.example.backupsync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.ViewFlipper
import android.widget.Button
import android.widget.CompoundButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.backupsync.backup.MediaBackupType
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
    private var pendingMediaType: MediaBackupType? = null
    private var swipeStartX = 0f

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) exportContacts()
            else statusText.setText(R.string.permission_denied)
        }

    private val mediaPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val type = pendingMediaType
            pendingMediaType = null
            if (type != null && hasMediaPermission(type)) exportMedia(type)
            else statusText.setText(R.string.media_permission_denied)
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

    private val chooseCloudFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
            val source = latestBackup
            if (treeUri == null || source == null || !source.isFile) {
                statusText.setText(R.string.cloud_save_cancelled)
                return@registerForActivityResult
            }
            lifecycleScope.launch {
                statusText.setText(R.string.cloud_saving)
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        contentResolver.takePersistableUriPermission(treeUri, flags)
                        val directory = DocumentFile.fromTreeUri(this@MainActivity, treeUri)
                            ?: error(getString(R.string.cloud_destination_error))
                        if (!directory.canWrite()) error(getString(R.string.cloud_destination_error))
                        val destination = directory.createFile(
                            if (source.extension.equals("zip", true)) "application/zip" else "application/json",
                            source.name
                        ) ?: error(getString(R.string.cloud_destination_error))
                        contentResolver.openOutputStream(destination.uri, "wt")?.use { output ->
                            source.inputStream().use { input -> input.copyTo(output) }
                        } ?: error(getString(R.string.cloud_destination_error))
                        destination.name ?: source.name
                    }
                }
                statusText.text = result.fold(
                    onSuccess = { getString(R.string.cloud_save_success_named, it) },
                    onFailure = { getString(R.string.cloud_save_failed, it.localizedMessage ?: getString(R.string.unknown_error)) }
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedTheme = getSharedPreferences(SettingsActivity.STORAGE_PREFS, MODE_PRIVATE)
            .getInt(SettingsActivity.KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        AppCompatDelegate.setDefaultNightMode(savedTheme)
        setContentView(R.layout.activity_main)
        val pages = findViewById<ViewFlipper>(R.id.homePages)
        val swipeListener = View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { swipeStartX = event.rawX; true }
                MotionEvent.ACTION_UP -> {
                    val delta = event.rawX - swipeStartX
                    if (kotlin.math.abs(delta) > 72f) {
                        if (delta < 0 && pages.displayedChild == 0) pages.showNext()
                        else if (delta > 0 && pages.displayedChild == 1) pages.showPrevious()
                    }
                    true
                }
                else -> true
            }
        }
        findViewById<View>(R.id.homePageScroll).setOnTouchListener(swipeListener)
        findViewById<View>(R.id.libraryPageScroll).setOnTouchListener(swipeListener)
        findViewById<View>(R.id.openBackupFolderButton).setOnClickListener { startActivity(Intent(this, BackupFilesActivity::class.java)) }
        findViewById<View>(R.id.backupPageButton).setOnClickListener { pages.showNext() }
        findViewById<View>(R.id.backupPageBackButton).setOnClickListener { pages.showPrevious() }
        repository = BackupRepository(applicationContext)
        statusText = findViewById(R.id.statusText)
        autoBackupSwitch = findViewById(R.id.autoBackupSwitch)

        findViewById<Button>(R.id.settingsButton).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        findViewById<Button>(R.id.donateButton).setOnClickListener { openDonationPage() }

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

        findViewById<android.view.View>(R.id.exportTile).setOnClickListener {
            if (hasContactsPermission()) exportContacts()
            else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
        findViewById<android.view.View>(R.id.photoTile).setOnClickListener { requestMediaBackup(MediaBackupType.PHOTOS) }
        findViewById<android.view.View>(R.id.videoTile).setOnClickListener { requestMediaBackup(MediaBackupType.VIDEOS) }
        findViewById<android.view.View>(R.id.audioTile).setOnClickListener { requestMediaBackup(MediaBackupType.AUDIO) }

        findViewById<android.view.View>(R.id.cloudTile).setOnClickListener {
            val file = latestBackup
            if (file == null || !file.isFile) statusText.setText(R.string.export_before_cloud)
            else {
                val storagePrefs = getSharedPreferences(SettingsActivity.STORAGE_PREFS, MODE_PRIVATE)
                val destination = storagePrefs.getString(SettingsActivity.KEY_DESTINATION, SettingsActivity.DEST_INTERNAL)
                if (destination == SettingsActivity.DEST_INTERNAL) {
                    statusText.setText(R.string.backup_saved_internal)
                } else {
                    val savedTree = storagePrefs.getString(SettingsActivity.KEY_TREE_URI, null)
                    chooseCloudFolder.launch(savedTree?.let { Uri.parse(it) })
                }
            }
        }
        findViewById<android.view.View>(R.id.shareTile).setOnClickListener {
            val file = latestBackup
            if (file == null || !file.isFile) statusText.setText(R.string.export_before_share)
            else shareBackup(file)
        }
    }


    private fun showSettings() {
        val content = layoutInflater.inflate(R.layout.dialog_settings, null)
        content.findViewById<TextView>(R.id.settingsAppName).text = getString(R.string.app_name)
        content.findViewById<TextView>(R.id.settingsCopyright).text =
            getString(R.string.developer_rights) + "\npointtech©"
        content.findViewById<Button>(R.id.settingsDonateButton).setOnClickListener { openDonationPage() }
        content.findViewById<Button>(R.id.languageButton).setOnClickListener { showLanguagePicker() }
        MaterialAlertDialogBuilder(this).setView(content)
            .setPositiveButton(R.string.settings_close, null).show()
    }

    private fun showLanguagePicker() {
        val codes = arrayOf("ar", "en", "fr", "de", "es", "pt", "zh-CN", "ru", "ja")
        val labels = arrayOf(
            getString(R.string.language_arabic), getString(R.string.language_english),
            getString(R.string.language_french), getString(R.string.language_german),
            getString(R.string.language_spanish), getString(R.string.language_portuguese),
            getString(R.string.language_chinese), getString(R.string.language_russian),
            getString(R.string.language_japanese)
        )
        MaterialAlertDialogBuilder(this).setTitle(R.string.choose_language)
            .setItems(labels) { _, which ->
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(codes[which]))
            }.show()
    }

    private fun openDonationPage() {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.buymeacoffee.com/")))
        }.onFailure { statusText.text = getString(R.string.donation_open_failed) }
    }

    private fun requestMediaBackup(type: MediaBackupType) {
        if (hasMediaPermission(type)) {
            exportMedia(type)
            return
        }
        pendingMediaType = type
        val permissions = when {
            Build.VERSION.SDK_INT >= 34 && type == MediaBackupType.PHOTOS ->
                arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 34 && type == MediaBackupType.VIDEOS ->
                arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 && type == MediaBackupType.PHOTOS ->
                arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            Build.VERSION.SDK_INT >= 33 && type == MediaBackupType.VIDEOS ->
                arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            Build.VERSION.SDK_INT >= 33 ->
                arrayOf(Manifest.permission.READ_MEDIA_AUDIO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        mediaPermissionLauncher.launch(permissions)
    }

    private fun hasMediaPermission(type: MediaBackupType): Boolean {
        fun granted(permission: String) =
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        return when {
            Build.VERSION.SDK_INT >= 34 && (type == MediaBackupType.PHOTOS || type == MediaBackupType.VIDEOS) ->
                granted(if (type == MediaBackupType.PHOTOS) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_MEDIA_VIDEO) ||
                    granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 -> granted(
                when (type) {
                    MediaBackupType.PHOTOS -> Manifest.permission.READ_MEDIA_IMAGES
                    MediaBackupType.VIDEOS -> Manifest.permission.READ_MEDIA_VIDEO
                    MediaBackupType.AUDIO -> Manifest.permission.READ_MEDIA_AUDIO
                }
            )
            else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private fun exportMedia(type: MediaBackupType) {
        statusText.setText(R.string.media_exporting)
        lifecycleScope.launch {
            runCatching { repository.exportMedia(type) }
                .onSuccess { file ->
                    latestBackup = file
                    statusText.text = getString(R.string.media_export_success, file.name)
                }
                .onFailure {
                    statusText.text = getString(R.string.export_failed, it.localizedMessage ?: getString(R.string.unknown_error))
                }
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
            enqueueUniqueWork(AUTO_BACKUP_WORK + "_initial", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<AutoBackupWorker>().build())
            enqueueUniquePeriodicWork(AUTO_BACKUP_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }

    private fun shareBackup(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(this, "${applicationContext.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = if (file.extension.equals("zip", true)) "application/zip" else "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newUri(contentResolver, file.name, uri)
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
