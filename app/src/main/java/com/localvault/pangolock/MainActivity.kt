package com.localvault.pangolock

import android.Manifest
import android.app.Activity
import android.app.assist.AssistContent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import kotlin.math.sqrt
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.localvault.pangolock.crypto.BiometricAvailability
import com.localvault.pangolock.crypto.BiometricHelper
import com.localvault.pangolock.crypto.BiometricMode
import com.localvault.pangolock.data.DocumentKind
import com.localvault.pangolock.data.DocumentParser
import com.localvault.pangolock.data.VaultFolder
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.VaultRepository
import com.localvault.pangolock.ui.AudioPlayerSheet
import com.localvault.pangolock.ui.DocumentViewerDialog
import com.localvault.pangolock.ui.NoteEditorDialog
import com.localvault.pangolock.ui.PangolockTheme
import com.localvault.pangolock.ui.HardenDialogWindow
import com.localvault.pangolock.ui.ImageViewerDialog
import com.localvault.pangolock.ui.PdfViewerDialog
import com.localvault.pangolock.ui.PendingMediaStoreDelete
import com.localvault.pangolock.ui.SettingsScreen
import com.localvault.pangolock.ui.VaultAuthState
import com.localvault.pangolock.ui.VaultDoctorDialog
import com.localvault.pangolock.ui.VaultHomeScreen
import com.localvault.pangolock.ui.VaultSetupScreen
import com.localvault.pangolock.ui.VaultUnlockScreen
import com.localvault.pangolock.ui.VaultViewModel
import com.localvault.pangolock.ui.VideoPlayerDialog
import com.localvault.pangolock.ui.WithIncognitoKeyboard

class MainActivity : AppCompatActivity() {

    private companion object {
        val SUPPORTED_LANGUAGE_TAGS = setOf("en", "it", "es", "fr", "de", "zh", "ru")
    }

    private val viewModel: VaultViewModel by viewModels()
    private val resumeTick = mutableIntStateOf(0)

    private var pendingExportItem: VaultItem? = null
    private var pendingExportFolder: VaultFolder? = null
    private var activeMediaStoreDelete: PendingMediaStoreDelete? = null
    private var activeBiometricPrompt: Boolean = false
    private var notificationPermissionRequested: Boolean = false

    private val mediaDeleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.markSystemPromptClosed()
        val pending = activeMediaStoreDelete
        activeMediaStoreDelete = null
        if (pending != null) {
            viewModel.onMediaStoreDeleteResult(pending, result.resultCode == Activity.RESULT_OK)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.markSystemPromptClosed()
    }

    private val pickDocumentsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.markSystemPromptClosed()
        if (uris.isNotEmpty()) {
            viewModel.importUris(uris)
        }
    }

    private val pickFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.markSystemPromptClosed()
        if (treeUri != null) {
            viewModel.importFolderTree(treeUri)
        }
    }

    private val backupFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.markSystemPromptClosed()
        if (treeUri != null) {
            viewModel.startEncryptedBackup(treeUri)
        }
    }

    private val restoreFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.markSystemPromptClosed()
        if (treeUri != null) {
            viewModel.inspectBackupForRestore(treeUri)
        }
    }

    private val hiddenRestoreFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.markSystemPromptClosed()
        if (treeUri != null) {
            viewModel.inspectBackupForHiddenVault(treeUri)
        }
    }

    private val exportFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        viewModel.markSystemPromptClosed()
        val item = pendingExportItem
        pendingExportItem = null
        if (destUri != null && item != null) {
            viewModel.exportSingleItem(item, destUri)
        }
    }

    private val exportFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.markSystemPromptClosed()
        val folder = pendingExportFolder
        pendingExportFolder = null
        if (treeUri != null && folder != null) {
            viewModel.exportFolderDecrypted(folder, treeUri)
        }
    }

    private val exportSelectedLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.markSystemPromptClosed()
        if (treeUri != null) {
            viewModel.exportSelectedItems(treeUri)
        }
    }

    private val auditBackupFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        viewModel.markSystemPromptClosed()
        if (treeUri != null) {
            viewModel.inspectBackupForAudit(treeUri)
        }
    }

    private val enrollSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.markSystemPromptClosed()
        resumeTick.intValue += 1
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                viewModel.onScreenOff()
            }
        }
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
        // Block Google Autofill, Android System Intelligence (ContentCapture), and non-tool Accessibility scraping.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.decorView.importantForContentCapture =
                View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            window.decorView.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        }

        enableEdgeToEdge()

        ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        handleIncomingShareIntent(intent)

        setContent {
            WithIncognitoKeyboard {
                PangolockTheme {
                    val uiState by viewModel.uiState.collectAsState()
                    val playbackState by viewModel.playbackState.collectAsState()
                    val currentTick by resumeTick
                    val biometricAvailability = remember(currentTick) {
                        BiometricHelper.checkAvailability(this)
                    }

                    // Opt-in Panic Shake-to-Lock: accelerometer registered strictly while unlocked & enabled (zero permissions).
                    val panicShakeActive = uiState.authState == VaultAuthState.UNLOCKED && uiState.panicShakeLock
                    DisposableEffect(panicShakeActive) {
                        if (!panicShakeActive) return@DisposableEffect onDispose {}
                        val sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                        if (sensorManager == null || accelerometer == null) return@DisposableEffect onDispose {}

                        var lastSpikeMs = 0L
                        var spikeCount = 0
                        val listener = object : SensorEventListener {
                            override fun onSensorChanged(event: SensorEvent) {
                                val gx = event.values[0] / SensorManager.GRAVITY_EARTH
                                val gy = event.values[1] / SensorManager.GRAVITY_EARTH
                                val gz = event.values[2] / SensorManager.GRAVITY_EARTH
                                val gForce = sqrt(gx * gx + gy * gy + gz * gz)
                                if (gForce > 2.7f) {
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastSpikeMs > 600L) {
                                        spikeCount = 1
                                        lastSpikeMs = now
                                    } else if (now - lastSpikeMs > 120L) {
                                        spikeCount += 1
                                        lastSpikeMs = now
                                        if (spikeCount >= 2) {
                                            spikeCount = 0
                                            viewModel.lockVault(preserveResume = false)
                                        }
                                    }
                                }
                            }

                            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                        }
                        sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
                        onDispose {
                            sensorManager.unregisterListener(listener)
                        }
                    }

                    // Launch single native Android 11+ MediaStore delete confirmation when needed (zero extra permissions).
                    val mediaDeletePending = uiState.pendingMediaStoreDelete
                    LaunchedEffect(mediaDeletePending) {
                        val pending = mediaDeletePending ?: return@LaunchedEffect
                        viewModel.consumePendingMediaStoreDelete()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pending.uris.isNotEmpty()) {
                            runCatching {
                                activeMediaStoreDelete = pending
                                viewModel.markSystemPromptOpened()
                                val pendingIntent = MediaStore.createDeleteRequest(contentResolver, pending.uris)
                                mediaDeleteLauncher.launch(
                                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                                )
                            }.onFailure {
                                activeMediaStoreDelete = null
                                viewModel.markSystemPromptClosed()
                                viewModel.onMediaStoreDeleteResult(pending, approved = false)
                            }
                        } else {
                            viewModel.onMediaStoreDeleteResult(pending, approved = false)
                        }
                    }

                    // Keep screen awake during large (multi-GB) import/backup/restore/export transfers.
                    val isTransferActive = uiState.transferProgress != null
                    LaunchedEffect(isTransferActive) {
                        if (isTransferActive) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !notificationPermissionRequested &&
                                ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionRequested = true
                                viewModel.markSystemPromptOpened()
                                runCatching {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }.onFailure {
                                    viewModel.markSystemPromptClosed()
                                }
                            }
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    }

                    // Subtle system-respecting haptics on unlock/lock transitions (never on the 5-tap stealth footer).
                    val prevAuthState = remember { mutableIntStateOf(uiState.authState.ordinal) }
                    LaunchedEffect(uiState.authState) {
                        val prev = prevAuthState.intValue
                        val cur = uiState.authState.ordinal
                        if (prev != cur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            when {
                                cur == VaultAuthState.UNLOCKED.ordinal && prev == VaultAuthState.LOCKED.ordinal -> {
                                    window.decorView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                                }
                                cur == VaultAuthState.LOCKED.ordinal && prev == VaultAuthState.UNLOCKED.ordinal -> {
                                    window.decorView.performHapticFeedback(HapticFeedbackConstants.REJECT)
                                }
                            }
                        }
                        prevAuthState.intValue = cur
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
                                canCreateHiddenVault = viewModel.canCreateHiddenVault(),
                                transferProgress = uiState.transferProgress,
                                hiddenVaultError = uiState.hiddenVaultError,
                                pendingHiddenRestore = uiState.pendingHiddenRestore,
                                hiddenRestoreError = uiState.hiddenRestoreError,
                                statusMessage = uiState.statusMessage,
                                onUnlockPassword = viewModel::unlockWithPassword,
                                onUnlockBiometric = ::launchBiometricUnlock,
                                onCreateHiddenVault = viewModel::createHiddenVault,
                                onClearHiddenVaultError = viewModel::clearHiddenVaultError,
                                onPickHiddenRestoreBackup = ::launchHiddenRestorePicker,
                                onConfirmHiddenRestore = viewModel::confirmRestoreIntoHiddenVault,
                                onDismissHiddenRestore = viewModel::dismissPendingHiddenRestore,
                                onCancelTransfer = viewModel::cancelActiveTransfer,
                                onConsumeStatusMessage = viewModel::consumeStatusMessage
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
                                    isPrimaryVault = uiState.isPrimaryVault,
                                    failedUnlockLog = uiState.failedUnlockLog,
                                    canCreateHiddenVault = viewModel.canCreateHiddenVault(),
                                    isBiometricEnabled = uiState.isBiometricEnabled,
                                    autoPromptBiometric = uiState.autoPromptBiometric,
                                    autoLockDelaySeconds = uiState.autoLockDelaySeconds,
                                    readingKeepScreenSeconds = uiState.readingKeepScreenSeconds,
                                    fastScrollOnLeft = uiState.fastScrollOnLeft,
                                    panicShakeLock = uiState.panicShakeLock,
                                    deleteAfterImportPolicy = uiState.deleteAfterImportPolicy,
                                    showThumbnails = uiState.showThumbnails,
                                    selectedLanguageTag = remember(currentTick) { getSelectedLanguageTag() },
                                    biometricAvailability = biometricAvailability,
                                    biometricStatusError = uiState.biometricStatusError,
                                    isBusy = uiState.isBusy,
                                    isTransferActive = isTransferActive,
                                    passwordChangeError = uiState.passwordChangeError,
                                    passwordChangeSuccess = uiState.passwordChangeSuccess,
                                    hiddenVaultError = uiState.hiddenVaultError,
                                    deleteVaultError = uiState.deleteVaultError,
                                    pendingHiddenRestore = uiState.pendingHiddenRestore,
                                    hiddenRestoreError = uiState.hiddenRestoreError,
                                    statusMessage = uiState.statusMessage,
                                    onBack = { viewModel.setSettingsOpen(false) },
                                    onToggleBiometric = { enable ->
                                        if (enable) launchBiometricEnrollment() else viewModel.disableBiometric()
                                    },
                                    onToggleAutoPromptBiometric = viewModel::setAutoPromptBiometric,
                                    onToggleShowThumbnails = viewModel::setShowThumbnails,
                                    onSelectLanguage = ::applyAppLanguage,
                                    onSelectAutoLockDelay = viewModel::setAutoLockDelaySeconds,
                                    onSelectReadingKeepScreen = viewModel::setReadingKeepScreenSeconds,
                                    onSelectFastScrollOnLeft = viewModel::setFastScrollOnLeft,
                                    onTogglePanicShakeLock = viewModel::setPanicShakeLock,
                                    onSelectDeleteAfterImportPolicy = viewModel::setDeleteAfterImportPolicy,
                                    onOpenBiometricSettings = ::openBiometricSystemSettings,
                                    onChangeMasterPassword = viewModel::changeMasterPassword,
                                    onClearPasswordChangeState = viewModel::clearPasswordChangeState,
                                    onStartEncryptedBackup = {
                                        viewModel.setSettingsOpen(false)
                                        window.decorView.post { launchBackupPicker() }
                                    },
                                    onOpenVaultDoctor = { viewModel.setDoctorOpen(true) },
                                    onClearFailedUnlockLog = viewModel::clearFailedUnlockLog,
                                    onCreateHiddenVault = viewModel::createHiddenVault,
                                    onClearHiddenVaultError = viewModel::clearHiddenVaultError,
                                    onPickHiddenRestoreBackup = ::launchHiddenRestorePicker,
                                    onConfirmHiddenRestore = viewModel::confirmRestoreIntoHiddenVault,
                                    onDismissHiddenRestore = viewModel::dismissPendingHiddenRestore,
                                    onDeleteSecondaryVault = viewModel::deleteCurrentSecondaryVault,
                                    onClearDeleteVaultError = viewModel::clearDeleteVaultError,
                                    onConsumeStatusMessage = viewModel::consumeStatusMessage
                                )
                            } else {
                                BackHandler(enabled = uiState.currentFolderId != null || uiState.selectedItemIds.isNotEmpty()) {
                                    if (uiState.selectedItemIds.isNotEmpty()) {
                                        viewModel.clearSelection()
                                    } else {
                                        viewModel.navigateUp()
                                    }
                                }

                                VaultHomeScreen(
                                    uiState = uiState,
                                    playbackState = playbackState,
                                    onNavigateUp = { viewModel.navigateUp() },
                                    onOpenFolder = viewModel::openFolder,
                                    onSelectFilter = viewModel::selectFilter,
                                    onSetGlobalFilterScope = viewModel::setGlobalFilterScope,
                                    onSelectSortOrder = viewModel::setSortOrder,
                                    onToggleViewMode = viewModel::toggleViewMode,
                                    onToggleHeroCollapsed = viewModel::toggleHeroCollapsed,
                                    onToggleSearch = viewModel::toggleSearch,
                                    onSearchQueryChange = viewModel::updateSearchQuery,
                                    onOpenSettings = { viewModel.setSettingsOpen(true) },
                                    onLockVault = { viewModel.lockVault(preserveResume = false) },
                                    onCreateFolder = viewModel::createFolder,
                                    onRenameFolder = viewModel::renameFolder,
                                    onMoveFolder = viewModel::moveFolder,
                                    onDeleteFolder = viewModel::deleteFolder,
                                    onExportFolder = ::launchExportFolderPicker,
                                    onImportFiles = ::launchFilePicker,
                                    onImportFolder = ::launchFolderPicker,
                                    onNewEncryptedNote = viewModel::openNewNoteEditor,
                                    onOpenItem = viewModel::openItem,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onToggleFavoriteSelected = viewModel::toggleFavoriteForSelected,
                                    onRenameItem = viewModel::renameItem,
                                    onExportItem = ::launchExportFilePicker,
                                    onExportSelectedItems = ::launchExportSelectedPicker,
                                    onDeleteItem = viewModel::deleteItem,
                                    onToggleItemSelection = viewModel::toggleItemSelection,
                                    onSelectAllItems = viewModel::selectAllVisibleItems,
                                    onClearSelection = viewModel::clearSelection,
                                    onMoveItems = viewModel::moveItems,
                                    onDeleteSelectedItems = viewModel::deleteSelectedItems,
                                    onDismissFailedUnlockBanner = viewModel::dismissFailedUnlockBanner,
                                    onClearFailedUnlockLog = viewModel::clearFailedUnlockLog,
                                    getFolderPathForItem = viewModel::getFolderPathForItem,
                                    onLoadThumbnail = viewModel::loadThumbnail,
                                    onScrollPositionChanged = viewModel::saveFolderScroll,
                                    getSavedFolderScroll = viewModel::getFolderScroll,
                                    onConsumePendingHomeScroll = viewModel::consumePendingHomeScroll,
                                    onCancelTransfer = viewModel::cancelActiveTransfer,
                                    onConfirmDeleteOriginals = viewModel::confirmDeleteSourceOriginals,
                                    onDismissDeleteOriginals = viewModel::dismissDeleteSourceOriginals,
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
                                        items = uiState.activeVideoList,
                                        currentIndex = uiState.activeVideoIndex,
                                        folderPath = viewModel.getFolderPathForItem(videoItem),
                                        onNavigate = viewModel::navigateVideoTo,
                                        onTogglePlayPause = viewModel.playerController::togglePlayPause,
                                        onSeekTo = viewModel.playerController::seekTo,
                                        onSeekBy = viewModel.playerController::seekBy,
                                        onSetPlaybackSpeed = viewModel.playerController::setPlaybackSpeed,
                                        onToggleFavorite = { viewModel.toggleFavorite(videoItem.id) },
                                        onDelete = { viewModel.deleteItem(videoItem.id) },
                                        onClose = viewModel::closeVideoPlayer
                                    )
                                }

                                uiState.activePdfItem?.let { pdfItem ->
                                    val pair = remember(pdfItem.id) { viewModel.openPdfKeyAndBlob(pdfItem) }
                                    if (pair != null) {
                                        PdfViewerDialog(
                                            item = pdfItem,
                                            blobFile = pair.first,
                                            masterKeyCopy = pair.second,
                                            initialPageIndex = uiState.initialPdfPageIndex,
                                            fastScrollOnLeft = uiState.fastScrollOnLeft,
                                            readingKeepScreenSeconds = uiState.readingKeepScreenSeconds,
                                            folderPath = viewModel.getFolderPathForItem(pdfItem),
                                            onPageChanged = viewModel::onPdfPageChanged,
                                            onToggleFavorite = { viewModel.toggleFavorite(pdfItem.id) },
                                            onDelete = { viewModel.deleteItem(pdfItem.id) },
                                            onClose = viewModel::closePdfViewer
                                        )
                                    } else {
                                        LaunchedEffect(pdfItem.id) { viewModel.closePdfViewer() }
                                    }
                                }

                                val activeDoc = uiState.activeDocumentItem
                                val activeParsedDoc = uiState.activeParsedDocument
                                if (activeDoc != null && activeParsedDoc != null) {
                                    val canEditNote = DocumentParser.detectKind(activeDoc) == DocumentKind.TEXT &&
                                        activeDoc.sizeBytes <= VaultRepository.MAX_NOTE_BYTES
                                    DocumentViewerDialog(
                                        item = activeDoc,
                                        document = activeParsedDoc,
                                        initialScrollIndex = uiState.initialDocScrollIndex,
                                        initialSheetIndex = uiState.initialDocSheetIndex,
                                        fastScrollOnLeft = uiState.fastScrollOnLeft,
                                        readingKeepScreenSeconds = uiState.readingKeepScreenSeconds,
                                        folderPath = viewModel.getFolderPathForItem(activeDoc),
                                        onPositionChanged = viewModel::onDocumentPositionChanged,
                                        onToggleFavorite = { viewModel.toggleFavorite(activeDoc.id) },
                                        onDelete = { viewModel.deleteItem(activeDoc.id) },
                                        onEditNote = if (canEditNote) {
                                            { viewModel.openEditNoteEditor(activeDoc) }
                                        } else null,
                                        onClose = viewModel::closeDocumentViewer
                                    )
                                }

                                val activeImg = uiState.activeImageItem
                                val activeBytes = uiState.activeImageBytes
                                if (activeImg != null && activeBytes != null) {
                                    ImageViewerDialog(
                                        item = activeImg,
                                        imageBytes = activeBytes,
                                        items = uiState.activeImageList,
                                        currentIndex = uiState.activeImageIndex,
                                        folderPath = viewModel.getFolderPathForItem(activeImg),
                                        prevImageBytes = uiState.prevImageBytes,
                                        nextImageBytes = uiState.nextImageBytes,
                                        onNavigate = viewModel::navigateImageTo,
                                        onToggleFavorite = { viewModel.toggleFavorite(activeImg.id) },
                                        onDelete = { viewModel.deleteItem(activeImg.id) },
                                        onClose = viewModel::closeImageViewer
                                    )
                                }

                                if (uiState.isNoteEditorOpen) {
                                    NoteEditorDialog(
                                        existingItem = uiState.editingNoteItem,
                                        initialContent = uiState.editingNoteInitialContent,
                                        isBusy = uiState.isBusy,
                                        onSave = viewModel::savePrivateNote,
                                        onDismiss = viewModel::closeNoteEditor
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

                                if (uiState.isPrimaryVault && uiState.showBiometricOnboarding && !uiState.isBiometricEnabled) {
                                    if (biometricAvailability is BiometricAvailability.Available) {
                                        BiometricOnboardingDialog(
                                            onEnable = {
                                                viewModel.dismissBiometricOnboarding()
                                                launchBiometricEnrollment()
                                            },
                                            onDismiss = viewModel::dismissBiometricOnboarding
                                        )
                                    } else {
                                        LaunchedEffect(Unit) {
                                            viewModel.dismissBiometricOnboarding()
                                        }
                                    }
                                }
                            }
                            if (uiState.isDoctorOpen) {
                                val doctorItems = remember(uiState.totalItemCount, uiState.isDoctorOpen, uiState.doctorAuditReport, uiState.doctorDuplicates) {
                                    viewModel.getAllVaultItemsSnapshot()
                                }
                                VaultDoctorDialog(
                                    items = doctorItems,
                                    thumbnailsBytes = uiState.doctorThumbnailsBytes,
                                    auditReport = uiState.doctorAuditReport,
                                    duplicates = uiState.doctorDuplicates,
                                    hasScannedDuplicates = uiState.doctorHasScannedDuplicates,
                                    transferProgress = uiState.transferProgress,
                                    pendingBackupAudit = uiState.pendingBackupAudit,
                                    backupAuditError = uiState.backupAuditError,
                                    isBusy = uiState.isBusy,
                                    onRunQuickAudit = { viewModel.runLocalVaultAudit(deepGcmScrub = false) },
                                    onRunDeepAudit = { viewModel.runLocalVaultAudit(deepGcmScrub = true) },
                                    onPickBackupToVerify = ::launchAuditBackupPicker,
                                    onConfirmBackupAudit = viewModel::confirmBackupIntegrityAudit,
                                    onDismissBackupAudit = viewModel::dismissPendingBackupAudit,
                                    onCleanTempFiles = viewModel::runCleanupTempFiles,
                                    onScanDuplicates = viewModel::runDuplicateScan,
                                    onDeleteDuplicateExtras = viewModel::deleteDuplicateExtras,
                                    onGenerateMissingThumbnails = viewModel::generateMissingThumbnails,
                                    onClearThumbnails = viewModel::clearActiveVaultThumbnails,
                                    onOpenItem = { item ->
                                        viewModel.setDoctorOpen(false)
                                        viewModel.setSettingsOpen(false)
                                        viewModel.openItem(item)
                                    },
                                    onCancelTransfer = viewModel::cancelActiveTransfer,
                                    onDismiss = { viewModel.setDoctorOpen(false) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    .orEmpty()
            }
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            // Clear intent action so configuration changes never re-import the same shared files.
            intent.action = Intent.ACTION_MAIN
            viewModel.queueSharedUris(uris)
        }
    }

    override fun onProvideAssistData(data: Bundle?) {
        // Block Google Assistant / Gemini screen context leakage.
        data?.clear()
    }

    override fun onProvideAssistContent(outContent: AssistContent?) {
        // Intentionally empty: do not expose filenames or vault metadata to Assistant.
    }

    override fun onResume() {
        super.onResume()
        if (!activeBiometricPrompt) {
            viewModel.markSystemPromptClosed()
        }
        resumeTick.intValue += 1
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOffReceiver) }
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processObserver)
        super.onDestroy()
    }

    private fun getSelectedLanguageTag(): String? {
        val raw = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (raw.isBlank()) return null
        val primary = raw.substringBefore(',').trim().substringBefore('-').lowercase()
        return if (primary in SUPPORTED_LANGUAGE_TAGS) primary else null
    }

    private fun applyAppLanguage(tag: String?) {
        val locales = if (tag.isNullOrBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    private fun launchFilePicker() {
        viewModel.markSystemPromptOpened()
        runCatching {
            pickDocumentsLauncher.launch(arrayOf("*/*"))
        }.onFailure {
            viewModel.markSystemPromptClosed()
            Toast.makeText(this, getString(R.string.home_picker_file_error), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchFolderPicker() {
        viewModel.markSystemPromptOpened()
        runCatching {
            pickFolderLauncher.launch(null)
        }.onFailure {
            viewModel.markSystemPromptClosed()
            Toast.makeText(this, getString(R.string.home_picker_folder_error), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchBackupPicker() {
        viewModel.markSystemPromptOpened()
        runCatching {
            backupFolderLauncher.launch(null)
        }.onFailure {
            viewModel.markSystemPromptClosed()
            viewModel.postStatusMessage(getString(R.string.home_picker_backup_error))
        }
    }

    private fun launchRestorePicker() {
        viewModel.markSystemPromptOpened()
        runCatching {
            restoreFolderLauncher.launch(null)
        }.onFailure {
            viewModel.markSystemPromptClosed()
            Toast.makeText(this, getString(R.string.home_picker_backup_error), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchHiddenRestorePicker() {
        viewModel.markSystemPromptOpened()
        runCatching {
            hiddenRestoreFolderLauncher.launch(null)
        }.onFailure {
            viewModel.markSystemPromptClosed()
            viewModel.postStatusMessage(getString(R.string.home_picker_backup_error))
        }
    }

    private fun launchExportFilePicker(item: VaultItem) {
        pendingExportItem = item
        viewModel.markSystemPromptOpened()
        runCatching {
            exportFileLauncher.launch(item.name)
        }.onFailure {
            pendingExportItem = null
            viewModel.markSystemPromptClosed()
            viewModel.postStatusMessage(getString(R.string.home_picker_export_error))
        }
    }

    private fun launchExportFolderPicker(folder: VaultFolder) {
        pendingExportFolder = folder
        viewModel.markSystemPromptOpened()
        runCatching {
            exportFolderLauncher.launch(null)
        }.onFailure {
            pendingExportFolder = null
            viewModel.markSystemPromptClosed()
            viewModel.postStatusMessage(getString(R.string.home_picker_export_folder_error))
        }
    }

    private fun launchExportSelectedPicker() {
        viewModel.markSystemPromptOpened()
        runCatching {
            exportSelectedLauncher.launch(null)
        }.onFailure {
            viewModel.markSystemPromptClosed()
            viewModel.postStatusMessage(getString(R.string.home_picker_export_folder_error))
        }
    }

    private fun launchAuditBackupPicker() {
        viewModel.markSystemPromptOpened()
        runCatching {
            auditBackupFolderLauncher.launch(null)
        }.onFailure {
            viewModel.markSystemPromptClosed()
            viewModel.postStatusMessage(getString(R.string.home_picker_backup_error))
        }
    }

    private fun openBiometricSystemSettings() {
        viewModel.markSystemPromptOpened()
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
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
                viewModel.markSystemPromptClosed()
                Toast.makeText(this, getString(R.string.bio_open_settings_hint), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun launchBiometricUnlock() {
        val mode = viewModel.getSavedBiometricMode() ?: return
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    activeBiometricPrompt = false
                    viewModel.markSystemPromptClosed()
                    if (mode == BiometricMode.STRONG_CRYPTO) {
                        val unlockedCipher = result.cryptoObject?.cipher ?: return
                        viewModel.unlockWithBiometricCipher(unlockedCipher)
                    } else {
                        viewModel.unlockWithDeviceCredentialHardware()
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    activeBiometricPrompt = false
                    viewModel.markSystemPromptClosed()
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
            title = getString(R.string.bio_prompt_unlock_title),
            subtitle = getString(R.string.bio_prompt_unlock_subtitle),
            negativeText = getString(R.string.bio_prompt_use_password)
        )

        try {
            activeBiometricPrompt = true
            viewModel.markSystemPromptOpened()
            if (mode == BiometricMode.STRONG_CRYPTO) {
                val cipher = viewModel.prepareStrongUnlockCipher()
                if (cipher == null) {
                    activeBiometricPrompt = false
                    viewModel.markSystemPromptClosed()
                    return
                }
                prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
            } else {
                prompt.authenticate(promptInfo)
            }
        } catch (err: Exception) {
            activeBiometricPrompt = false
            viewModel.markSystemPromptClosed()
            Toast.makeText(this, getString(R.string.bio_prompt_error, err.message ?: ""), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchBiometricEnrollment() {
        viewModel.setBiometricStatusError(null)
        val availability = BiometricHelper.checkAvailability(this)
        if (availability !is BiometricAvailability.Available) {
            val message = when (availability) {
                is BiometricAvailability.NotEnrolled ->
                    getString(R.string.bio_not_enrolled)
                is BiometricAvailability.Unavailable -> availability.reason
                is BiometricAvailability.Available -> ""
            }
            viewModel.setBiometricStatusError(message)
            return
        }

        // Strict hardware-backed enrollment: NO silent downgrade to unauthenticated keys.
        showBiometricEnrollmentPrompt(availability.preferredMode)
    }

    private fun showBiometricEnrollmentPrompt(mode: BiometricMode) {
        val strongCipher = if (mode == BiometricMode.STRONG_CRYPTO) {
            viewModel.prepareStrongEnrollCipher()
        } else {
            null
        }
        if (mode == BiometricMode.STRONG_CRYPTO && strongCipher == null) {
            viewModel.setBiometricStatusError(getString(R.string.bio_enroll_error_strong))
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    activeBiometricPrompt = false
                    viewModel.markSystemPromptClosed()
                    if (mode == BiometricMode.STRONG_CRYPTO) {
                        val readyCipher = result.cryptoObject?.cipher ?: return
                        viewModel.completeStrongBiometricEnrollment(readyCipher)
                    } else {
                        viewModel.completeDeviceCredentialEnrollment()
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    activeBiometricPrompt = false
                    viewModel.markSystemPromptClosed()
                    if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        viewModel.setBiometricStatusError(getString(R.string.bio_enroll_error, errorCode, errString))
                    }
                }
            }
        )

        val promptInfo = BiometricHelper.buildPromptInfo(
            mode = mode,
            title = getString(R.string.bio_prompt_enroll_title),
            subtitle = getString(R.string.bio_prompt_enroll_subtitle),
            negativeText = getString(R.string.common_cancel)
        )

        try {
            activeBiometricPrompt = true
            viewModel.markSystemPromptOpened()
            if (mode == BiometricMode.STRONG_CRYPTO && strongCipher != null) {
                prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(strongCipher))
            } else {
                prompt.authenticate(promptInfo)
            }
        } catch (err: Exception) {
            activeBiometricPrompt = false
            viewModel.markSystemPromptClosed()
            viewModel.setBiometricStatusError(getString(R.string.bio_enroll_failed, err.message ?: ""))
        }
    }
}

@Composable
private fun BiometricOnboardingDialog(
    onEnable: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            HardenDialogWindow()
            Icon(
                imageVector = Icons.Outlined.Fingerprint,
                contentDescription = null,
                tint = com.localvault.pangolock.ui.VaultColors.Primary
            )
        },
        containerColor = com.localvault.pangolock.ui.VaultColors.SurfaceElevated,
        title = {
            Text(
                text = stringResource(R.string.onboarding_bio_title),
                color = com.localvault.pangolock.ui.VaultColors.TextPrimary
            )
        },
        text = {
            Text(
                text = stringResource(R.string.onboarding_bio_body),
                style = MaterialTheme.typography.bodyMedium,
                color = com.localvault.pangolock.ui.VaultColors.TextSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = onEnable) {
                Text(
                    text = stringResource(R.string.common_enable_now),
                    color = com.localvault.pangolock.ui.VaultColors.Primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.common_not_now),
                    color = com.localvault.pangolock.ui.VaultColors.TextSecondary
                )
            }
        }
    )
}
