package com.example.voiceflow.util

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.voiceflow.service.TextInjectionAccessibilityService

data class PermissionState(
    val microphone: Boolean = false,
    /** Always true below Android 13, where the permission doesn't exist. */
    val notifications: Boolean = false,
    val overlay: Boolean = false,
    val accessibility: Boolean = false,
)

object Permissions {

    val notificationsRequired: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun current(context: Context) = PermissionState(
        microphone = hasMicrophone(context),
        notifications = hasNotifications(context),
        overlay = hasOverlay(context),
        accessibility = isAccessibilityServiceEnabled(context),
    )

    fun hasMicrophone(context: Context) = isGranted(context, Manifest.permission.RECORD_AUDIO)

    fun hasNotifications(context: Context) =
        !notificationsRequired || isGranted(context, Manifest.permission.POST_NOTIFICATIONS)

    fun hasOverlay(context: Context) = Settings.canDrawOverlays(context)

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, TextInjectionAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    fun overlaySettingsIntent(context: Context) =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    fun accessibilitySettingsIntent() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    fun appDetailsIntent(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    private fun isGranted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

fun Context.startActivitySafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Couldn't open system settings", Toast.LENGTH_SHORT).show()
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
