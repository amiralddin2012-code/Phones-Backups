package com.example.backupsync.backup

import android.content.Context
import java.io.File
import java.io.IOException

class BackupExporter(context: Context) {
    private val backupDirectory = File(context.filesDir, "backups")

    @Throws(IOException::class)
    fun writeBackupFile(fileName: String, content: String): File {
        if (!backupDirectory.exists() && !backupDirectory.mkdirs()) {
            throw IOException("تعذر إنشاء مجلد النسخ الاحتياطية")
        }
        val safeName = fileName.substringAfterLast('/').substringAfterLast('\\')
        require(safeName.endsWith(".json", ignoreCase = true)) { "امتداد ملف غير صالح" }
        val destination = File(backupDirectory, safeName)
        destination.writeText(content, Charsets.UTF_8)
        return destination
    }
}
