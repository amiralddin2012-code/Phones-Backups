package com.example.backupsync

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class BackupFilesActivity : AppCompatActivity() {
    private val selected = linkedSetOf<File>()
    private lateinit var list: LinearLayout
    private lateinit var count: TextView
    private val backupsDir by lazy { File(filesDir, "backups") }
    private var sortMode = 0

    private val exportFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            val filesToExport = selected.filter { it.isFile }
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                        val dir = DocumentFile.fromTreeUri(this@BackupFilesActivity, uri)
                            ?: error(getString(R.string.cloud_destination_error))
                        filesToExport.forEach { file ->
                            val out = dir.createFile(
                                if (file.extension.equals("zip", true)) "application/zip" else "application/json",
                                file.name
                            ) ?: error(getString(R.string.cloud_destination_error))
                            contentResolver.openOutputStream(out.uri)?.use { stream ->
                                file.inputStream().use { it.copyTo(stream) }
                            } ?: error(getString(R.string.cloud_destination_error))
                        }
                    }
                }
                result.onSuccess { refresh() }.onFailure {
                    MaterialAlertDialogBuilder(this@BackupFilesActivity)
                        .setMessage(it.localizedMessage ?: getString(R.string.cloud_destination_error))
                        .setPositiveButton(android.R.string.ok, null).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_backup_files)
        list = findViewById(R.id.backupFileList)
        count = findViewById(R.id.filesCount)
        findViewById<MaterialButton>(R.id.libraryBackButton).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.sortFilesButton).setOnClickListener { showSortPicker() }
        findViewById<MaterialButton>(R.id.selectAllButton).setOnClickListener {
            val files = allFiles()
            if (selected.containsAll(files) && files.isNotEmpty()) selected.removeAll(files.toSet())
            else selected.addAll(files)
            refresh()
        }
        findViewById<MaterialButton>(R.id.exportSelectedButton).setOnClickListener {
            if (requireSelection()) exportFolder.launch(null)
        }
        findViewById<MaterialButton>(R.id.shareSelectedButton).setOnClickListener { shareSelected() }
        findViewById<MaterialButton>(R.id.deleteSelectedButton).setOnClickListener {
            if (requireSelection()) MaterialAlertDialogBuilder(this).setMessage(R.string.confirm_delete)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.delete_selected) { _, _ ->
                    selected.toList().forEach { it.delete() }
                    selected.clear()
                    refresh()
                }.show()
        }
        refresh()
    }

    private fun showSortPicker() {
        val labels = arrayOf(
            getString(R.string.sort_newest),
            getString(R.string.sort_oldest),
            getString(R.string.sort_name),
            getString(R.string.sort_largest)
        )
        MaterialAlertDialogBuilder(this).setTitle(R.string.sort_files)
            .setSingleChoiceItems(labels, sortMode) { dialog, which ->
                sortMode = which
                dialog.dismiss()
                refresh()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun allFiles(): List<File> {
        val files = backupsDir.listFiles()?.filter { it.isFile }.orEmpty()
        return when (sortMode) {
            1 -> files.sortedBy { it.lastModified() }
            2 -> files.sortedBy { it.name.lowercase() }
            3 -> files.sortedByDescending { it.length() }
            else -> files.sortedByDescending { it.lastModified() }
        }
    }

    private fun requireSelection(): Boolean {
        if (selected.isNotEmpty()) return true
        MaterialAlertDialogBuilder(this).setMessage(R.string.selection_empty)
            .setPositiveButton(android.R.string.ok, null).show()
        return false
    }

    private fun refresh() {
        list.removeAllViews()
        val files = allFiles()
        selected.retainAll(files.toSet())
        count.text = getString(R.string.backup_files_count, files.size) + " • " + selected.size
        if (files.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.no_backups)
                textSize = 16f
                setPadding(12, 24, 12, 24)
                setTextColor(getColor(R.color.pb_text_secondary))
            }
            list.addView(empty)
            return
        }
        val categories = listOf(
            getString(R.string.backup_contacts_category) to files.filter { it.name.startsWith("contacts_", true) },
            getString(R.string.backup_photos_category) to files.filter { it.name.startsWith("photos_", true) },
            getString(R.string.backup_videos_category) to files.filter { it.name.startsWith("videos_", true) },
            getString(R.string.backup_audio_category) to files.filter { it.name.startsWith("audio_", true) },
            getString(R.string.backup_apps_category) to files.filter { it.name.startsWith("apps_backup_", true) }
        )
        categories.forEach { (title, items) ->
            if (items.isNotEmpty()) {
                val heading = TextView(this).apply {
                    text = title
                    textSize = 18f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(getColor(R.color.pb_text_primary))
                    setPadding(8, 18, 8, 8)
                }
                list.addView(heading)
                items.forEach { file -> addFileRow(file) }
            }
        }
        val known = categories.flatMap { it.second }.toSet()
        files.filterNot { it in known }.forEach { addFileRow(it) }
    }

    private fun addFileRow(file: File) {
        val check = CheckBox(this).apply {
            text = file.name + "\n" + android.text.format.Formatter.formatShortFileSize(this@BackupFilesActivity, file.length())
            isChecked = selected.contains(file)
            setTextColor(getColor(R.color.pb_text_primary))
            setPadding(8, 10, 8, 10)
            setOnCheckedChangeListener { _, checked ->
                if (checked) selected.add(file) else selected.remove(file)
                count.text = getString(R.string.backup_files_count, allFiles().size) + " • " + selected.size
            }
        }
        list.addView(check)
    }

    private fun shareSelected() {
        if (!requireSelection()) return
        runCatching {
            val uris = ArrayList(selected.filter { it.isFile }.map {
                FileProvider.getUriForFile(this, "$packageName.fileprovider", it)
            })
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.share_selected)))
        }.onFailure {
            MaterialAlertDialogBuilder(this).setMessage(it.localizedMessage ?: getString(R.string.share_failed, ""))
                .setPositiveButton(android.R.string.ok, null).show()
        }
    }
}
