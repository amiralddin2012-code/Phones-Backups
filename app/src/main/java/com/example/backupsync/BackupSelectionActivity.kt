package com.example.backupsync

import android.content.ContentUris
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Size
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.backupsync.backup.MediaBackupType
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupSelectionActivity : AppCompatActivity() {
    private data class Item(
        val key: String,
        val title: String,
        val detail: String,
        val uri: Uri? = null,
        val icon: android.graphics.drawable.Drawable? = null,
        val apkPaths: List<String> = emptyList(),
        val contactId: String? = null,
        val phone: String? = null,
        val mimeType: String? = null
    )

    private lateinit var list: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var selectAll: MaterialButton
    private val items = mutableListOf<Item>()
    private val selected = linkedSetOf<String>()
    private var mode = "photos"
    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) {
            finish()
        } else {
            lifecycleScope.launch {
                val rows = uris.mapIndexed { index, uri ->
                    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file_$index"
                    Item(uri.toString(), name, contentResolver.getType(uri) ?: getString(R.string.unknown_file_type), uri,
                        mimeType = contentResolver.getType(uri))
                }
                items.clear()
                items.addAll(rows)
                selected.clear()
                selected.addAll(rows.map { it.key })
                render()
                MaterialAlertDialogBuilder(this@BackupSelectionActivity)
                    .setTitle(R.string.selected_files_title)
                    .setMessage(getString(R.string.selected_files_count, rows.size))
                    .setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
                    .setPositiveButton(R.string.create_backup) { _, _ -> createBackup() }.show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent.getStringExtra(EXTRA_MODE) ?: "photos"
        buildScreen()
        if (mode == "files") {
            pickFiles.launch(arrayOf("*/*"))
        } else {
            loadItems()
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 14, 16, 14)
            setBackgroundColor(getColor(R.color.pb_background))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = getString(R.string.select_backup_items)
            textSize = 21f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.pb_text_primary))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val back = MaterialButton(this).apply {
            text = getString(R.string.back_home)
            setOnClickListener { finish() }
        }
        header.addView(back)
        root.addView(header)
        countLabel = TextView(this).apply {
            textSize = 14f
            setTextColor(getColor(R.color.pb_text_secondary))
            setPadding(4, 12, 4, 12)
        }
        root.addView(countLabel)
        selectAll = MaterialButton(this).apply {
            text = getString(R.string.select_all)
            setOnClickListener {
                if (selected.size == items.size) selected.clear() else selected.addAll(items.map { it.key })
                render()
            }
        }
        root.addView(selectAll)
        val scroll = android.widget.ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(MaterialButton(this).apply {
            text = getString(R.string.create_backup)
            setOnClickListener { createBackup() }
        }, LinearLayout.LayoutParams(0, 54, 1f))
        root.addView(actions)
        setContentView(root)
        AppThemePalette.apply(this, root)
    }

    private fun loadItems() {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    when (mode) {
                        "apps" -> loadApps()
                        "contacts" -> loadContacts()
                        else -> loadMedia()
                    }
                }
            }
            result.onSuccess {
                items.clear()
                items.addAll(it)
                selected.clear()
                render()
            }.onFailure {
                MaterialAlertDialogBuilder(this@BackupSelectionActivity)
                    .setMessage(it.localizedMessage ?: getString(R.string.unknown_error))
                    .setPositiveButton(android.R.string.ok) { _, _ -> finish() }.show()
            }
        }
    }

    private fun loadMedia(): List<Item> {
        val (collection, folder) = when (mode) {
            "videos" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "Videos"
            "audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "Audio"
            else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "Photos"
        }
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE)
        val output = mutableListOf<Item>()
        contentResolver.query(collection, projection, null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                output.add(Item(uri.toString(), cursor.getString(nameCol) ?: "$folder-$id",
                    android.text.format.Formatter.formatShortFileSize(this, cursor.getLong(sizeCol)), uri,
                    mimeType = contentResolver.getType(uri)))
            }
        }
        return output
    }

    private fun loadApps(): List<Item> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != packageName }
            .map { app ->
                val paths = listOfNotNull(app.sourceDir) + (app.splitSourceDirs?.toList() ?: emptyList())
                Item(app.packageName, packageManager.getApplicationLabel(app).toString(), app.packageName,
                    icon = packageManager.getApplicationIcon(app), apkPaths = paths)
            }.sortedBy { it.title.lowercase() }
    }

    private fun loadContacts(): List<Item> {
        val result = linkedMapOf<String, Item>()
        val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER)
        contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val phoneCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val id = cursor.getString(idCol) ?: continue
                val phone = cursor.getString(phoneCol)
                val key = "$id|$phone"
                result[key] = Item(key, cursor.getString(nameCol).orEmpty(), phone.orEmpty(),
                    contactId = id, phone = phone)
            }
        }
        return result.values.toList()
    }

    private fun render() {
        list.removeAllViews()
        countLabel.text = getString(R.string.selected_items_count, selected.size, items.size)
        selectAll.text = getString(if (items.isNotEmpty() && selected.size == items.size) R.string.deselect_all else R.string.select_all)
        if (items.isEmpty()) {
            list.addView(TextView(this).apply {
                text = getString(R.string.no_items_available)
                setTextColor(getColor(R.color.pb_text_secondary))
                setPadding(12, 28, 12, 28)
            })
        }
        items.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 8, 8, 8)
                background = getDrawable(R.drawable.tile_background)
            }
            val preview = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(getColor(R.color.pb_surface))
            }
            val size = (if (mode == "photos" || mode == "videos" || mode == "apps") 64 else 48)
            row.addView(preview, LinearLayout.LayoutParams(size, size))
            if (item.icon != null) preview.setImageDrawable(item.icon)
            preview.setOnClickListener {
                val uri = item.uri ?: return@setOnClickListener
                runCatching {
                    val mime = item.mimeType ?: contentResolver.getType(uri) ?: if (mode == "photos") "image/*" else if (mode == "videos") "video/*" else "*/*"
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }.onFailure {
                    MaterialAlertDialogBuilder(this).setMessage(R.string.preview_unavailable)
                        .setPositiveButton(android.R.string.ok, null).show()
                }
            }
            else if (item.uri != null && (mode == "photos" || mode == "videos" ||
                    (mode == "files" && (item.mimeType?.startsWith("image/") == true || item.mimeType?.startsWith("video/") == true)))) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val bitmap: Bitmap? = runCatching {
                        if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(item.uri, Size(160, 160), null)
                        else {
                            val mediaId = ContentUris.parseId(item.uri)
                            if (mode == "videos" || item.mimeType?.startsWith("video/") == true)
                                MediaStore.Video.Thumbnails.getThumbnail(contentResolver, mediaId, MediaStore.Video.Thumbnails.MINI_KIND, null)
                            else MediaStore.Images.Thumbnails.getThumbnail(contentResolver, mediaId, MediaStore.Images.Thumbnails.MINI_KIND, null)
                        }
                    }.getOrNull()
                    if (bitmap != null) runOnUiThread { preview.setImageBitmap(bitmap) }
                    else runOnUiThread { preview.setImageURI(item.uri) }
                }
            } else preview.setImageResource(if (mode == "audio") android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_menu_info_details)
            val textBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12, 0, 4, 0) }
            textBox.addView(TextView(this).apply {
                text = item.title
                textSize = 14f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.pb_text_primary))
                maxLines = 2
            })
            textBox.addView(TextView(this).apply {
                text = item.detail
                textSize = 11f
                setTextColor(getColor(R.color.pb_text_secondary))
                maxLines = 1
            })
            row.addView(textBox, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(CheckBox(this).apply {
                isChecked = selected.contains(item.key)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(item.key) else selected.remove(item.key)
                    countLabel.text = getString(R.string.selected_items_count, selected.size, items.size)
                    selectAll.text = getString(if (items.isNotEmpty() && selected.size == items.size) R.string.deselect_all else R.string.select_all)
                }
            })
            row.setOnClickListener {
                val check = row.getChildAt(2) as CheckBox
                check.isChecked = !check.isChecked
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 6 })
        }
    }

    private fun createBackup() {
        val chosen = items.filter { selected.contains(it.key) }
        if (chosen.isEmpty()) {
            MaterialAlertDialogBuilder(this).setMessage(R.string.selection_empty)
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        val progress = MaterialAlertDialogBuilder(this).setTitle(R.string.backup_in_progress)
            .setView(ProgressBar(this).apply { isIndeterminate = true; setPadding(24, 24, 24, 24) })
            .setCancelable(false).show()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(filesDir, "backups").apply { mkdirs() }
                    val prefix = when (mode) {
                        "apps" -> "apps"
                        "contacts" -> "contacts"
                        "photos" -> "photos"
                        "videos" -> "videos"
                        "audio" -> "audio"
                        else -> "files"
                    }
                    val file = File(dir, "${prefix}_backup_${System.currentTimeMillis()}.${if (mode == "contacts") "json" else "zip"}")
                    if (mode == "contacts") {
                        val array = JSONArray()
                        chosen.forEach { item -> array.put(JSONObject().apply {
                            put("id", item.contactId); put("name", item.title); put("phone", item.phone ?: JSONObject.NULL)
                        }) }
                        file.writeText(JSONObject().put("formatVersion", 1).put("count", chosen.size).put("contacts", array).toString(2))
                    } else {
                        var entryCount = 0
                        ZipOutputStream(file.outputStream().buffered()).use { zip ->
                            chosen.forEachIndexed { itemIndex, item ->
                                if (mode == "apps") {
                                    item.apkPaths.forEachIndexed { index, path ->
                                        val apk = File(path)
                                        if (apk.isFile && apk.canRead()) {
                                            zip.putNextEntry(ZipEntry(item.key + "/" + (if (index == 0) "base.apk" else "split_${index}.apk")))
                                            apk.inputStream().use { it.copyTo(zip) }
                                            zip.closeEntry()
                                            entryCount++
                                        }
                                    }
                                } else {
                                    val uri = item.uri ?: return@forEachIndexed
                                    contentResolver.openInputStream(uri)?.use { input ->
                                        val safeName = item.title.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                                        zip.putNextEntry(ZipEntry("${itemIndex + 1}_$safeName"))
                                        input.copyTo(zip)
                                        zip.closeEntry()
                                        entryCount++
                                    }
                                }
                            }
                        }
                        if (entryCount == 0) { file.delete(); error(getString(R.string.no_items_available)) }
                    }
                    file
                }
            }
            progress.dismiss()
            result.onSuccess { file ->
                MaterialAlertDialogBuilder(this@BackupSelectionActivity).setTitle(R.string.backup_completed)
                    .setMessage(getString(R.string.backup_completed_message, file.name))
                    .setPositiveButton(android.R.string.ok) { _, _ -> finish() }.show()
            }.onFailure {
                MaterialAlertDialogBuilder(this@BackupSelectionActivity).setTitle(R.string.backup_failed)
                    .setMessage(it.localizedMessage ?: getString(R.string.unknown_error))
                    .setPositiveButton(android.R.string.ok, null).show()
            }
        }
    }

    companion object { const val EXTRA_MODE = "backup_mode" }
}
