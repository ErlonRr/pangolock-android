package com.localvault.pangolock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.localvault.pangolock.R
import com.localvault.pangolock.data.BackupInspection
import com.localvault.pangolock.data.DuplicateGroup
import com.localvault.pangolock.data.TransferProgress
import com.localvault.pangolock.data.VaultAuditReport
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.VaultMediaType

/**
 * Stealth-vault-safe Vault Doctor & Storage Analyzer.
 * Operates strictly on the active vault's VaultIndex (never scans blobs/ or thumbs/ globally).
 */
@Composable
fun VaultDoctorDialog(
    items: List<VaultItem>,
    thumbnailsBytes: Long,
    auditReport: VaultAuditReport?,
    duplicates: List<DuplicateGroup>,
    hasScannedDuplicates: Boolean,
    transferProgress: TransferProgress?,
    pendingBackupAudit: BackupInspection?,
    backupAuditError: String?,
    isBusy: Boolean,
    onRunQuickAudit: () -> Unit,
    onRunDeepAudit: () -> Unit,
    onPickBackupToVerify: () -> Unit,
    onConfirmBackupAudit: (String) -> Unit,
    onDismissBackupAudit: () -> Unit,
    onCleanTempFiles: () -> Unit,
    onScanDuplicates: () -> Unit,
    onDeleteDuplicateExtras: (DuplicateGroup) -> Unit,
    onGenerateMissingThumbnails: () -> Unit,
    onClearThumbnails: () -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    onCancelTransfer: () -> Unit,
    onDismiss: () -> Unit
) {
    val categoryTotals = remember(items) {
        VaultMediaType.entries.map { type ->
            val matching = items.filter { it.mediaType == type }
            Triple(type, matching.size, matching.sumOf { it.sizeBytes.coerceAtLeast(0L) })
        }.filter { it.third > 0L || it.second > 0 }
    }
    val totalPlainBytes = remember(items) { items.sumOf { it.sizeBytes.coerceAtLeast(0L) }.coerceAtLeast(1L) }
    val largestFiles = remember(items) { items.sortedByDescending { it.sizeBytes }.take(25) }
    val isTransferActive = transferProgress != null

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        HardenDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VaultColors.Background)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VaultColors.Surface)
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.common_cancel), tint = VaultColors.TextPrimary)
                }
                Icon(Icons.Outlined.HealthAndSafety, null, tint = VaultColors.Primary, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.doctor_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = VaultColors.TextPrimary
                )
            }
            HorizontalDivider(color = VaultColors.Border)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (transferProgress != null) {
                    TransferProgressCard(
                        progress = transferProgress,
                        onCancel = onCancelTransfer
                    )
                }

                // 1. Storage Breakdown
                DoctorSectionCard(
                    icon = Icons.Outlined.Storage,
                    title = stringResource(R.string.doctor_section_storage)
                ) {
                    if (categoryTotals.isEmpty()) {
                        Text(
                            text = formatFileSize(0L),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    } else {
                        categoryTotals.forEach { (type, count, bytes) ->
                            val frac = (bytes.toFloat() / totalPlainBytes.toFloat()).coerceIn(0f, 1f)
                            val barColor = when (type) {
                                VaultMediaType.VIDEO -> VaultColors.VideoBadge
                                VaultMediaType.AUDIO -> VaultColors.AudioBadge
                                VaultMediaType.IMAGE -> VaultColors.ImageBadge
                                VaultMediaType.DOCUMENT -> VaultColors.FileBadge
                                VaultMediaType.OTHER -> VaultColors.Primary
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${type.name.lowercase().replaceFirstChar { it.uppercase() }} ($count)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VaultColors.TextPrimary
                                    )
                                    Text(
                                        text = formatFileSize(bytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VaultColors.TextSecondary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = barColor,
                                    trackColor = VaultColors.SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.doctor_thumbs_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                        Text(
                            text = formatFileSize(thumbnailsBytes),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextPrimary
                        )
                    }
                }

                // 2. Integrity Audit
                DoctorSectionCard(
                    icon = Icons.Outlined.VerifiedUser,
                    title = stringResource(R.string.doctor_section_audit)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRunQuickAudit,
                            enabled = !isTransferActive,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.doctor_audit_quick), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = onRunDeepAudit,
                            enabled = !isTransferActive,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VaultColors.Primary,
                                contentColor = VaultColors.OnPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.doctor_audit_deep), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPickBackupToVerify,
                            enabled = !isTransferActive,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.doctor_audit_backup), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onCleanTempFiles,
                            enabled = !isTransferActive,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.CleaningServices, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.doctor_clean_tmp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    auditReport?.let { report ->
                        val summaryColor = when {
                            report.cancelled -> VaultColors.TextSecondary
                            report.corruptedNames.isEmpty() && report.missingCount == 0 -> VaultColors.Primary
                            else -> VaultColors.Danger
                        }
                        val summaryText = when {
                            report.cancelled -> stringResource(R.string.doctor_audit_cancelled)
                            report.corruptedNames.isEmpty() && report.missingCount == 0 ->
                                stringResource(R.string.doctor_audit_ok, report.totalChecked)
                            else -> stringResource(
                                R.string.doctor_audit_issues,
                                report.totalChecked,
                                report.okCount,
                                report.missingCount,
                                report.corruptedNames.size
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(VaultColors.SurfaceElevated)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(summaryText, style = MaterialTheme.typography.bodySmall, color = summaryColor)
                            report.corruptedNames.take(6).forEach { badName ->
                                Text("• $badName", style = MaterialTheme.typography.labelSmall, color = VaultColors.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // 3. Duplicate Finder
                DoctorSectionCard(
                    icon = Icons.Outlined.FileCopy,
                    title = stringResource(R.string.doctor_section_duplicates)
                ) {
                    OutlinedButton(
                        onClick = onScanDuplicates,
                        enabled = !isTransferActive,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.doctor_dup_scan))
                    }
                    if (hasScannedDuplicates && duplicates.isEmpty()) {
                        Text(
                            text = stringResource(R.string.doctor_dup_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Primary
                        )
                    } else {
                        duplicates.forEach { group ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(VaultColors.SurfaceElevated)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = group.items.first().name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = VaultColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(R.string.doctor_dup_group, group.items.size, formatFileSize(group.sizeBytes)),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = VaultColors.TextSecondary
                                    )
                                }
                                TextButton(onClick = { onDeleteDuplicateExtras(group) }) {
                                    Icon(Icons.Outlined.Delete, null, tint = VaultColors.Danger, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.doctor_dup_delete_extras, group.items.size - 1),
                                        color = VaultColors.Danger,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Thumbnail Maintenance
                DoctorSectionCard(
                    icon = Icons.Outlined.PhotoLibrary,
                    title = stringResource(R.string.doctor_section_thumbs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onGenerateMissingThumbnails,
                            enabled = !isTransferActive,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VaultColors.Primary,
                                contentColor = VaultColors.OnPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.doctor_thumbs_gen), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onClearThumbnails,
                            enabled = !isTransferActive,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.doctor_thumbs_clear), color = VaultColors.Danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // 5. Top 25 Largest Files
                if (largestFiles.isNotEmpty()) {
                    DoctorSectionCard(
                        icon = Icons.Outlined.Storage,
                        title = stringResource(R.string.doctor_largest_files)
                    ) {
                        largestFiles.forEach { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onOpenItem(file) }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Text(
                                    text = formatFileSize(file.sizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = VaultColors.Primary
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (pendingBackupAudit != null) {
        RestoreBackupDialog(
            inspection = pendingBackupAudit,
            isBusy = isBusy,
            errorMessage = backupAuditError,
            onConfirm = onConfirmBackupAudit,
            onDismiss = onDismissBackupAudit
        )
    }
}

@Composable
private fun DoctorSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(VaultColors.Surface)
            .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(VaultColors.PrimaryDark),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = VaultColors.Primary, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = VaultColors.TextPrimary
            )
        }
        content()
    }
}
