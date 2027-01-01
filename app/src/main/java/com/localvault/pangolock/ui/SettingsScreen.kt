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
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Vibration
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.localvault.pangolock.BuildConfig
import com.localvault.pangolock.R
import com.localvault.pangolock.crypto.BiometricAvailability
import com.localvault.pangolock.crypto.VaultKeyManager
import com.localvault.pangolock.data.BackupInspection
import com.localvault.pangolock.data.DeleteAfterImportPolicy
import com.localvault.pangolock.data.FailedUnlockEvent
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    totalStorageBytes: Long,
    totalFolderCount: Int,
    totalItemCount: Int,
    isPrimaryVault: Boolean,
    failedUnlockLog: List<FailedUnlockEvent>,
    canCreateHiddenVault: Boolean,
    isBiometricEnabled: Boolean,
    autoPromptBiometric: Boolean,
    autoLockDelaySeconds: Int,
    readingKeepScreenSeconds: Int,
    fastScrollOnLeft: Boolean,
    panicShakeLock: Boolean,
    deleteAfterImportPolicy: DeleteAfterImportPolicy,
    showThumbnails: Boolean,
    selectedLanguageTag: String?,
    biometricAvailability: BiometricAvailability,
    biometricStatusError: String?,
    isBusy: Boolean,
    isTransferActive: Boolean,
    passwordChangeError: String?,
    passwordChangeSuccess: Boolean,
    hiddenVaultError: String?,
    deleteVaultError: String?,
    pendingHiddenRestore: BackupInspection?,
    hiddenRestoreError: String?,
    statusMessage: String?,
    onBack: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleAutoPromptBiometric: (Boolean) -> Unit,
    onToggleShowThumbnails: (Boolean) -> Unit,
    onSelectLanguage: (String?) -> Unit,
    onSelectAutoLockDelay: (Int) -> Unit,
    onSelectReadingKeepScreen: (Int) -> Unit,
    onSelectFastScrollOnLeft: (Boolean) -> Unit,
    onTogglePanicShakeLock: (Boolean) -> Unit,
    onSelectDeleteAfterImportPolicy: (DeleteAfterImportPolicy) -> Unit,
    onOpenBiometricSettings: () -> Unit,
    onChangeMasterPassword: (String, String) -> Unit,
    onClearPasswordChangeState: () -> Unit,
    onStartEncryptedBackup: () -> Unit,
    onOpenVaultDoctor: () -> Unit,
    onClearFailedUnlockLog: () -> Unit,
    onCreateHiddenVault: (String) -> Unit,
    onClearHiddenVaultError: () -> Unit,
    onPickHiddenRestoreBackup: () -> Unit,
    onConfirmHiddenRestore: (String) -> Unit,
    onDismissHiddenRestore: () -> Unit,
    onDeleteSecondaryVault: (String) -> Unit,
    onClearDeleteVaultError: () -> Unit,
    onConsumeStatusMessage: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showChangePwdDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showAppInfoDialog by remember { mutableStateOf(false) }
    var showFailedLogDialog by remember { mutableStateOf(false) }
    var showHiddenVaultDialog by remember { mutableStateOf(false) }
    var showDeleteVaultDialog by remember { mutableStateOf(false) }
    var infoTapCount by remember { mutableIntStateOf(0) }
    var lastInfoTapMs by remember { mutableLongStateOf(0L) }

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
                            contentDescription = stringResource(R.string.common_back),
                            tint = VaultColors.TextPrimary
                        )
                    }
                },
                title = {
                    Text(stringResource(R.string.common_settings), style = MaterialTheme.typography.titleLarge)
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
            SettingsSectionLabel(stringResource(R.string.settings_section_security))

            // Biometric card — strictly available ONLY for the primary vault.
            if (isPrimaryVault) {
                val isBioAvailable = biometricAvailability is BiometricAvailability.Available
                val bioSubtitle = when (biometricAvailability) {
                    is BiometricAvailability.Available -> biometricAvailability.description
                    is BiometricAvailability.NotEnrolled -> stringResource(R.string.settings_bio_not_enrolled)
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
                                    text = stringResource(R.string.settings_bio_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = VaultColors.TextPrimary
                                )
                                StatusPill(
                                    text = stringResource(if (isBiometricEnabled) R.string.settings_status_on else R.string.settings_status_off),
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
                            colors = vaultSwitchColors()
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
                                    text = stringResource(R.string.settings_bio_auto_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VaultColors.TextPrimary
                                )
                                Text(
                                    text = stringResource(R.string.settings_bio_auto_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VaultColors.TextSecondary
                                )
                            }
                            Switch(
                                checked = autoPromptBiometric,
                                onCheckedChange = onToggleAutoPromptBiometric,
                                colors = vaultSwitchColors()
                            )
                        }
                    }

                    if (biometricAvailability is BiometricAvailability.NotEnrolled) {
                        TextButton(onClick = onOpenBiometricSettings) {
                            Text(stringResource(R.string.settings_bio_open_android), color = VaultColors.Primary)
                        }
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
                            text = stringResource(R.string.settings_autolock_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_autolock_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to stringResource(R.string.settings_autolock_immediate),
                        30 to stringResource(R.string.settings_autolock_30s),
                        120 to stringResource(R.string.settings_autolock_2m)
                    ).forEach { (seconds, label) ->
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

            // Reading screen-on tolerance card (bounded inactivity timer for PDF/Docs; video always wakes while playing)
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
                    SettingsIconBadge(Icons.AutoMirrored.Outlined.MenuBook)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.settings_reading_wake_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_reading_wake_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to stringResource(R.string.settings_reading_wake_system),
                        120 to stringResource(R.string.settings_autolock_2m),
                        180 to stringResource(R.string.settings_reading_wake_3m)
                    ).forEach { (seconds, label) ->
                        val selected = readingKeepScreenSeconds == seconds
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectReadingKeepScreen(seconds) },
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

            // Fast-scroll bar side card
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
                    SettingsIconBadge(Icons.Outlined.SwapHoriz)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.settings_fastscroll_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_fastscroll_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        false to stringResource(R.string.settings_fastscroll_right),
                        true to stringResource(R.string.settings_fastscroll_left)
                    ).forEach { (onLeft, label) ->
                        val selected = fastScrollOnLeft == onLeft
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectFastScrollOnLeft(onLeft) },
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

            // Panic shake-to-lock card (opt-in, off by default)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VaultColors.Surface)
                    .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIconBadge(Icons.Outlined.Vibration)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_panic_shake_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.settings_panic_shake_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary
                    )
                }
                Switch(
                    checked = panicShakeLock,
                    onCheckedChange = onTogglePanicShakeLock,
                    colors = vaultSwitchColors()
                )
            }

            // Delete originals after import policy card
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
                    SettingsIconBadge(Icons.Outlined.DeleteSweep)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.settings_del_import_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_del_import_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        DeleteAfterImportPolicy.KEEP to stringResource(R.string.settings_del_import_keep),
                        DeleteAfterImportPolicy.ASK to stringResource(R.string.settings_del_import_ask),
                        DeleteAfterImportPolicy.AUTO to stringResource(R.string.settings_del_import_auto)
                    ).forEach { (policy, label) ->
                        val selected = deleteAfterImportPolicy == policy
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectDeleteAfterImportPolicy(policy) },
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
                        text = stringResource(R.string.settings_change_pwd_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.settings_change_pwd_sub),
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
            SettingsSectionLabel(stringResource(R.string.settings_section_gallery))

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
                        text = stringResource(R.string.settings_thumbs_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.settings_thumbs_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = showThumbnails,
                    onCheckedChange = onToggleShowThumbnails,
                    colors = vaultSwitchColors()
                )
            }

            // App language selector (System default + 7 built-in languages via native endonyms)
            val currentLanguageLabel = SUPPORTED_LANGUAGES
                .firstOrNull { it.first == selectedLanguageTag }
                ?.second
                ?: stringResource(R.string.settings_language_system)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VaultColors.Surface)
                    .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
                    .clickable { showLanguageDialog = true }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIconBadge(Icons.Outlined.Language)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_language_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary
                    )
                    Text(
                        text = currentLanguageLabel,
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
            SettingsSectionLabel(stringResource(R.string.settings_section_backup))

            // Vault Doctor & Storage Analyzer entry
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VaultColors.Surface)
                    .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenVaultDoctor)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsIconBadge(Icons.Outlined.HealthAndSafety)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_doctor_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = VaultColors.TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.settings_doctor_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary
                    )
                }
                Icon(Icons.Outlined.ChevronRight, null, tint = VaultColors.TextSecondary)
            }

            if (isPrimaryVault) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(VaultColors.Surface)
                        .border(1.dp, VaultColors.Border, RoundedCornerShape(16.dp))
                        .clickable { showFailedLogDialog = true }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsIconBadge(Icons.Outlined.History)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.failed_log_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.failed_log_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                    if (failedUnlockLog.isNotEmpty()) {
                        Text(
                            text = failedUnlockLog.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = VaultColors.Danger,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, null, tint = VaultColors.TextSecondary)
                }
            }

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
                            text = stringResource(R.string.settings_storage_meta, totalFolderCount, totalItemCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.settings_backup_desc),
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
                    Text(stringResource(R.string.settings_backup_btn))
                }
                if (!isPrimaryVault) {
                    OutlinedButton(
                        onClick = {
                            onClearDeleteVaultError()
                            showDeleteVaultDialog = true
                        },
                        enabled = !isTransferActive && !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteForever,
                            contentDescription = null,
                            tint = VaultColors.Danger,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.hidden_vault_delete_btn),
                            color = VaultColors.Danger
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            SettingsSectionLabel(stringResource(R.string.settings_section_privacy))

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
                    title = stringResource(R.string.settings_ver_players_title),
                    subtitle = stringResource(R.string.settings_ver_players_sub)
                )
                VerifiedRow(
                    icon = Icons.Outlined.WifiOff,
                    title = stringResource(R.string.settings_ver_net_title),
                    subtitle = stringResource(R.string.settings_ver_net_sub)
                )
                VerifiedRow(
                    icon = Icons.Outlined.CloudOff,
                    title = stringResource(R.string.settings_ver_cloud_title),
                    subtitle = stringResource(R.string.settings_ver_cloud_sub)
                )
                VerifiedRow(
                    icon = Icons.Outlined.ScreenshotMonitor,
                    title = stringResource(R.string.settings_ver_screen_title),
                    subtitle = stringResource(R.string.settings_ver_screen_sub)
                )
                VerifiedRow(
                    icon = Icons.Outlined.Key,
                    title = stringResource(R.string.settings_ver_crypto_title),
                    subtitle = stringResource(R.string.settings_ver_crypto_sub)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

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
                    .padding(vertical = 8.dp),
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

    if (showLanguageDialog) {
        LanguageSelectionDialog(
            selectedTag = selectedLanguageTag,
            onSelect = { tag ->
                showLanguageDialog = false
                onSelectLanguage(tag)
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showAppInfoDialog) {
        AppInfoDialog(onDismiss = { showAppInfoDialog = false })
    }

    if (showFailedLogDialog) {
        FailedUnlockLogDialog(
            events = failedUnlockLog,
            onClear = onClearFailedUnlockLog,
            onDismiss = { showFailedLogDialog = false }
        )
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

    if (showDeleteVaultDialog) {
        DeleteSecondaryVaultDialog(
            isBusy = isBusy,
            errorMessage = deleteVaultError,
            onDismiss = {
                if (!isBusy) {
                    showDeleteVaultDialog = false
                    onClearDeleteVaultError()
                }
            },
            onConfirm = onDeleteSecondaryVault
        )
    }
}

@Composable
internal fun FailedUnlockLogDialog(
    events: List<FailedUnlockEvent>,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.failed_log_title), color = VaultColors.TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.failed_log_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
                if (events.isEmpty()) {
                    Text(
                        text = stringResource(R.string.failed_log_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextPrimary
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        events.asReversed().forEach { ev ->
                            val methodLabel = stringResource(
                                if (ev.method == "BIOMETRIC") R.string.failed_log_method_bio
                                else R.string.failed_log_method_pwd
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(VaultColors.Surface)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(methodLabel, style = MaterialTheme.typography.labelMedium, color = VaultColors.Danger)
                                Text(fmt.format(Date(ev.timestampMs)), style = MaterialTheme.typography.bodySmall, color = VaultColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_ok), color = VaultColors.Primary)
            }
        },
        dismissButton = {
            if (events.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text(stringResource(R.string.failed_log_clear), color = VaultColors.Danger)
                }
            }
        }
    )
}

@Composable
internal fun AppInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.app_info_title), color = VaultColors.TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_footer, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.titleSmall,
                    color = VaultColors.Primary
                )
                Text(
                    text = stringResource(R.string.app_info_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_ok), color = VaultColors.Primary)
            }
        }
    )
}

@Composable
internal fun HiddenVaultActionDialog(
    canCreate: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
    onRestoreFromBackup: () -> Unit
) {
    val pwdState = rememberTextFieldState()
    val confirmState = rememberTextFieldState()
    var showPwd by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pwdState.clearSecure()
            confirmState.clearSecure()
        }
    }

    val pwdText = pwdState.text.toString()
    val strength = remember(pwdText) { computeStrength(pwdText) }
    val strengthColor = when {
        strength < 0.35f -> VaultColors.Danger
        strength < 0.7f -> VaultColors.FileBadge
        else -> VaultColors.Primary
    }
    val errMinLen = stringResource(R.string.setup_err_min_len, VaultKeyManager.MIN_PASSWORD_LENGTH)
    val errMismatch = stringResource(R.string.setup_err_mismatch)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.hidden_vault_dialog_title), color = VaultColors.TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.hidden_vault_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
                if (!canCreate) {
                    Text(
                        text = stringResource(R.string.hidden_vault_err_limit, VaultKeyManager.MAX_TOTAL_VAULTS),
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.Danger
                    )
                } else {
                    OutlinedSecureTextField(
                        state = pwdState,
                        label = { Text(stringResource(R.string.pwd_new_label, VaultKeyManager.MIN_PASSWORD_LENGTH)) },
                        enabled = !isBusy,
                        textObfuscationMode = if (showPwd) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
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
                    if (pwdText.isNotEmpty()) {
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
                        label = { Text(stringResource(R.string.pwd_confirm_label)) },
                        enabled = !isBusy,
                        textObfuscationMode = if (showPwd) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false
                        ),
                        colors = vaultTextFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = onRestoreFromBackup,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Restore, null, tint = VaultColors.Primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.hidden_vault_restore_btn), color = VaultColors.TextPrimary)
                    }
                }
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
            if (canCreate) {
                TextButton(
                    enabled = !isBusy,
                    onClick = {
                        val pwd = pwdState.text.toString()
                        val confirm = confirmState.text.toString()
                        when {
                            pwd.length < VaultKeyManager.MIN_PASSWORD_LENGTH -> localError = errMinLen
                            pwd != confirm -> localError = errMismatch
                            else -> {
                                localError = null
                                pwdState.clearSecure()
                                confirmState.clearSecure()
                                onCreate(pwd)
                            }
                        }
                    }
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(color = VaultColors.Primary, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Text(stringResource(R.string.home_btn_create), color = VaultColors.Primary)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun DeleteSecondaryVaultDialog(
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val pwdState = rememberTextFieldState()
    var showPwd by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { pwdState.clearSecure() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.hidden_vault_delete_title), color = VaultColors.Danger)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.hidden_vault_delete_msg),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
                OutlinedSecureTextField(
                    state = pwdState,
                    label = { Text(stringResource(R.string.pwd_current_label)) },
                    enabled = !isBusy,
                    textObfuscationMode = if (showPwd) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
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
                enabled = !isBusy && pwdState.text.isNotEmpty(),
                onClick = {
                    val pwd = pwdState.text.toString()
                    pwdState.clearSecure()
                    onConfirm(pwd)
                }
            ) {
                Text(stringResource(R.string.common_delete), color = VaultColors.Danger)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
            }
        }
    )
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
private fun vaultSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = VaultColors.OnPrimary,
    checkedTrackColor = VaultColors.Primary,
    checkedBorderColor = VaultColors.Primary,
    uncheckedThumbColor = VaultColors.TextPrimary,
    uncheckedTrackColor = VaultColors.SurfaceElevated,
    uncheckedBorderColor = VaultColors.TextSecondary.copy(alpha = 0.72f),
    disabledCheckedThumbColor = VaultColors.OnPrimary.copy(alpha = 0.55f),
    disabledCheckedTrackColor = VaultColors.Primary.copy(alpha = 0.4f),
    disabledUncheckedThumbColor = VaultColors.TextSecondary.copy(alpha = 0.5f),
    disabledUncheckedTrackColor = VaultColors.Surface,
    disabledUncheckedBorderColor = VaultColors.Border
)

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

    val errCurrentEmpty = stringResource(R.string.pwd_err_current_empty)
    val errNewLen = stringResource(R.string.pwd_err_new_len, VaultKeyManager.MIN_PASSWORD_LENGTH)
    val errMismatch = stringResource(R.string.pwd_err_mismatch)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(stringResource(R.string.settings_change_pwd_title), color = VaultColors.TextPrimary)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedSecureTextField(
                    state = currentState,
                    label = { Text(stringResource(R.string.pwd_current_label)) },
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
                    label = { Text(stringResource(R.string.pwd_new_label, VaultKeyManager.MIN_PASSWORD_LENGTH)) },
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
                    label = { Text(stringResource(R.string.pwd_confirm_label)) },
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
                    text = stringResource(R.string.pwd_note),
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
                        cur.isEmpty() -> localError = errCurrentEmpty
                        np.length < VaultKeyManager.MIN_PASSWORD_LENGTH -> localError = errNewLen
                        np != cp -> localError = errMismatch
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
                    Text(stringResource(R.string.common_save), color = VaultColors.Primary)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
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

private val SUPPORTED_LANGUAGES: List<Pair<String?, String>> = listOf(
    null to "",
    "en" to "English",
    "it" to "Italiano",
    "es" to "Español",
    "fr" to "Français",
    "de" to "Deutsch",
    "zh" to "简体中文",
    "ru" to "Русский"
)

@Composable
private fun LanguageSelectionDialog(
    selectedTag: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val systemLabel = stringResource(R.string.settings_language_system)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(
                text = stringResource(R.string.settings_language_dialog_title),
                color = VaultColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                SUPPORTED_LANGUAGES.forEach { (tag, endonym) ->
                    val label = if (tag == null) systemLabel else endonym
                    val isSelected = selectedTag == tag
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(tag) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelect(tag) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = VaultColors.Primary,
                                unselectedColor = VaultColors.TextSecondary
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isSelected) VaultColors.Primary else VaultColors.TextPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
            }
        }
    )
}
