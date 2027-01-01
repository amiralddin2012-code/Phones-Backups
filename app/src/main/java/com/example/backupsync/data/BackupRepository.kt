package com.example.backupsync.data

import android.content.Context
import com.example.backupsync.backup.BackupExporter
import com.example.backupsync.backup.ContactsBackupManager
import com.example.backupsync.backup.MediaBackupManager
import com.example.backupsync.backup.MediaBackupType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class BackupRepository(context: Context) {
    private val contactsManager = ContactsBackupManager(context)
    private val mediaManager = MediaBackupManager(context)
    private val exporter = BackupExporter(context)

    suspend fun exportContactsJson(): File = withContext(Dispatchers.IO) {
        val contacts = contactsManager.loadContacts()
        val json = contactsManager.toJson(contacts)
        exporter.writeBackupFile("contacts_backup_${System.currentTimeMillis()}.json", json)
    }

    suspend fun exportMedia(type: MediaBackupType): File = withContext(Dispatchers.IO) {
        mediaManager.createArchive(type)
    }
}
