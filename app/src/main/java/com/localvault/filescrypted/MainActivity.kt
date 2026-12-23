package com.localvault.filescrypted

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.localvault.filescrypted.crypto.BiometricAvailability
import com.localvault.filescrypted.crypto.BiometricHelper
import com.localvault.filescrypted.crypto.BiometricMode
import com.localvault.filescrypted.data.VaultFolder
import com.localvault.filescrypted.data.VaultItem
import com.localvault.filescrypted.ui.AudioPlayerSheet
import com.localvault.filescrypted.ui.FilesCryptedTheme
import com.localvault.filescrypted.ui.ImageViewerDialog
import com.localvault.filescrypted.ui.SettingsScreen
import com.localvault.filescrypted.ui.VaultAuthState
import com.localvault.filescrypted.ui.VaultHomeScreen
import com.localvault.filescrypted.ui.VaultSetupScreen
import com.localvault.filescrypted.ui.VaultUnlockScreen
import com.localvault.filescrypted.ui.VaultViewModel
import com.localvault.filescrypted.ui.VideoPlayerDialog

class MainActivity : AppCompatActivity() {

    private val viewModel: VaultViewModel by viewModels()
    private val resumeTick = mutableIntStateOf(0)

    private var pendingExportItem: VaultItem? = null
    private var pendingExportFolder: VaultFolder? = null

    private val pickDocumentsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.isSystemPromptOpen = false
        if (uris.isNotEmpty()) {
            viewModel.importUris(uris)
        }
    }

    private val pickFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.isSystemPromptOpen = false
        if (treeUri != null) {
            viewModel.importFolderTree(treeUri)
        }
    }

    private val backupFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.isSystemPromptOpen = false
        if (treeUri != null) {
            viewModel.startEncryptedBackup(treeUri)
        }
    }

    private val restoreFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.isSystemPromptOpen = false
        if (treeUri != null) {
            viewModel.inspectBackupForRestore(treeUri)
        }
    }

    private val exportFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        viewModel.isSystemPromptOpen = false
        val item = pendingExportItem
        pendingExportItem = null
        if (destUri != null && item != null) {
            viewModel.exportSingleItem(item, destUri)
        }
    }

    private val exportFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.isSystemPromptOpen = false
        val folder = pendingExportFolder
        pendingExportFolder = null
        if (treeUri != null && folder != null) {
            viewModel.exportFolderDecrypted(folder, treeUri)
        }
    }

    private val enrollSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.isSystemPromptOpen = false
        resumeTick.intValue += 1
    }

    private val processObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            viewModel.onAppStarted()
        }

        override fun onStop(owner: LifecycleOwner) {
            viewModel.onAppStopped()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Block screenshots, screen recordings, and app-switcher previews.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)

        setContent {
            FilesCryptedTheme {
                val uiState by viewModel.uiState.collectAsState()
                val playbackState by viewModel.playbackState.collectAsState()
                val currentTick by resumeTick
                val biometricAvailability = remember(currentTick) {
                    BiometricHelper.checkAvailability(this)
                }

                // Keep screen awake during large (multi-GB) import/backup/restore/export transfers.
                val isTransferActive = uiState.transferProgress != null
                LaunchedEffect(isTransferActive) {
                    if (isTransferActive) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                when (uiState.authState) {
                    VaultAuthState.SETUP -> {
                        VaultSetupScreen(
                            isBusy = uiState.isBusy,
                            errorMessage = uiState.authError,
                            transferProgress = uiState.transferProgress,
                            pendingRestore = uiState.pendingRestore,
                            restoreError = uiState.restoreError,
                            onCreateVault = viewModel::createVault,
                            onPickRestoreBackup = ::launchRestorePicker,
                            onConfirmRestore = viewModel::confirmRestoreWithPassword,
                            onDismissRestore = viewModel::dismissPendingRestore,
                            onCancelTransfer = viewModel::cancelActiveTransfer
                        )
                    }

                    VaultAuthState.LOCKED -> {
                        VaultUnlockScreen(
                            isBusy = uiState.isBusy,
                            errorMessage = uiState.authError,
                            canUseBiometric = uiState.isBiometricEnabled &&
                                biometricAvailability is BiometricAvailability.Available,
                            autoPromptBiometric = uiState.autoPromptBiometric,
                            onUnlockPassword = viewModel::unlockWithPassword,
                            onUnlockBiometric = ::launchBiometricUnlock
                        )
                    }

                    VaultAuthState.UNLOCKED -> {
                        if (uiState.isSettingsOpen) {
                            BackHandler {
                                viewModel.setSettingsOpen(false)
                            }
                            SettingsScreen(
                                totalStorageBytes = uiState.totalStorageBytes,
                                totalFolderCount = uiState.totalFolderCount,
                                totalItemCount = uiState.totalItemCount,
                                isBiometricEnabled = uiState.isBiometricEnabled,
                                autoPromptBiometric = uiState.autoPromptBiometric,
                                autoLockDelaySeconds = uiState.autoLockDelaySeconds,
                                biometricAvailability = biometricAvailability,
                                biometricStatusError = uiState.biometricStatusError,
                                isBusy = uiState.isBusy,
                                isTransferActive = isTransferActive,
                                passwordChangeError = uiState.passwordChangeError,
                                passwordChangeSuccess = uiState.passwordChangeSuccess,
                                statusMessage = uiState.statusMessage,
                                onBack = { viewModel.setSettingsOpen(false) },
                                onToggleBiometric = { enable ->
                                    if (enable) launchBiometricEnrollment() else viewModel.disableBiometric()
                                },
                                onToggleAutoPromptBiometric = viewModel::setAutoPromptBiometric,
                                onSelectAutoLockDelay = viewModel::setAutoLockDelaySeconds,
                                onOpenBiometricSettings = ::openBiometricSystemSettings,
                                onChangeMasterPassword = viewModel::changeMasterPassword,
                                onClearPasswordChangeState = viewModel::clearPasswordChangeState,
                                onStartEncryptedBackup = {
                                    viewModel.setSettingsOpen(false)
                                    window.decorView.post { launchBackupPicker() }
                                },
                                onConsumeStatusMessage = viewModel::consumeStatusMessage
                            )
                        } else {
                            BackHandler(enabled = uiState.currentFolderId != null) {
                                viewModel.navigateUp()
                            }

                            VaultHomeScreen(
                                uiState = uiState,
                                playbackState = playbackState,
                                onNavigateUp = { viewModel.navigateUp() },
                                onOpenFolder = viewModel::openFolder,
                                onSelectFilter = viewModel::selectFilter,
                                onToggleSearch = viewModel::toggleSearch,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onOpenSettings = { viewModel.setSettingsOpen(true) },
                                onLockVault = viewModel::lockVault,
                                onCreateFolder = viewModel::createFolder,
                                onRenameFolder = viewModel::renameFolder,
                                onDeleteFolder = viewModel::deleteFolder,
                                onExportFolder = ::launchExportFolderPicker,
                                onImportFiles = ::launchFilePicker,
                                onImportFolder = ::launchFolderPicker,
                                onOpenItem = viewModel::openItem,
                                onRenameItem = viewModel::renameItem,
                                onExportItem = ::launchExportFilePicker,
                                onDeleteItem = viewModel::deleteItem,
                                onCancelTransfer = viewModel::cancelActiveTransfer,
                                onExpandAudioPlayer = { viewModel.setAudioSheetExpanded(true) },
                                onTogglePlayPause = viewModel.playerController::togglePlayPause,
                                onStopAudio = viewModel.playerController::stopAndClear,
                                onConsumeStatusMessage = viewModel::consumeStatusMessage
                            )

                            uiState.activeVideoItem?.let { videoItem ->
                                VideoPlayerDialog(
                                    item = videoItem,
                                    player = viewModel.playerController.player,
                                    playbackState = playbackState,
                                    onClose = viewModel::closeVideoPlayer
                                )
                            }

                            val activeImg = uiState.activeImageItem
                            val activeBytes = uiState.activeImageBytes
                            if (activeImg != null && activeBytes != null) {
                                ImageViewerDialog(
                                    item = activeImg,
                                    imageBytes = activeBytes,
                                    onClose = viewModel::closeImageViewer
                                )
                            }

                            if (uiState.isAudioSheetExpanded && playbackState.activeItem != null) {
                                AudioPlayerSheet(
                                    state = playbackState,
                                    onDismiss = { viewModel.setAudioSheetExpanded(false) },
                                    onTogglePlayPause = viewModel.playerController::togglePlayPause,
                                    onSeekTo = viewModel.playerController::seekTo,
                                    onSeekBy = viewModel.playerController::seekBy,
                                    onStop = viewModel.playerController::stopAndClear
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue += 1
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processObserver)
        super.onDestroy()
    }

    private fun launchFilePicker() {
        viewModel.isSystemPromptOpen = true
        runCatching {
            pickDocumentsLauncher.launch(arrayOf("*/*"))
        }.onFailure {
            viewModel.isSystemPromptOpen = false
            Toast.makeText(this, "Impossibile aprire il selettore file.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchFolderPicker() {
        viewModel.isSystemPromptOpen = true
        runCatching {
            pickFolderLauncher.launch(null)
        }.onFailure {
            viewModel.isSystemPromptOpen = false
            Toast.makeText(this, "Impossibile aprire il selettore cartelle.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchBackupPicker() {
        viewModel.isSystemPromptOpen = true
        runCatching {
            backupFolderLauncher.launch(null)
        }.onFailure {
            viewModel.isSystemPromptOpen = false
            viewModel.postStatusMessage("Impossibile aprire il selettore cartella backup.")
        }
    }

    private fun launchRestorePicker() {
        viewModel.isSystemPromptOpen = true
        runCatching {
            restoreFolderLauncher.launch(null)
        }.onFailure {
            viewModel.isSystemPromptOpen = false
            Toast.makeText(this, "Impossibile aprire il selettore backup.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchExportFilePicker(item: VaultItem) {
        pendingExportItem = item
        viewModel.isSystemPromptOpen = true
        runCatching {
            exportFileLauncher.launch(item.name)
        }.onFailure {
            pendingExportItem = null
            viewModel.isSystemPromptOpen = false
            viewModel.postStatusMessage("Impossibile aprire il selettore di salvataggio.")
        }
    }

    private fun launchExportFolderPicker(folder: VaultFolder) {
        pendingExportFolder = folder
        viewModel.isSystemPromptOpen = true
        runCatching {
            exportFolderLauncher.launch(null)
        }.onFailure {
            pendingExportFolder = null
            viewModel.isSystemPromptOpen = false
            viewModel.postStatusMessage("Impossibile aprire il selettore cartella di destinazione.")
        }
    }

    private fun openBiometricSystemSettings() {
        viewModel.isSystemPromptOpen = true
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        runCatching {
            enrollSettingsLauncher.launch(intent)
        }.onFailure {
            runCatching {
                enrollSettingsLauncher.launch(Intent(Settings.ACTION_SECURITY_SETTINGS))
            }.onFailure {
                viewModel.isSystemPromptOpen = false
                Toast.makeText(this, "Apri Impostazioni > Sicurezza per configurare la biometria.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun launchBiometricUnlock() {
        val mode = viewModel.getSavedBiometricMode() ?: BiometricMode.STRONG_CRYPTO
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.isSystemPromptOpen = false
                    if (mode == BiometricMode.STRONG_CRYPTO) {
                        val unlockedCipher = result.cryptoObject?.cipher ?: return
                        viewModel.unlockWithBiometricCipher(unlockedCipher)
                    } else {
                        viewModel.unlockWithBiometricGated()
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    viewModel.isSystemPromptOpen = false
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        Toast.makeText(this@MainActivity, errString, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        val promptInfo = BiometricHelper.buildPromptInfo(
            mode = mode,
            title = "Sblocca Encrypted Files",
            subtitle = "Usa la biometria per aprire il caveau locale",
            negativeText = "Usa password"
        )

        try {
            viewModel.isSystemPromptOpen = true
            if (mode == BiometricMode.STRONG_CRYPTO) {
                val cipher = viewModel.prepareStrongUnlockCipher()
                if (cipher == null) {
                    viewModel.isSystemPromptOpen = false
                    return
                }
                prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
            } else {
                prompt.authenticate(promptInfo)
            }
        } catch (err: Exception) {
            viewModel.isSystemPromptOpen = false
            Toast.makeText(this, "Errore prompt biometrico: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchBiometricEnrollment() {
        viewModel.setBiometricStatusError(null)
        val availability = BiometricHelper.checkAvailability(this)
        if (availability !is BiometricAvailability.Available) {
            val message = when (availability) {
                is BiometricAvailability.NotEnrolled ->
                    "Configura prima impronta o volto nelle impostazioni Android."
                is BiometricAvailability.Unavailable -> availability.reason
                is BiometricAvailability.Available -> ""
            }
            viewModel.setBiometricStatusError(message)
            return
        }

        // SettingsScreen is a full-screen Compose view (not a ModalBottomSheet dialog),
        // so BiometricPrompt opens cleanly without overlay/focus conflicts.
        showBiometricEnrollmentPrompt(availability.preferredMode, allowWeakFallback = true)
    }

    private fun showBiometricEnrollmentPrompt(
        preferredMode: BiometricMode,
        allowWeakFallback: Boolean
    ) {
        val strongCipher = if (preferredMode == BiometricMode.STRONG_CRYPTO) {
            viewModel.prepareStrongEnrollCipher()
        } else {
            null
        }
        val activeMode = if (preferredMode == BiometricMode.STRONG_CRYPTO && strongCipher == null) {
            BiometricMode.BIOMETRIC_WEAK_GATED
        } else {
            preferredMode
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.isSystemPromptOpen = false
                    if (activeMode == BiometricMode.STRONG_CRYPTO) {
                        val readyCipher = result.cryptoObject?.cipher ?: return
                        viewModel.completeStrongBiometricEnrollment(readyCipher)
                    } else {
                        viewModel.completeGatedBiometricEnrollment(activeMode)
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    viewModel.isSystemPromptOpen = false
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        if (activeMode == BiometricMode.STRONG_CRYPTO && allowWeakFallback) {
                            showBiometricEnrollmentPrompt(
                                preferredMode = BiometricMode.BIOMETRIC_WEAK_GATED,
                                allowWeakFallback = false
                            )
                        } else {
                            viewModel.setBiometricStatusError("Errore biometria ($errorCode): $errString")
                        }
                    }
                }
            }
        )

        val promptInfo = BiometricHelper.buildPromptInfo(
            mode = activeMode,
            title = "Attiva sblocco biometrico",
            subtitle = "Conferma per proteggere la chiave del caveau nel Keystore",
            negativeText = "Annulla"
        )

        try {
            viewModel.isSystemPromptOpen = true
            if (activeMode == BiometricMode.STRONG_CRYPTO && strongCipher != null) {
                prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(strongCipher))
            } else {
                prompt.authenticate(promptInfo)
            }
        } catch (err: Exception) {
            viewModel.isSystemPromptOpen = false
            if (activeMode == BiometricMode.STRONG_CRYPTO && allowWeakFallback) {
                showBiometricEnrollmentPrompt(
                    preferredMode = BiometricMode.BIOMETRIC_WEAK_GATED,
                    allowWeakFallback = false
                )
            } else {
                viewModel.setBiometricStatusError("Impossibile avviare la biometria: ${err.message}")
            }
        }
    }
}
