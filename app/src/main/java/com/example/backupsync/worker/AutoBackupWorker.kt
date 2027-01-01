package com.example.backupsync.worker

import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.backupsync.data.BackupRepository

class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        if (ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.READ_CONTACTS
            ) != PackageManager.PERMISSION_GRANTED
        ) return Result.failure()

        return try {
            val backup = BackupRepository(applicationContext).exportContactsJson()
            Result.success(androidx.work.workDataOf("backup_file" to backup.name))
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
