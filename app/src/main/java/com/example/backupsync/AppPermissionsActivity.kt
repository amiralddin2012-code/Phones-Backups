package com.example.backupsync

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AppPermissionsActivity : AppCompatActivity() {
    private val requestPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshStatuses() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_permissions)
        findViewById<MaterialButton>(R.id.permissionsBackButton).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.requestContactsPermission).setOnClickListener { request(arrayOf(Manifest.permission.READ_CONTACTS)) }
        findViewById<MaterialButton>(R.id.requestImagesPermission).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 34) request(arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
            else if (Build.VERSION.SDK_INT >= 33) request(arrayOf(Manifest.permission.READ_MEDIA_IMAGES))
            else request(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
        }
        findViewById<MaterialButton>(R.id.requestVideosPermission).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 34) request(arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
            else if (Build.VERSION.SDK_INT >= 33) request(arrayOf(Manifest.permission.READ_MEDIA_VIDEO))
            else request(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
        }
        findViewById<MaterialButton>(R.id.requestAudioPermission).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) request(arrayOf(Manifest.permission.READ_MEDIA_AUDIO))
            else request(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
        }
        findViewById<MaterialButton>(R.id.requestNotificationsPermission).setOnClickListener {
            if (Build.VERSION.SDK_INT >= 33) request(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            else refreshStatuses()
        }
        findViewById<MaterialButton>(R.id.requestBatteryPermission).setOnClickListener { openBatterySettings() }
        findViewById<MaterialButton>(R.id.openAppSystemSettings).setOnClickListener { openAppSettings() }
        refreshStatuses()
    }

    override fun onResume() { super.onResume(); refreshStatuses() }

    private fun request(permissions: Array<String>) {
        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) { refreshStatuses(); return }
        requestPermissions.launch(missing.toTypedArray())
    }

    private fun setStatus(id: Int, granted: Boolean) {
        findViewById<TextView>(id).setText(if (granted) R.string.permission_granted else R.string.permission_not_granted)
    }

    private fun refreshStatuses() {
        setStatus(R.id.contactsPermissionStatus, granted(Manifest.permission.READ_CONTACTS))
        val legacy = Build.VERSION.SDK_INT <= 32
        setStatus(R.id.imagesPermissionStatus, granted(if (legacy) Manifest.permission.READ_EXTERNAL_STORAGE else Manifest.permission.READ_MEDIA_IMAGES) || (Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)))
        setStatus(R.id.videosPermissionStatus, granted(if (legacy) Manifest.permission.READ_EXTERNAL_STORAGE else Manifest.permission.READ_MEDIA_VIDEO) || (Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)))
        setStatus(R.id.audioPermissionStatus, granted(if (legacy) Manifest.permission.READ_EXTERNAL_STORAGE else Manifest.permission.READ_MEDIA_AUDIO))
        setStatus(R.id.notificationsPermissionStatus, Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS))
        val power = getSystemService(POWER_SERVICE) as PowerManager
        setStatus(R.id.batteryPermissionStatus, Build.VERSION.SDK_INT < 23 || power.isIgnoringBatteryOptimizations(packageName))
    }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun openAppSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            .onFailure { MaterialAlertDialogBuilder(this).setMessage(R.string.permission_settings_unavailable).setPositiveButton(android.R.string.ok, null).show() }
    }

    private fun openBatterySettings() {
        if (Build.VERSION.SDK_INT < 23) { refreshStatuses(); return }
        val power = getSystemService(POWER_SERVICE) as PowerManager
        if (power.isIgnoringBatteryOptimizations(packageName)) {
            MaterialAlertDialogBuilder(this).setMessage(R.string.permission_battery_already).setPositiveButton(android.R.string.ok, null).show()
            return
        }
        runCatching {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
                .onFailure { MaterialAlertDialogBuilder(this).setMessage(R.string.permission_settings_unavailable).setPositiveButton(android.R.string.ok, null).show() }
        }
    }
}
