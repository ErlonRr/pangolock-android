package com.localvault.pangolock.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.localvault.pangolock.BuildConfig
import com.localvault.pangolock.R
import com.localvault.pangolock.data.BackupInspection
import com.localvault.pangolock.data.TransferProgress
import kotlinx.coroutines.delay

@Composable
fun VaultUnlockScreen(
    isBusy: Boolean,
    errorMessage: String?,
    canUseBiometric: Boolean,
    autoPromptBiometric: Boolean,
    canCreateHiddenVault: Boolean,
    transferProgress: TransferProgress?,
    hiddenVaultError: String?,
    pendingHiddenRestore: BackupInspection?,
    hiddenRestoreError: String?,
    statusMessage: String?,
    onUnlockPassword: (String) -> Unit,
    onUnlockBiometric: () -> Unit,
    onCreateHiddenVault: (String) -> Unit,
    onClearHiddenVaultError: () -> Unit,
    onPickHiddenRestoreBackup: () -> Unit,
    onConfirmHiddenRestore: (String) -> Unit,
    onDismissHiddenRestore: () -> Unit,
    onCancelTransfer: () -> Unit,
    onConsumeStatusMessage: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val passwordState = rememberTextFieldState()
    var showPassword by remember { mutableStateOf(false) }
    var promptedOnce by remember { mutableStateOf(false) }
    var showAppInfoDialog by remember { mutableStateOf(false) }
    var showHiddenVaultDialog by remember { mutableStateOf(false) }
    var infoTapCount by remember { mutableIntStateOf(0) }
    var lastInfoTapMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        onDispose { passwordState.clearSecure() }
    }

    LaunchedEffect(canUseBiometric, autoPromptBiometric) {
        if (canUseBiometric && autoPromptBiometric && !promptedOnce) {
            promptedOnce = true
            onUnlockBiometric()
        }
    }

    LaunchedEffect(infoTapCount, lastInfoTapMs) {
        if (infoTapCount >= 5) {
            infoTapCount = 0
            showAppInfoDialog = false
            onClearHiddenVaultError()
            showHiddenVaultDialog = true
        } else if (infoTapCount == 1) {
            delay(380L)
            if (infoTapCount == 1) {
                infoTapCount = 0
                showAppInfoDialog = true
            }
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onConsumeStatusMessage()
    }

    val submitPassword = {
        val current = passwordState.text.toString()
        if (!isBusy && current.isNotEmpty()) {
            passwordState.clearSecure()
            onUnlockPassword(current)
        }
    }

    Scaffold(
        containerColor = VaultColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(VaultColors.HeroGradient)
                        .border(1.5.dp, VaultColors.Primary.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (canUseBiometric) Icons.Outlined.Fingerprint else Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = VaultColors.Primary,
                        modifier = Modifier.size(42.dp)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = VaultColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(if (canUseBiometric) R.string.unlock_subtitle_bio else R.string.unlock_subtitle_pwd),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(28.dp))

                if (canUseBiometric) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(VaultColors.AccentGradient)
                            .clickable(enabled = !isBusy, onClick = onUnlockBiometric),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Fingerprint,
                            contentDescription = null,
                            tint = VaultColors.OnPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.unlock_bio_btn),
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.OnPrimary
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = VaultColors.Border)
                        Text(
                            text = stringResource(R.string.unlock_or_pwd),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f), color = VaultColors.Border)
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                }

                OutlinedSecureTextField(
                    state = passwordState,
                    label = { Text(stringResource(R.string.unlock_pwd_label)) },
                    enabled = !isBusy,
                    textObfuscationMode = if (showPassword) {
                        TextObfuscationMode.Visible
                    } else {
                        TextObfuscationMode.RevealLastTyped
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done
                    ),
                    onKeyboardAction = { submitPassword() },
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

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Danger,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                if (canUseBiometric) {
                    OutlinedButton(
                        onClick = submitPassword,
                        enabled = !isBusy && passwordState.text.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                color = VaultColors.Primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Text(stringResource(R.string.unlock_with_pwd_btn), color = VaultColors.TextPrimary)
                        }
                    }
                } else {
                    Button(
                        onClick = submitPassword,
                        enabled = !isBusy && passwordState.text.isNotEmpty(),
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
                            Text(stringResource(R.string.unlock_busy))
                        } else {
                            Text(stringResource(R.string.unlock_btn), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }

                if (transferProgress != null) {
                    Spacer(modifier = Modifier.height(18.dp))
                    TransferProgressCard(
                        progress = transferProgress,
                        onCancel = onCancelTransfer
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastInfoTapMs > 1800L) {
                            infoTapCount = 1
                        } else {
                            infoTapCount += 1
                        }
                        lastInfoTapMs = now
                    }
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_footer, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.app_info_title),
                    tint = VaultColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }

    if (showAppInfoDialog) {
        AppInfoDialog(onDismiss = { showAppInfoDialog = false })
    }

    if (showHiddenVaultDialog) {
        HiddenVaultActionDialog(
            canCreate = canCreateHiddenVault,
            isBusy = isBusy,
            errorMessage = hiddenVaultError,
            onDismiss = {
                if (!isBusy) {
                    showHiddenVaultDialog = false
                    onClearHiddenVaultError()
                }
            },
            onCreate = onCreateHiddenVault,
            onRestoreFromBackup = {
                showHiddenVaultDialog = false
                onClearHiddenVaultError()
                onPickHiddenRestoreBackup()
            }
        )
    }

    if (pendingHiddenRestore != null) {
        RestoreBackupDialog(
            inspection = pendingHiddenRestore,
            isBusy = isBusy,
            errorMessage = hiddenRestoreError,
            onConfirm = onConfirmHiddenRestore,
            onDismiss = onDismissHiddenRestore
        )
    }
}
