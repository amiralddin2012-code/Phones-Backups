package com.example.backupsync

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {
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
        findViewById<Button>(R.id.languageButton).setOnClickListener { showLanguagePicker() }
        findViewById<Button>(R.id.themeButton).setOnClickListener { showThemePicker() }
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
        const val DEST_INTERNAL = "internal"
        const val DEST_EXTERNAL = "external"
        const val DEST_CLOUD = "cloud"
    }
}
