package com.localvault.pangolock.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.localvault.pangolock.R
import com.localvault.pangolock.crypto.VaultKeyManager
import com.localvault.pangolock.data.BackupInspection
import com.localvault.pangolock.data.TransferProgress

@Composable
fun VaultSetupScreen(
    isBusy: Boolean,
    errorMessage: String?,
    transferProgress: TransferProgress?,
    pendingRestore: BackupInspection?,
    restoreError: String?,
    onCreateVault: (String) -> Unit,
    onPickRestoreBackup: () -> Unit,
    onConfirmRestore: (String) -> Unit,
    onDismissRestore: () -> Unit,
    onCancelTransfer: () -> Unit
) {
    val passwordState = rememberTextFieldState()
    val confirmState = rememberTextFieldState()
    var showPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            passwordState.clearSecure()
            confirmState.clearSecure()
        }
    }

    val passwordText = passwordState.text.toString()
    val strength = remember(passwordText) { computePasswordStrength(passwordText) }
    val strengthColor = when {
        strength < 0.35f -> VaultColors.Danger
        strength < 0.7f -> VaultColors.FileBadge
        else -> VaultColors.Primary
    }
    val strengthLabel = when {
        passwordText.isEmpty() -> ""
        strength < 0.35f -> stringResource(R.string.setup_strength_weak)
        strength < 0.7f -> stringResource(R.string.setup_strength_medium)
        else -> stringResource(R.string.setup_strength_strong)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(78.dp)
                .clip(CircleShape)
                .background(Color(0xFF060A11))
                .border(1.5.dp, VaultColors.Primary.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.42f)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = VaultColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.setup_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PrivacyPill(
                icon = Icons.Outlined.WifiOff,
                label = stringResource(R.string.setup_pill_zero_net),
                modifier = Modifier.weight(1f)
            )
            PrivacyPill(
                icon = Icons.Outlined.Lock,
                label = stringResource(R.string.setup_pill_aes),
                modifier = Modifier.weight(1f)
            )
            PrivacyPill(
                icon = Icons.Outlined.Memory,
                label = stringResource(R.string.setup_pill_ram),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        OutlinedSecureTextField(
            state = passwordState,
            label = { Text(stringResource(R.string.setup_pwd_label, VaultKeyManager.MIN_PASSWORD_LENGTH)) },
            enabled = !isBusy,
            textObfuscationMode = if (showPassword) {
                TextObfuscationMode.Visible
            } else {
                TextObfuscationMode.Hidden
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false
            ),
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = stringResource(if (showPassword) R.string.common_hide_password else R.string.common_show_password),
                        tint = VaultColors.TextSecondary
                    )
                }
            },
            colors = vaultTextFieldColors(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (passwordText.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LinearProgressIndicator(
                    progress = { strength },
                    color = strengthColor,
                    trackColor = VaultColors.SurfaceElevated,
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = strengthLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = strengthColor
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedSecureTextField(
            state = confirmState,
            label = { Text(stringResource(R.string.setup_pwd_confirm)) },
            enabled = !isBusy,
            textObfuscationMode = if (showPassword) {
                TextObfuscationMode.Visible
            } else {
                TextObfuscationMode.Hidden
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false
            ),
            colors = vaultTextFieldColors(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        val displayError = localError ?: errorMessage
        if (displayError != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = displayError,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.Danger,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        val errMinLen = stringResource(R.string.setup_err_min_len, VaultKeyManager.MIN_PASSWORD_LENGTH)
        val errMismatch = stringResource(R.string.setup_err_mismatch)
        Button(
            onClick = {
                val pwd = passwordState.text.toString()
                val confirm = confirmState.text.toString()
                when {
                    pwd.length < VaultKeyManager.MIN_PASSWORD_LENGTH -> {
                        localError = errMinLen
                    }
                    pwd != confirm -> {
                        localError = errMismatch
                    }
                    else -> {
                        localError = null
                        passwordState.clearSecure()
                        confirmState.clearSecure()
                        onCreateVault(pwd)
                    }
                }
            },
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(
                containerColor = VaultColors.Primary,
                contentColor = VaultColors.OnPrimary
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    color = VaultColors.OnPrimary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(stringResource(R.string.setup_creating))
            } else {
                Text(stringResource(R.string.setup_create_btn), style = MaterialTheme.typography.titleMedium)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onPickRestoreBackup,
            enabled = !isBusy && transferProgress == null,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Restore,
                contentDescription = null,
                tint = VaultColors.Primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.setup_restore_btn), color = VaultColors.TextPrimary)
        }

        if (transferProgress != null) {
            Spacer(modifier = Modifier.height(16.dp))
            TransferProgressCard(
                progress = transferProgress,
                onCancel = onCancelTransfer
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.setup_footer),
            style = MaterialTheme.typography.bodySmall,
            color = VaultColors.TextSecondary,
            textAlign = TextAlign.Center
        )
    }

    if (pendingRestore != null) {
        RestoreBackupDialog(
            inspection = pendingRestore,
            isBusy = isBusy,
            errorMessage = restoreError,
            onConfirm = onConfirmRestore,
            onDismiss = onDismissRestore
        )
    }
}

@Composable
internal fun RestoreBackupDialog(
    inspection: BackupInspection,
    isBusy: Boolean,
    errorMessage: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val restorePwdState = rememberTextFieldState()
    var showPwd by remember { mutableStateOf(false) }
    val hasEnoughSpace = inspection.availableLocalBytes >= inspection.totalBytes + 64L * 1024L * 1024L

    DisposableEffect(Unit) {
        onDispose { restorePwdState.clearSecure() }
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.restore_title), color = VaultColors.TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.restore_found_files, inspection.blobNodes.size, formatFileSize(inspection.totalBytes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextPrimary
                )
                Text(
                    text = stringResource(R.string.restore_available_space, formatFileSize(inspection.availableLocalBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasEnoughSpace) VaultColors.TextSecondary else VaultColors.Danger
                )
                if (!hasEnoughSpace) {
                    Text(
                        text = stringResource(R.string.restore_low_space),
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Danger
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedSecureTextField(
                    state = restorePwdState,
                    label = { Text(stringResource(R.string.restore_pwd_label)) },
                    enabled = !isBusy,
                    textObfuscationMode = if (showPwd) {
                        TextObfuscationMode.Visible
                    } else {
                        TextObfuscationMode.Hidden
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false
                    ),
                    trailingIcon = {
                        IconButton(onClick = { showPwd = !showPwd }) {
                            Icon(
                                imageVector = if (showPwd) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = VaultColors.TextSecondary
                            )
                        }
                    },
                    colors = vaultTextFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Danger
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val pwd = restorePwdState.text.toString()
                    restorePwdState.clearSecure()
                    onConfirm(pwd)
                },
                enabled = !isBusy && hasEnoughSpace && restorePwdState.text.isNotEmpty()
            ) {
                Text(stringResource(R.string.restore_btn), color = VaultColors.Primary)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy
            ) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun PrivacyPill(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(VaultColors.Surface)
            .border(1.dp, VaultColors.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VaultColors.Primary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = VaultColors.TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun vaultTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = VaultColors.Primary,
    unfocusedBorderColor = VaultColors.Border,
    focusedLabelColor = VaultColors.Primary,
    unfocusedLabelColor = VaultColors.TextSecondary,
    cursorColor = VaultColors.Primary,
    focusedTextColor = VaultColors.TextPrimary,
    unfocusedTextColor = VaultColors.TextPrimary,
    focusedContainerColor = VaultColors.Surface,
    unfocusedContainerColor = VaultColors.Surface,
    errorBorderColor = VaultColors.Danger,
    disabledTextColor = VaultColors.TextSecondary,
    disabledBorderColor = VaultColors.Border
)

private fun computePasswordStrength(password: String): Float {
    if (password.isEmpty()) return 0f
    var score = 0f
    score += (password.length.coerceAtMost(14) / 14f) * 0.5f
    if (password.any { it.isUpperCase() }) score += 0.12f
    if (password.any { it.isLowerCase() }) score += 0.08f
    if (password.any { it.isDigit() }) score += 0.15f
    if (password.any { !it.isLetterOrDigit() }) score += 0.15f
    return score.coerceIn(0.05f, 1f)
}
