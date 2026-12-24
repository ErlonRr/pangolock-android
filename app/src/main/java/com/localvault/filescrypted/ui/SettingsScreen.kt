package com.localvault.filescrypted.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.localvault.filescrypted.BuildConfig
import com.localvault.filescrypted.crypto.BiometricAvailability
import com.localvault.filescrypted.crypto.VaultKeyManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    totalStorageBytes: Long,
    totalFolderCount: Int,
    totalItemCount: Int,
    isBiometricEnabled: Boolean,
    autoPromptBiometric: Boolean,
    autoLockDelaySeconds: Int,
    showThumbnails: Boolean,
    biometricAvailability: BiometricAvailability,
    biometricStatusError: String?,
    isBusy: Boolean,
    isTransferActive: Boolean,
    passwordChangeError: String?,
    passwordChangeSuccess: Boolean,
    statusMessage: String?,
    onBack: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleAutoPromptBiometric: (Boolean) -> Unit,
    onToggleShowThumbnails: (Boolean) -> Unit,
    onSelectAutoLockDelay: (Int) -> Unit,
    onOpenBiometricSettings: () -> Unit,
    onChangeMasterPassword: (String, String) -> Unit,
    onClearPasswordChangeState: () -> Unit,
    onStartEncryptedBackup: () -> Unit,
    onConsumeStatusMessage: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showChangePwdDialog by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onConsumeStatusMessage()
    }

    LaunchedEffect(passwordChangeSuccess) {
        if (passwordChangeSuccess) {
            showChangePwdDialog = false
            onClearPasswordChangeState()
        }
    }

    Scaffold(
        containerColor = VaultColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultColors.Background,
                    titleContentColor = VaultColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Indietro",
                            tint = VaultColors.TextPrimary
                        )
                    }
                },
                title = {
                    Text("Impostazioni", style = MaterialTheme.typography.titleLarge)
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SettingsSectionLabel("ACCESSO & SICUREZZA")

            // Biometric card
            val isBioAvailable = biometricAvailability is BiometricAvailability.Available
            val bioSubtitle = when (biometricAvailability) {
                is BiometricAvailability.Available -> biometricAvailability.description
                is BiometricAvailability.NotEnrolled -> "Nessuna impronta o volto registrato su Android"
                is BiometricAvailability.Unavailable -> biometricAvailability.reason
            }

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
                    SettingsIconBadge(Icons.Outlined.Fingerprint)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Sblocco biometrico",
                                style = MaterialTheme.typography.titleMedium,
                                color = VaultColors.TextPrimary
                            )
                            StatusPill(
                                text = if (isBiometricEnabled) "Attivo" else "Disattivo",
                                isActive = isBiometricEnabled
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = bioSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = isBiometricEnabled,
                        enabled = isBioAvailable || isBiometricEnabled,
                        onCheckedChange = onToggleBiometric,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = VaultColors.OnPrimary,
                            checkedTrackColor = VaultColors.Primary
                        )
                    )
                }

                if (biometricStatusError != null) {
                    Text(
                        text = biometricStatusError,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Danger,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(VaultColors.Danger.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                if (isBiometricEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(VaultColors.SurfaceElevated)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Chiedi impronta all'apertura",
                                style = MaterialTheme.typography.bodyMedium,
                                color = VaultColors.TextPrimary
                            )
                            Text(
                                text = "Mostra subito il prompt biometrico nella schermata di sblocco",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary
                            )
                        }
                        Switch(
                            checked = autoPromptBiometric,
                            onCheckedChange = onToggleAutoPromptBiometric,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = VaultColors.OnPrimary,
                                checkedTrackColor = VaultColors.Primary
                            )
                        )
                    }
                }

                if (biometricAvailability is BiometricAvailability.NotEnrolled) {
                    TextButton(onClick = onOpenBiometricSettings) {
                        Text("Apri impostazioni biometria Android", color = VaultColors.Primary)
                    }
                }
            }

            // Auto-lock delay card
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
                    SettingsIconBadge(Icons.Outlined.LockClock)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Blocco automatico in background",
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = "Quanto tempo il caveau resta sbloccato quando esci dall'app",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Immediato", 30 to "30 sec", 120 to "2 min").forEach { (seconds, label) ->
                        val selected = autoLockDelaySeconds == seconds
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectAutoLockDelay(seconds) },
                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = VaultColors.SurfaceElevated,
                                labelColor = VaultColors.TextSecondary,
                                selectedContainerColor = VaultColors.PrimaryDark,
                                selectedLabelColor = VaultColors.Primary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = VaultColors.Border,
                                selectedBorderColor = VaultColors.Primary.copy(alpha = 0.6f)
                            )
                        )
                    }
                }
            }

            // Change Master Password row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VaultColors.Surface)
                    .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
                    .clickable {
                        onClearPasswordChangeState()
                        showChangePwdDialog = true
                    }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIconBadge(Icons.Outlined.Key)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cambia Master Password",
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary
                    )
                    Text(
                        text = "Aggiorna solo la chiave di sblocco (istantaneo anche con 50 GB)",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = VaultColors.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            SettingsSectionLabel("GALLERIA & PRESTAZIONI")

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VaultColors.Surface)
                    .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIconBadge(Icons.Outlined.PhotoLibrary)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Anteprime cifrate (foto e video)",
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary
                    )
                    Text(
                        text = "Miniatura 256×256 WebP cifrata (cache RAM max 16 MB, azzerata al blocco)",
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary
                    )
                }
                Switch(
                    checked = showThumbnails,
                    onCheckedChange = onToggleShowThumbnails,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VaultColors.OnPrimary,
                        checkedTrackColor = VaultColors.Primary
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            SettingsSectionLabel("BACKUP & ARCHIVIAZIONE")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VaultColors.HeroGradient)
                    .border(1.dp, VaultColors.Primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsIconBadge(Icons.Outlined.Storage)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = formatFileSize(totalStorageBytes),
                            style = MaterialTheme.typography.titleLarge,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = "$totalFolderCount cartelle • $totalItemCount file in filesDir/vault/",
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                }
                Text(
                    text = "Backup cifrato incrementale: copia solo i file nuovi o modificati (già cifrati AES-256-GCM) su cartella locale o SSD/chiavetta USB-C.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
                Button(
                    onClick = onStartEncryptedBackup,
                    enabled = !isTransferActive,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VaultColors.Primary,
                        contentColor = VaultColors.OnPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Backup, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Avvia / Aggiorna backup cifrato")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            SettingsSectionLabel("PRIVACY & PLAYER INTERNI VERIFICATI")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VaultColors.Surface)
                    .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VerifiedRow(
                    icon = Icons.Outlined.PlayCircle,
                    title = "Player 100% interni (zero app esterne)",
                    subtitle = "Video e audio Media3 in RAM (con zoom video e inset Pixel), immagini in RAM con swipe/zoom e PDF viewer interno nativo in RAM."
                )
                VerifiedRow(
                    icon = Icons.Outlined.WifiOff,
                    title = "Permesso Internet assente",
                    subtitle = "Rimozione esplicita di INTERNET e ACCESS_NETWORK_STATE dal Manifest finale."
                )
                VerifiedRow(
                    icon = Icons.Outlined.CloudOff,
                    title = "Backup cloud Android disattivato",
                    subtitle = "allowBackup=false + esclusione esplicita di tutti i dati locali."
                )
                VerifiedRow(
                    icon = Icons.Outlined.ScreenshotMonitor,
                    title = "Protezione schermata, audio & Google OS",
                    subtitle = "FLAG_SECURE, SurfaceView.setSecure, allowAudioPlaybackCapture=false, tastiera incognito, Autofill/ContentCapture/Assistant bloccati e EmojiCompat rimosso."
                )
                VerifiedRow(
                    icon = Icons.Outlined.Key,
                    title = "Crittografia & Keystore hardware",
                    subtitle = "PBKDF2 600.000 iterazioni per nuove chiavi, AES-256-GCM autenticato, Keystore hardware (nessun fallback debole) e offuscamento R8 in release."
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Encrypted Files v${BuildConfig.VERSION_NAME} • Offline Local Vault",
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showChangePwdDialog) {
        ChangePasswordDialog(
            isBusy = isBusy,
            errorMessage = passwordChangeError,
            onDismiss = {
                if (!isBusy) {
                    showChangePwdDialog = false
                    onClearPasswordChangeState()
                }
            },
            onConfirm = onChangeMasterPassword
        )
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = VaultColors.Primary,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun SettingsIconBadge(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(VaultColors.PrimaryDark),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VaultColors.Primary,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun StatusPill(text: String, isActive: Boolean) {
    val bg = if (isActive) VaultColors.Primary.copy(alpha = 0.16f) else VaultColors.SurfaceElevated
    val fg = if (isActive) VaultColors.Primary else VaultColors.TextSecondary
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
private fun VerifiedRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VaultColors.Primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = VaultColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary
            )
        }
    }
}

@Composable
private fun ChangePasswordDialog(
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    val currentState = rememberTextFieldState()
    val newState = rememberTextFieldState()
    val confirmState = rememberTextFieldState()
    var showPasswords by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            currentState.clearSecure()
            newState.clearSecure()
            confirmState.clearSecure()
        }
    }

    val newPwdText = newState.text.toString()
    val strength = remember(newPwdText) { computeStrength(newPwdText) }
    val strengthColor = when {
        strength < 0.35f -> VaultColors.Danger
        strength < 0.7f -> VaultColors.FileBadge
        else -> VaultColors.Primary
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = { Text("Cambia Master Password", color = VaultColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedSecureTextField(
                    state = currentState,
                    label = { Text("Password attuale") },
                    enabled = !isBusy,
                    textObfuscationMode = if (showPasswords) {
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
                        IconButton(onClick = { showPasswords = !showPasswords }) {
                            Icon(
                                imageVector = if (showPasswords) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = VaultColors.TextSecondary
                            )
                        }
                    },
                    colors = vaultTextFieldColors(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedSecureTextField(
                    state = newState,
                    label = { Text("Nuova password (min. ${VaultKeyManager.MIN_PASSWORD_LENGTH} caratteri)") },
                    enabled = !isBusy,
                    textObfuscationMode = if (showPasswords) {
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (newPwdText.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { strength },
                        color = strengthColor,
                        trackColor = VaultColors.Border,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
                OutlinedSecureTextField(
                    state = confirmState,
                    label = { Text("Conferma nuova password") },
                    enabled = !isBusy,
                    textObfuscationMode = if (showPasswords) {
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Nota: cambia la chiave di sblocco senza ricifrare i file (la MVK resta invariata). I vecchi backup mantengono la vecchia password finché non li aggiorni, e la biometria andrà riattivata.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
                val displayError = localError ?: errorMessage
                if (displayError != null) {
                    Text(
                        text = displayError,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Danger
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isBusy,
                onClick = {
                    val cur = currentState.text.toString()
                    val np = newState.text.toString()
                    val cp = confirmState.text.toString()
                    when {
                        cur.isEmpty() -> localError = "Inserisci la password attuale."
                        np.length < VaultKeyManager.MIN_PASSWORD_LENGTH ->
                            localError = "La nuova password deve avere almeno ${VaultKeyManager.MIN_PASSWORD_LENGTH} caratteri."
                        np != cp -> localError = "Le nuove password non coincidono."
                        else -> {
                            localError = null
                            currentState.clearSecure()
                            newState.clearSecure()
                            confirmState.clearSecure()
                            onConfirm(cur, np)
                        }
                    }
                }
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = VaultColors.Primary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Text("Salva", color = VaultColors.Primary)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("Annulla", color = VaultColors.TextSecondary)
            }
        }
    )
}

private fun computeStrength(password: String): Float {
    if (password.isEmpty()) return 0f
    var score = (password.length.coerceAtMost(14) / 14f) * 0.5f
    if (password.any { it.isUpperCase() }) score += 0.12f
    if (password.any { it.isLowerCase() }) score += 0.08f
    if (password.any { it.isDigit() }) score += 0.15f
    if (password.any { !it.isLetterOrDigit() }) score += 0.15f
    return score.coerceIn(0.05f, 1f)
}
