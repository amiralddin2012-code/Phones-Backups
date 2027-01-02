package com.example.backupsync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.backupsync.worker.AutoBackupWorker
import com.google.android.material.switchmaterial.SwitchMaterial
import java.util.concurrent.TimeUnit
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {
    private lateinit var autoBackupSwitch: SwitchMaterial
    private val autoBackupPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setAutomaticBackupEnabled(true) else {
            autoBackupSwitch.isChecked = false
            getSharedPreferences(AUTOMATION_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_AUTO_BACKUP, false).apply()
            MaterialAlertDialogBuilder(this).setMessage(R.string.permission_denied).setPositiveButton(android.R.string.ok, null).show()
        }
    }

    private val chooseStorageFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                contentResolver.takePersistableUriPermission(uri, flags)
                getSharedPreferences(STORAGE_PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_TREE_URI, uri.toString()).apply()
                getSharedPreferences(STORAGE_PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_DESTINATION, pendingDestination).apply()
            }
        }
    }
    private var pendingDestination = DEST_EXTERNAL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        AppThemePalette.apply(this, findViewById(android.R.id.content))
        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.aboutButton).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.about)
                .setMessage(getString(R.string.about_message))
                .setPositiveButton(R.string.settings_close, null).show()
        }
        findViewById<Button>(R.id.likeButton).setOnClickListener {
            val market = Uri.parse("market://details?id=$packageName")
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, market)) }
                .onFailure { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName"))) }
        }
        findViewById<Button>(R.id.donateButton).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.buymeacoffee.com/")))
        }
        findViewById<Button>(R.id.contactButton).setOnClickListener {
            val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:pointtech91@gmail.com"))
                .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.contact_subject))
            startActivity(Intent.createChooser(mail, getString(R.string.contact_us)))
        }
        findViewById<Button>(R.id.shareAppButton).setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.app_name))
                putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_text, packageName))
            }
            startActivity(Intent.createChooser(send, getString(R.string.share_app)))
        }
        findViewById<Button>(R.id.backupDestinationButton).setOnClickListener { showBackupDestinations() }
        findViewById<Button>(R.id.appPermissionsButton).setOnClickListener { startActivity(Intent(this, AppPermissionsActivity::class.java)) }
        autoBackupSwitch = findViewById(R.id.autoBackupSwitch)
        autoBackupSwitch.isChecked = getSharedPreferences(AUTOMATION_PREFS, MODE_PRIVATE).getBoolean(KEY_AUTO_BACKUP, false)
        autoBackupSwitch.setOnCheckedChangeListener { _, checked ->
            if (checked && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                autoBackupSwitch.isChecked = false
                autoBackupPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
            } else setAutomaticBackupEnabled(checked)
        }
        if (autoBackupSwitch.isChecked && ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) scheduleAutomaticBackup()
        findViewById<Button>(R.id.languageButton).setOnClickListener { showLanguagePicker() }
        findViewById<Button>(R.id.themeButton).setOnClickListener { showThemePicker() }
        findViewById<Button>(R.id.themesButton).setOnClickListener { showPalettePicker() }
    }

    private fun setAutomaticBackupEnabled(enabled: Boolean) {
        getSharedPreferences(AUTOMATION_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_AUTO_BACKUP, enabled).apply()
        if (enabled) scheduleAutomaticBackup() else WorkManager.getInstance(applicationContext).cancelUniqueWork(AUTO_BACKUP_WORK)
    }

    private fun scheduleAutomaticBackup() {
        val periodic = PeriodicWorkRequestBuilder<AutoBackupWorker>(24, TimeUnit.HOURS).build()
        WorkManager.getInstance(applicationContext).apply {
            enqueueUniqueWork(AUTO_BACKUP_WORK + "_initial", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<AutoBackupWorker>().build())
            enqueueUniquePeriodicWork(AUTO_BACKUP_WORK, ExistingPeriodicWorkPolicy.KEEP, periodic)
        }
    }

    private fun showBackupDestinations() {
        val labels = arrayOf(
            getString(R.string.storage_internal),
            getString(R.string.storage_external),
            getString(R.string.storage_cloud)
        )
        MaterialAlertDialogBuilder(this).setTitle(R.string.backup_destination)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> getSharedPreferences(STORAGE_PREFS, MODE_PRIVATE).edit()
                        .putString(KEY_DESTINATION, DEST_INTERNAL).apply()
                    1 -> { pendingDestination = DEST_EXTERNAL; chooseStorageFolder.launch(null) }
                    2 -> { pendingDestination = DEST_CLOUD; chooseStorageFolder.launch(null) }
                }
            }.show()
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
        MaterialAlertDialogBuilder(this).setTitle(R.string.choose_language).setItems(labels) { _, which ->
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(codes[which]))
        }.show()
    }

    private fun showPalettePicker() {
        val labels = arrayOf(
            getString(R.string.theme_ocean), getString(R.string.theme_emerald),
            getString(R.string.theme_violet), getString(R.string.theme_sunset),
            getString(R.string.theme_aurora), getString(R.string.theme_midnight)
        )
        MaterialAlertDialogBuilder(this).setTitle(R.string.themes).setSingleChoiceItems(
            labels,
            getSharedPreferences(STORAGE_PREFS, MODE_PRIVATE).getInt(KEY_PALETTE, 0)
        ) { dialog, which ->
            getSharedPreferences(STORAGE_PREFS, MODE_PRIVATE).edit().putInt(KEY_PALETTE, which).apply()
            AppThemePalette.apply(this, findViewById(android.R.id.content))
            dialog.dismiss()
        }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun showThemePicker() {
        val labels = arrayOf(getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark))
        MaterialAlertDialogBuilder(this).setTitle(R.string.app_theme).setItems(labels) { _, which ->
            val mode = when (which) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
            getSharedPreferences(STORAGE_PREFS, MODE_PRIVATE).edit().putInt(KEY_THEME, mode).apply()
            AppCompatDelegate.setDefaultNightMode(mode)
        }.show()
    }

    companion object {
        const val STORAGE_PREFS = "phones_backups_storage"
        const val KEY_DESTINATION = "backup_destination"
        const val KEY_TREE_URI = "backup_tree_uri"
        const val KEY_THEME = "app_theme"
        const val KEY_PALETTE = "app_theme_palette"
        const val DEST_INTERNAL = "internal"
        const val DEST_EXTERNAL = "external"
        const val DEST_CLOUD = "cloud"
        private const val AUTOMATION_PREFS = "phones_backups_automation"
        private const val KEY_AUTO_BACKUP = "automatic_contacts_backup"
        private const val AUTO_BACKUP_WORK = "phones_backups_daily_contacts"
    }
}
