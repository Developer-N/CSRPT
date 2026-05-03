package ir.namoo.religiousprayers.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LiveHelp
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.byagowi.persiancalendar.R
import com.byagowi.persiancalendar.ui.common.ScrollShadow
import com.byagowi.persiancalendar.utils.logException
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import ir.namoo.commons.utils.appPrefsLite

private const val PREF_XIAOMI_PERMISSION_CONFIRMED = "xiaomi_manual_athan_permission_confirmed"

private enum class FixAthanStatus {
    Done,
    NeedsAction,
    Recommended,
    ManualCheck,
}

private fun isXiaomiFamilyDevice(): Boolean {
    val manufacturer = Build.MANUFACTURER.lowercase()
    val brand = Build.BRAND.lowercase()
    return manufacturer in setOf("xiaomi", "redmi", "poco") ||
        brand in setOf("xiaomi", "redmi", "poco")
}

private fun Context.openAppDetailsSettings() {
    runCatching {
        startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:$packageName".toUri(),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure(logException)
}

private fun Context.openSettingsWithFallback(intent: Intent) {
    runCatching {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        logException(it)
        openAppDetailsSettings()
    }
}

@SuppressLint("BatteryLife")
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun HelpFixAthanProblemDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val phoneStatePermission =
        rememberPermissionState(permission = Manifest.permission.READ_PHONE_STATE)


    var isPhoneStateGranted by remember { mutableStateOf(false) }
    var isShowOverlayGranted by remember { mutableStateOf(false) }
    var isPostNotificationGranted by remember { mutableStateOf(false) }
    var isIgnoringBatteryOptimizations by remember { mutableStateOf(false) }
    var showAlarmManagerDialog by remember { mutableStateOf(false) }
    var isXiaomiDevice by remember { mutableStateOf(false) }
    var isXiaomiPermissionConfirmed by remember { mutableStateOf(false) }

    val postNotificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        isPostNotificationGranted = isGranted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> {}
                Lifecycle.Event.ON_START -> {}
                Lifecycle.Event.ON_RESUME -> {
                    isXiaomiDevice = isXiaomiFamilyDevice()
                    isXiaomiPermissionConfirmed =
                        context.appPrefsLite.getBoolean(PREF_XIAOMI_PERMISSION_CONFIRMED, false)

                    isPhoneStateGranted = phoneStatePermission.status.isGranted

                    isShowOverlayGranted = Settings.canDrawOverlays(context)

                    isPostNotificationGranted =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ActivityCompat.checkSelfPermission(
                            context, Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                        else true

                    isIgnoringBatteryOptimizations = runCatching {
                        context.getSystemService<PowerManager>()
                            ?.isIgnoringBatteryOptimizations(context.applicationContext.packageName)
                    }.onFailure(logException).getOrNull() == true

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val alarmManager = context.getSystemService<AlarmManager>()
                        alarmManager?.let {
                            showAlarmManagerDialog = !it.canScheduleExactAlarms()
                        }
                    } else showAlarmManagerDialog = false
                }

                Lifecycle.Event.ON_PAUSE -> {}
                Lifecycle.Event.ON_STOP -> {}
                Lifecycle.Event.ON_DESTROY -> {}
                Lifecycle.Event.ON_ANY -> {}
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val pendingRequiredCount = listOf(
        !isIgnoringBatteryOptimizations,
        showAlarmManagerDialog,
    ).count { it }
    val pendingRecommendedCount = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isPostNotificationGranted) {
            add(Unit)
        }
        if (!isShowOverlayGranted) add(Unit)
        if (!isPhoneStateGranted) add(Unit)
    }.size
    val pendingManualCount = if (isXiaomiDevice && !isXiaomiPermissionConfirmed) 1 else 0
    val summaryText = if (
        pendingRequiredCount == 0 &&
        pendingRecommendedCount == 0 &&
        pendingManualCount == 0
    ) {
        stringResource(id = R.string.help_fix_athan_summary_ready)
    } else {
        stringResource(
            id = R.string.help_fix_athan_summary_counts,
            pendingRequiredCount,
            pendingRecommendedCount,
            pendingManualCount,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(id = R.string.close),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Default.LiveHelp, contentDescription = null,
            )
        },
        text = {
            val scrollState = rememberScrollState()
            Box {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(state = scrollState),
                ) {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        text = stringResource(id = R.string.help_fix_athan_problems_msg),
                        style = TextStyle.Default.copy(hyphens = Hyphens.Auto),
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                    ) {
                        Text(
                            modifier = Modifier.padding(12.dp),
                            text = summaryText,
                            color = when {
                                pendingRequiredCount > 0 -> MaterialTheme.colorScheme.error
                                pendingRecommendedCount > 0 || pendingManualCount > 0 -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.primary
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    FixAthanItem(
                        icon = Icons.Default.BatteryStd,
                        title = stringResource(id = R.string.battery_optimization_title),
                        subtitle = stringResource(id = R.string.battery_optimization_msg),
                        status = if (isIgnoringBatteryOptimizations) {
                            FixAthanStatus.Done
                        } else {
                            FixAthanStatus.NeedsAction
                        },
                        statusLabel = stringResource(
                            id = if (isIgnoringBatteryOptimizations) {
                                R.string.fix_athan_status_ready
                            } else {
                                R.string.fix_athan_status_needs_action
                            },
                        ),
                        actionLabel = stringResource(id = R.string.fix_athan_action_open_settings),
                        onAction = {
                            context.openSettingsWithFallback(
                                Intent().apply {
                                    action = Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                                    data = "package:${context.packageName}".toUri()
                                },
                            )
                        },
                    )

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) FixAthanItem(
                        icon = Icons.Default.Notifications,
                        title = stringResource(id = R.string.post_notification_permission_title),
                        subtitle = stringResource(id = R.string.post_notification_permission_msg),
                        status = if (isPostNotificationGranted) {
                            FixAthanStatus.Done
                        } else {
                            FixAthanStatus.Recommended
                        },
                        statusLabel = stringResource(
                            id = if (isPostNotificationGranted) {
                                R.string.fix_athan_status_ready
                            } else {
                                R.string.fix_athan_status_recommended
                            },
                        ),
                        actionLabel = stringResource(id = R.string.fix_athan_action_request_permission),
                        onAction = {
                            postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                    )
                    FixAthanItem(
                        icon = Icons.Default.Layers,
                        title = stringResource(id = R.string.show_overly_permission_title),
                        subtitle = stringResource(id = R.string.show_overly_permission_msg),
                        status = if (isShowOverlayGranted) {
                            FixAthanStatus.Done
                        } else {
                            FixAthanStatus.Recommended
                        },
                        statusLabel = stringResource(
                            id = if (isShowOverlayGranted) {
                                R.string.fix_athan_status_ready
                            } else {
                                R.string.fix_athan_status_recommended
                            },
                        ),
                        actionLabel = stringResource(id = R.string.fix_athan_action_open_settings),
                        onAction = {
                            context.openSettingsWithFallback(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                },
                            )
                        },
                    )
                    FixAthanItem(
                        icon = Icons.Default.Phone,
                        title = stringResource(id = R.string.phone_state_permission_title),
                        subtitle = stringResource(id = R.string.phone_state_permission_msg),
                        status = if (isPhoneStateGranted) {
                            FixAthanStatus.Done
                        } else {
                            FixAthanStatus.Recommended
                        },
                        statusLabel = stringResource(
                            id = if (isPhoneStateGranted) {
                                R.string.fix_athan_status_ready
                            } else {
                                R.string.fix_athan_status_recommended
                            },
                        ),
                        actionLabel = stringResource(id = R.string.fix_athan_action_request_permission),
                        onAction = { phoneStatePermission.launchPermissionRequest() },
                    )
                    FixAthanItem(
                        icon = Icons.Default.Alarm,
                        title = stringResource(id = R.string.alarm_reminders),
                        subtitle = stringResource(id = R.string.schedule_permission_message),
                        status = if (showAlarmManagerDialog) {
                            FixAthanStatus.NeedsAction
                        } else {
                            FixAthanStatus.Done
                        },
                        statusLabel = stringResource(
                            id = if (showAlarmManagerDialog) {
                                R.string.fix_athan_status_needs_action
                            } else {
                                R.string.fix_athan_status_ready
                            },
                        ),
                        actionLabel = stringResource(id = R.string.fix_athan_action_open_settings),
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                context.openSettingsWithFallback(
                                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    },
                                )
                            }
                        },
                    )

                    if (isXiaomiDevice) FixAthanItem(
                        icon = Icons.AutoMirrored.Default.OpenInNew,
                        title = stringResource(id = R.string.xiaomi_background_popup_permission_title),
                        subtitle = stringResource(id = R.string.xiaomi_background_popup_permission_msg),
                        status = if (isXiaomiPermissionConfirmed) {
                            FixAthanStatus.Done
                        } else {
                            FixAthanStatus.ManualCheck
                        },
                        statusLabel = stringResource(
                            id = if (isXiaomiPermissionConfirmed) {
                                R.string.fix_athan_status_ready
                            } else {
                                R.string.fix_athan_status_manual_check
                            },
                        ),
                        actionLabel = stringResource(id = R.string.fix_athan_action_open_settings),
                        onAction = {
                            context.openSettingsWithFallback(
                                Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                                    putExtra("extra_pkgname", context.packageName)
                                },
                            )
                        },
                        secondaryActionLabel = stringResource(
                            id = if (isXiaomiPermissionConfirmed) {
                                R.string.fix_athan_action_mark_unchecked
                            } else {
                                R.string.fix_athan_action_mark_checked
                            }
                        ),
                        onSecondaryAction = {
                            val newValue = !isXiaomiPermissionConfirmed
                            isXiaomiPermissionConfirmed = newValue
                            context.appPrefsLite.edit {
                                putBoolean(PREF_XIAOMI_PERMISSION_CONFIRMED, newValue)
                            }
                        },
                    )

                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        onClick = {
                            context.openAppDetailsSettings()
                        },
                    ) {
                        Text(
                            modifier = Modifier.padding(12.dp),
                            text = stringResource(id = R.string.other_checks),
                            style = TextStyle.Default.copy(hyphens = Hyphens.Auto),
                        )
                    }

                }//end of column
                ScrollShadow(scrollState = scrollState)
            }
        },
    )//end of AlertDialog
}

@Composable
private fun FixAthanItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    status: FixAthanStatus,
    statusLabel: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val rotate = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f, label = "Rotation",
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium,
        ),
    )
    val statusColor = when (status) {
        FixAthanStatus.Done -> MaterialTheme.colorScheme.primary
        FixAthanStatus.NeedsAction -> MaterialTheme.colorScheme.error
        FixAthanStatus.Recommended -> MaterialTheme.colorScheme.tertiary
        FixAthanStatus.ManualCheck -> MaterialTheme.colorScheme.secondary
    }
    val backgroundColor = when (status) {
        FixAthanStatus.Done -> MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
        FixAthanStatus.NeedsAction -> MaterialTheme.colorScheme.error.copy(alpha = 0.1f)
        FixAthanStatus.Recommended -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f)
        FixAthanStatus.ManualCheck -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f)
    }
    val statusIcon = when (status) {
        FixAthanStatus.Done -> Icons.Default.CheckCircle
        FixAthanStatus.NeedsAction -> Icons.Default.Warning
        FixAthanStatus.Recommended,
        FixAthanStatus.ManualCheck,
        -> Icons.Default.Info
    }
    Column(
        modifier = modifier
            .padding(4.dp)
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring())
            .border(
                border = BorderStroke(width = 1.dp, color = statusColor),
                shape = MaterialTheme.shapes.large,
            )
            .background(
                color = backgroundColor,
                shape = MaterialTheme.shapes.large,
            ),
        horizontalAlignment = Alignment.Start,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(28.dp),
                imageVector = icon,
                contentDescription = title,
                tint = statusColor,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = statusLabel,
                    color = statusColor,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Icon(
                imageVector = statusIcon,
                contentDescription = null,
                tint = statusColor,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                TextButton(onClick = onSecondaryAction) {
                    Text(text = secondaryActionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
            TextButton(
                onClick = { expanded = !expanded },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Text(text = stringResource(id = R.string.more), fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.padding(4.dp))
                Icon(
                    modifier = Modifier.rotate(rotate.value),
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = null,
                )
            }
            TextButton(
                onClick = onAction,
                colors = ButtonDefaults.textButtonColors(contentColor = statusColor),
            ) {
                Text(text = actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
        AnimatedVisibility(visible = expanded) {
            Text(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                text = subtitle,
                textAlign = TextAlign.Justify,
            )
        }
    }
}
