package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppPreferences
import com.example.sync.SyncPhase
import com.example.sync.SyncTargetState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.CloudAuthUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CloudBackupSettingsCard(
    preferences: AppPreferences,
    authState: CloudAuthUiState,
    cloudState: SyncTargetState,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onSyncNowClick: () -> Unit,
    onAutoSyncChange: (Boolean) -> Unit,
    onIncludePhotosChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Cloud Backup",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.primary,
                )
                if (authState.isSignedIn) {
                    SyncStatusPill(phase = cloudState.phase)
                }
            }

            if (!authState.isSignedIn) {
                Text(
                    text = "Keep your vault private on-device, or optionally sign in with Google to back up notes, custom templates, and compressed photo attachments to the cloud.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
                authState.authError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.error,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = onSignInClick,
                    enabled = !authState.isSigningIn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("cloud_sign_in_button"),
                ) {
                    if (authState.isSigningIn) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.CloudQueue,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Sign in with Google")
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = authState.displayName?.takeIf { it.isNotBlank() } ?: "Google Account",
                            style = MaterialTheme.typography.labelLarge,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!authState.email.isNullOrBlank()) {
                            Text(
                                text = authState.email,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.5.sp,
                                ),
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val lastLabel = if (preferences.lastCloudSyncAt > 0L) {
                            "Last sync: ${formatSyncTime(preferences.lastCloudSyncAt)}"
                        } else {
                            "Not synced yet"
                        }
                        Text(
                            text = lastLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                        )
                        if (cloudState.statusText.isNotBlank() && cloudState.phase != SyncPhase.SYNCING) {
                            Text(
                                text = cloudState.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = when (cloudState.phase) {
                                    SyncPhase.ERROR -> colorScheme.error
                                    SyncPhase.CONFLICT -> colorScheme.tertiary
                                    else -> colorScheme.primary
                                },
                            )
                        } else if (preferences.lastCloudSyncSummary.isNotBlank() && cloudState.phase == SyncPhase.IDLE) {
                            Text(
                                text = preferences.lastCloudSyncSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = cloudState.phase == SyncPhase.SYNCING) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        if (cloudState.statusText.isNotBlank()) {
                            Text(
                                text = cloudState.statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary,
                            )
                        }
                    }
                }

                SyncSwitchRow(
                    title = "Auto-sync on open & save",
                    subtitle = "Quietly sync changes when you open Draftpad or finish editing",
                    checked = preferences.cloudAutoSync,
                    onCheckedChange = onAutoSyncChange,
                    tag = "cloud_auto_sync_switch",
                )
                SyncSwitchRow(
                    title = "Include compressed photos",
                    subtitle = "Uploads compact JPEG chunks into Firestore (originals stay local)",
                    checked = preferences.cloudIncludePhotos,
                    onCheckedChange = onIncludePhotosChange,
                    tag = "cloud_include_photos_switch",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onSyncNowClick,
                        enabled = cloudState.phase != SyncPhase.SYNCING,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cloud_sync_now_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Sync now")
                    }
                    OutlinedButton(
                        onClick = onSignOutClick,
                        enabled = cloudState.phase != SyncPhase.SYNCING,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("cloud_sign_out_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Logout,
                            contentDescription = "Sign out of Cloud Backup",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Sign out")
                    }
                }
            }
        }
    }
}

@Composable
fun SyncthingSettingsCard(
    preferences: AppPreferences,
    syncthingState: SyncTargetState,
    onConnectFolderClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onSyncNowClick: () -> Unit,
    onAutoSyncChange: (Boolean) -> Unit,
    onIncludeAttachmentsChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isConnected = preferences.syncthingTreeUri.isNotBlank()

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Syncthing Folder Sync",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.primary,
                )
                if (isConnected) {
                    SyncStatusPill(phase = syncthingState.phase)
                }
            }

            if (!isConnected) {
                Text(
                    text = "Two-way sync Markdown notes, _templates/, and _attachments/ with a folder managed by Syncthing or Syncthing-Fork—no broad storage permissions required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onConnectFolderClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("syncthing_connect_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Connect Syncthing folder")
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = preferences.syncthingTreeLabel.ifBlank { "Connected Folder" },
                            style = MaterialTheme.typography.labelLarge,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val lastLabel = if (preferences.lastSyncthingSyncAt > 0L) {
                            "Last sync: ${formatSyncTime(preferences.lastSyncthingSyncAt)}"
                        } else {
                            "Not synced yet"
                        }
                        Text(
                            text = lastLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                        )
                        if (syncthingState.statusText.isNotBlank() && syncthingState.phase != SyncPhase.SYNCING) {
                            Text(
                                text = syncthingState.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = when (syncthingState.phase) {
                                    SyncPhase.ERROR -> colorScheme.error
                                    SyncPhase.CONFLICT -> colorScheme.tertiary
                                    else -> colorScheme.primary
                                },
                            )
                        } else if (preferences.lastSyncthingSyncSummary.isNotBlank() && syncthingState.phase == SyncPhase.IDLE) {
                            Text(
                                text = preferences.lastSyncthingSyncSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = syncthingState.phase == SyncPhase.SYNCING) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        if (syncthingState.statusText.isNotBlank()) {
                            Text(
                                text = syncthingState.statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary,
                            )
                        }
                    }
                }

                SyncSwitchRow(
                    title = "Auto-sync on open & save",
                    subtitle = "Pulls remote updates on open and writes edits after saving",
                    checked = preferences.syncthingAutoSync,
                    onCheckedChange = onAutoSyncChange,
                    tag = "syncthing_auto_sync_switch",
                )
                SyncSwitchRow(
                    title = "Sync photo attachments",
                    subtitle = "Mirror field photos under _attachments/ in your shared folder",
                    checked = preferences.syncthingIncludeAttachments,
                    onCheckedChange = onIncludeAttachmentsChange,
                    tag = "syncthing_attachments_switch",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onSyncNowClick,
                        enabled = syncthingState.phase != SyncPhase.SYNCING,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("syncthing_sync_now_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Sync now")
                    }
                    OutlinedButton(
                        onClick = onConnectFolderClick,
                        enabled = syncthingState.phase != SyncPhase.SYNCING,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("syncthing_change_folder_button"),
                    ) {
                        Text("Change")
                    }
                }
                TextButton(
                    onClick = onDisconnectClick,
                    enabled = syncthingState.phase != SyncPhase.SYNCING,
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("syncthing_disconnect_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LinkOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Disconnect folder")
                }
            }
        }
    }
}

@Composable
fun SyncStatusPill(
    phase: SyncPhase,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val (label, bg, fg) = when (phase) {
        SyncPhase.SYNCING -> Triple("Syncing", colorScheme.primaryContainer, colorScheme.onPrimaryContainer)
        SyncPhase.UP_TO_DATE -> Triple("Synced", colorScheme.secondaryContainer, colorScheme.onSecondaryContainer)
        SyncPhase.WAITING_OFFLINE -> Triple("Offline", colorScheme.surfaceContainerHighest, colorScheme.onSurfaceVariant)
        SyncPhase.CONFLICT -> Triple("Conflict", colorScheme.tertiaryContainer, colorScheme.onTertiaryContainer)
        SyncPhase.ERROR -> Triple("Needs check", colorScheme.errorContainer, colorScheme.onErrorContainer)
        SyncPhase.IDLE -> Triple("Ready", colorScheme.surfaceContainerHigh, colorScheme.onSurfaceVariant)
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
            ),
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun LibrarySyncStatusButton(
    cloudState: SyncTargetState,
    syncthingState: SyncTargetState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isSyncing = cloudState.phase == SyncPhase.SYNCING || syncthingState.phase == SyncPhase.SYNCING
    val hasError = cloudState.phase == SyncPhase.ERROR || syncthingState.phase == SyncPhase.ERROR
    val hasConflict = cloudState.phase == SyncPhase.CONFLICT || syncthingState.phase == SyncPhase.CONFLICT
    val isOffline = cloudState.phase == SyncPhase.WAITING_OFFLINE && syncthingState.phase != SyncPhase.UP_TO_DATE

    val infinite = rememberInfiniteTransition(label = "sync_spin")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "sync_angle",
    )

    IconButton(
        onClick = onClick,
        modifier = modifier.testTag("library_sync_status_button"),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = when {
                    hasError -> Icons.Outlined.SyncProblem
                    isOffline -> Icons.Outlined.CloudOff
                    isSyncing -> Icons.Outlined.Sync
                    else -> Icons.Outlined.CloudDone
                },
                contentDescription = when {
                    isSyncing -> "Sync in progress"
                    hasError -> "Sync needs attention"
                    hasConflict -> "Sync conflict detected"
                    else -> "Sync status"
                },
                tint = when {
                    hasError -> colorScheme.error
                    hasConflict -> colorScheme.tertiary
                    isSyncing -> colorScheme.primary
                    else -> colorScheme.onSurfaceVariant
                },
                modifier = if (isSyncing) Modifier.rotate(angle) else Modifier,
            )
            if (hasConflict || hasError) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (hasError) colorScheme.error else colorScheme.tertiary),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSyncSheet(
    preferences: AppPreferences,
    isCloudSignedIn: Boolean,
    cloudState: SyncTargetState,
    syncthingState: SyncTargetState,
    onSyncAllNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colorScheme = MaterialTheme.colorScheme
    val isSyncthingConnected = preferences.syncthingTreeUri.isNotBlank()
    val isSyncing = cloudState.phase == SyncPhase.SYNCING || syncthingState.phase == SyncPhase.SYNCING

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Sync Status",
                style = MaterialTheme.typography.headlineSmall,
                color = colorScheme.onSurface,
            )
            if (isCloudSignedIn) {
                QuickSyncRow(
                    title = "Cloud Backup",
                    subtitle = cloudState.statusText.ifBlank { preferences.lastCloudSyncSummary.ifBlank { "Ready" } },
                    phase = cloudState.phase,
                    timeMs = preferences.lastCloudSyncAt,
                )
            }
            if (isSyncthingConnected) {
                QuickSyncRow(
                    title = "Syncthing · ${preferences.syncthingTreeLabel.ifBlank { "Folder" }}",
                    subtitle = syncthingState.statusText.ifBlank { preferences.lastSyncthingSyncSummary.ifBlank { "Ready" } },
                    phase = syncthingState.phase,
                    timeMs = preferences.lastSyncthingSyncAt,
                )
            }
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onSyncAllNow,
                    enabled = !isSyncing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("quick_sync_now_button"),
                ) {
                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSyncing) "Syncing…" else "Sync now")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("quick_sync_settings_button"),
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Settings")
                }
            }
        }
    }
}

@Composable
private fun QuickSyncRow(
    title: String,
    subtitle: String,
    phase: SyncPhase,
    timeMs: Long,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                SyncStatusPill(phase = phase)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (timeMs > 0L) {
                Text(
                    text = "Updated ${formatSyncTime(timeMs)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun ConflictBadgePill(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = "Conflict copy",
                modifier = Modifier.size(11.dp),
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                text = "Conflict",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

@Composable
private fun SyncSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

private fun formatSyncTime(epochMs: Long): String =
    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(epochMs))
