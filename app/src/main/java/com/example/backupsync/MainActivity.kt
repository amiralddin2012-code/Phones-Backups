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
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.LinearLayout
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import com.example.backupsync.backup.MediaBackupType
import com.example.backupsync.data.BackupRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var repository: BackupRepository
    private var latestBackup: File? = null
    private var pendingMediaType: MediaBackupType? = null
    private var swipeStartX = 0f

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) openBackupSelection("contacts")
            else statusText.setText(R.string.permission_denied)
        }

    private val mediaPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val type = pendingMediaType
            pendingMediaType = null
            if (type != null && hasMediaPermission(type)) openBackupSelection(type.name.lowercase())
            else statusText.setText(R.string.media_permission_denied)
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

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) swipeStartX = event.rawX
        if (event.action == MotionEvent.ACTION_UP) {
            val delta = event.rawX - swipeStartX
            val pages = findViewById<ViewFlipper>(R.id.homePages)
            if (kotlin.math.abs(delta) > 110f) {
                if (delta < 0 && pages.displayedChild == 0) pages.showNext()
                else if (delta > 0 && pages.displayedChild == 1) pages.showPrevious()
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedTheme = getSharedPreferences(SettingsActivity.STORAGE_PREFS, MODE_PRIVATE)
            .getInt(SettingsActivity.KEY_THEME, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        AppCompatDelegate.setDefaultNightMode(savedTheme)
        setContentView(R.layout.activity_main)
        AppThemePalette.apply(this, findViewById(android.R.id.content))
        val pages = findViewById<ViewFlipper>(R.id.homePages)
        findViewById<View>(R.id.openBackupFolderButton).setOnClickListener { startActivity(Intent(this, BackupFilesActivity::class.java)) }
        findViewById<View>(R.id.backupPageButton).setOnClickListener { pages.showNext() }
        findViewById<View>(R.id.backupPageBackButton).setOnClickListener { pages.showPrevious() }
        repository = BackupRepository(applicationContext)
        statusText = findViewById(R.id.statusText)

        findViewById<Button>(R.id.settingsButton).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        findViewById<Button>(R.id.donateButton).setOnClickListener { openDonationPage() }

        findViewById<android.view.View>(R.id.exportTile).setOnClickListener {
            if (hasContactsPermission()) exportContacts()
            else permissionLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
        findViewById<android.view.View>(R.id.photoTile).setOnClickListener { requestMediaBackup(MediaBackupType.PHOTOS) }
        findViewById<android.view.View>(R.id.videoTile).setOnClickListener { requestMediaBackup(MediaBackupType.VIDEOS) }
        findViewById<android.view.View>(R.id.audioTile).setOnClickListener { requestMediaBackup(MediaBackupType.AUDIO) }
        findViewById<android.view.View>(R.id.cloudTile).setOnClickListener { showExportShareOptions() }
        findViewById<android.view.View>(R.id.appsTile).setOnClickListener { openBackupSelection("apps") }
        findViewById<android.view.View>(R.id.filesTile).setOnClickListener { openBackupSelection("files") }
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

    private fun openBackupSelection(mode: String) {
        startActivity(Intent(this, BackupSelectionActivity::class.java).putExtra(BackupSelectionActivity.EXTRA_MODE, mode))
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
        val progress = showBackupProgress(getString(R.string.media_exporting))
        lifecycleScope.launch {
            runCatching { repository.exportMedia(type) }
                .onSuccess { file ->
                    latestBackup = file
                    statusText.text = getString(R.string.backup_completed_message, file.name)
                    progress.dismiss()
                    showBackupCompleted(file)
                }
                .onFailure {
                    progress.dismiss()
                    statusText.text = getString(R.string.export_failed, it.localizedMessage ?: getString(R.string.unknown_error))
                    MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.backup_failed)
                        .setMessage(statusText.text).setPositiveButton(android.R.string.ok, null).show()
                }
        }
    }

    private fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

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
        val progress = showBackupProgress(getString(R.string.exporting))
        lifecycleScope.launch {
            runCatching { repository.exportContactsJson() }
                .onSuccess { file ->
                    latestBackup = file
                    statusText.text = getString(R.string.backup_completed_message, file.name)
                    progress.dismiss()
                    showBackupCompleted(file)
                }
                .onFailure {
                    progress.dismiss()
                    statusText.text = getString(R.string.export_failed, it.localizedMessage ?: getString(R.string.unknown_error))
                    MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.backup_failed)
                        .setMessage(statusText.text).setPositiveButton(android.R.string.ok, null).show()
                }
        }
    }

    private fun showBackupProgress(message: String): androidx.appcompat.app.AlertDialog {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(24, 20, 24, 12)
            addView(ProgressBar(this@MainActivity).apply { isIndeterminate = true })
            addView(TextView(this@MainActivity).apply {
                text = message
                textSize = 15f
                setPadding(20, 0, 0, 0)
            })
        }
        return MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_in_progress)
            .setView(content)
            .setCancelable(false)
            .show()
    }

    private fun showBackupCompleted(file: File) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_completed)
            .setMessage(getString(R.string.backup_completed_message, file.name))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun findLatestBackup(): File? {
        val directory = File(filesDir, "backups")
        return directory.listFiles()?.filter { it.isFile }?.maxByOrNull { it.lastModified() }
    }

    private fun showExportShareOptions() {
        latestBackup = latestBackup?.takeIf { it.isFile } ?: findLatestBackup()
        val file = latestBackup
        if (file == null || !file.isFile) {
            MaterialAlertDialogBuilder(this).setMessage(R.string.export_before_cloud)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        val choices = arrayOf(getString(R.string.share_selected), getString(R.string.export_selected))
        MaterialAlertDialogBuilder(this).setTitle(R.string.export_share_title)
            .setItems(choices) { _, which ->
                if (which == 0) shareBackup(file) else chooseCloudFolder.launch(null)
            }.show()
    }

    private fun exportInstalledApps() {
        val progress = showBackupProgress(getString(R.string.apps_backup_in_progress))
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val apps = packageManager.queryIntentActivities(launchIntent, 0)
                        .map { it.activityInfo.applicationInfo }
                        .distinctBy { it.packageName }
                        .filter { it.packageName != packageName }
                    val directory = File(filesDir, "backups").apply { mkdirs() }
                    val archive = File(directory, "apps_backup_" + System.currentTimeMillis() + ".zip")
                    var entries = 0
                    ZipOutputStream(FileOutputStream(archive)).use { zip ->
                        apps.forEach { app ->
                            val apkPaths = listOfNotNull(app.sourceDir) + (app.splitSourceDirs?.toList() ?: emptyList())
                            apkPaths.forEachIndexed { index, path ->
                                val apk = File(path)
                                if (apk.isFile && apk.canRead()) {
                                    val entryName = app.packageName + "/" + (if (index == 0) "base.apk" else "split_" + index + ".apk")
                                    zip.putNextEntry(ZipEntry(entryName))
                                    FileInputStream(apk).use { input -> input.copyTo(zip) }
                                    zip.closeEntry()
                                    entries++
                                }
                            }
                        }
                    }
                    if (entries == 0) {
                        archive.delete()
                        error(getString(R.string.apps_backup_empty))
                    }
                    archive
                }
            }
            progress.dismiss()
            result.fold(
                onSuccess = { file ->
                    latestBackup = file
                    statusText.text = getString(R.string.backup_completed_message, file.name)
                    showBackupCompleted(file)
                },
                onFailure = { error ->
                    statusText.text = getString(R.string.export_failed, error.localizedMessage ?: getString(R.string.unknown_error))
                    MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.backup_failed)
                        .setMessage(statusText.text).setPositiveButton(android.R.string.ok, null).show()
                }
            )
        }
    }

    companion object {
    }
}
