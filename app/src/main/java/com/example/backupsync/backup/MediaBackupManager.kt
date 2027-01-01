package com.example.backupsync.backup

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class MediaBackupType(val folderName: String) {
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    AUDIO("Audio")
}

class MediaBackupManager(private val context: Context) {
    fun createArchive(type: MediaBackupType): File {
        val collection = when (type) {
            MediaBackupType.PHOTOS -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaBackupType.VIDEOS -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            MediaBackupType.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME
        )
        val outputDir = File(context.filesDir, "backups")
        if (!outputDir.exists() && !outputDir.mkdirs()) {
            throw IOException("تعذر إنشاء مجلد النسخ الاحتياطية")
        }
        val archive = File(outputDir, "${type.folderName.lowercase()}_backup_${System.currentTimeMillis()}.zip")
        var copied = 0
        ZipOutputStream(archive.outputStream().buffered()).use { zip ->
            context.contentResolver.query(
                collection, projection, null, null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val displayName = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() }
                        ?: "${type.folderName.lowercase()}_$id"
                    val uri = ContentUris.withAppendedId(collection, id)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val safeName = displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        zip.putNextEntry(ZipEntry("${type.folderName}/${id}_$safeName"))
                        input.copyTo(zip)
                        zip.closeEntry()
                        copied++
                    }
                }
            } ?: throw IOException("تعذر قراءة ملفات الوسائط")
            if (copied == 0) {
                zip.putNextEntry(ZipEntry("README.txt"))
                zip.write("No media items were available for this backup.".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return archive
    }
}
