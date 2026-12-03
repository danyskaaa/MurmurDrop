package com.example.voiceflow.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.LiquidReveal
import com.example.voiceflow.ui.drop.DropButton
import com.example.voiceflow.ui.drop.DropButtonKind
import com.example.voiceflow.ui.drop.DropIcon
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.util.PermissionState
import com.example.voiceflow.util.Permissions
import com.example.voiceflow.util.findActivity
import com.example.voiceflow.util.startActivitySafely

/**
 * Permissions & services. Status lives in the subtitle ("Allowed" / "Tap to allow"); missing ones
 * are one-tap shortcuts marked with a chevron. No per-row chips.
 */
@Composable
fun PermissionsGroup(
    permissions: PermissionState,
    serviceRunning: Boolean,
    canStartService: Boolean,
    onServiceToggle: (Boolean) -> Unit,
    onPermissionResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var micAsked by rememberSaveable { mutableStateOf(false) }
    var notificationsAsked by rememberSaveable { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        onPermissionResult()
    }
    val notificationsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        onPermissionResult()
    }

    // After a denial with "don't ask again", the system dialog no longer appears:
    // send the user to App info instead of a silent no-op.
    fun requestRuntime(permission: String, alreadyAsked: Boolean, markAsked: () -> Unit, launch: () -> Unit) {
        val activity = context.findActivity()
        val permanentlyDenied = alreadyAsked && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        if (permanentlyDenied) {
            context.startActivitySafely(Permissions.appDetailsIntent(context))
        } else {
            markAsked()
            launch()
        }
    }

    SettingsGroup(title = "Permissions & services", modifier = modifier) {
        item {
            PermissionRow(Icons.Outlined.Mic, "Microphone", permissions.microphone) {
                requestRuntime(Manifest.permission.RECORD_AUDIO, micAsked, { micAsked = true }) {
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
        if (Permissions.notificationsRequired) {
            item {
                PermissionRow(Icons.Outlined.Notifications, "Notifications", permissions.notifications) {
                    requestRuntime(Manifest.permission.POST_NOTIFICATIONS, notificationsAsked, { notificationsAsked = true }) {
                        notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
        }
        item {
            PermissionRow(Icons.Outlined.Layers, "Display over other apps", permissions.overlay) {
                context.startActivitySafely(Permissions.overlaySettingsIntent(context))
            }
        }
        item {
            Column {
                PermissionRow(Icons.Outlined.AccessibilityNew, "Accessibility service", permissions.accessibility) {
                    context.startActivitySafely(Permissions.accessibilitySettingsIntent())
                }
                LiquidReveal(!permissions.accessibility && Permissions.notificationsRequired) {
                    Column {
                        DropText(
                            text = "Greyed out (\"Restricted setting\")? App info → ⋮ → Allow restricted settings.",
                            style = Drop.type.small,
                            color = Drop.colors.inkSoft,
                            modifier = Modifier.padding(start = RowTextInset, end = RowPadding),
                        )
                        DropButton(
                            "Open App info",
                            onClick = { context.startActivitySafely(Permissions.appDetailsIntent(context)) },
                            kind = DropButtonKind.Quiet,
                            modifier = Modifier.padding(start = RowTextInset - 14.dp, bottom = 4.dp),
                        )
                    }
                }
            }
        }
        item {
            // Status only (the main switch is the top pill); tapping starts it when it's stopped.
            SettingsRow(
                icon = Icons.Outlined.PowerSettingsNew,
                title = "Foreground service",
                subtitle = when {
                    serviceRunning -> "Running"
                    canStartService -> "Stopped · tap to start"
                    else -> "Needs Microphone and Display over other apps"
                },
                onClick = if (!serviceRunning && canStartService) ({ onServiceToggle(true) }) else null,
            )
        }
    }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, granted: Boolean, onGrant: () -> Unit) {
    SettingsRow(
        icon = icon,
        title = title,
        subtitle = if (granted) "Allowed" else "Not allowed · tap to allow",
        subtitleColor = if (granted) Drop.colors.inkSoft else Drop.colors.danger,
        onClick = if (granted) null else onGrant,
        trailing = if (granted) {
            null
        } else {
            {
                DropIcon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Drop.colors.inkSoft,
                )
            }
        },
    )
}
