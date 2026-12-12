package com.sorteragent.app.data

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * One place that knows how ShotSort gets access to shared storage on Android 10-16.
 *  - Android 10 (API 29): legacy shared storage + runtime READ/WRITE_EXTERNAL_STORAGE prompt.
 *  - Android 11+ (API 30+): "All files access" (MANAGE_EXTERNAL_STORAGE) granted on a settings screen.
 */
object StorageAccess {
    const val REQUEST_CODE = 4101

    fun hasStorageAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) && granted(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)

    /** Opens the right permission flow for this Android version. Re-check [hasStorageAccess] in onResume / onRequestPermissionsResult. */
    fun requestStorageAccess(activity: Activity, requestCode: Int = REQUEST_CODE) {
        if (Build.VERSION.SDK_INT >= 30) {
            try { activity.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${activity.packageName}"))) }
            catch (e: Exception) { activity.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
        } else {
            ActivityCompat.requestPermissions(activity,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), requestCode)
        }
    }

    /** Wording for the permission card. */
    fun explanation(): String = if (Build.VERSION.SDK_INT >= 30)
        "Allow “All files access” so ShotSort can read Screenshots/Camera, write the sorted folders and save reports in Documents/Sorter Report. Private and banking folders are never opened."
    else "Allow “Files and media” (storage) access so ShotSort can read Screenshots/Camera, write the sorted folders and save reports in Documents/Sorter Report. Private and banking folders are never opened."

    fun buttonLabel(): String = if (Build.VERSION.SDK_INT >= 30) "Open permission screen" else "Allow storage access"

    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
}
