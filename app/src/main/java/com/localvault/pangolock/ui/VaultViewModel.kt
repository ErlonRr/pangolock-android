package com.localvault.pangolock.ui

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localvault.pangolock.R
import com.localvault.pangolock.crypto.BiometricKeyWrapper
import com.localvault.pangolock.crypto.BiometricMode
import com.localvault.pangolock.crypto.ResumeCheckpointCrypto
import com.localvault.pangolock.crypto.ResumeCheckpointPayload
import com.localvault.pangolock.crypto.SealedResumeCheckpoint
import com.localvault.pangolock.crypto.UnlockedVault
import com.localvault.pangolock.crypto.VaultKeyManager
import com.localvault.pangolock.crypto.VaultSession
import com.localvault.pangolock.data.BackupInspection
import com.localvault.pangolock.data.DeleteAfterImportPolicy
import com.localvault.pangolock.data.DocumentKind
import com.localvault.pangolock.data.DocumentParser
import com.localvault.pangolock.data.DuplicateGroup
import com.localvault.pangolock.data.FailedUnlockEvent
import com.localvault.pangolock.data.FolderTreeNode
import com.localvault.pangolock.data.ImportProgress
import com.localvault.pangolock.data.MediaFilter
import com.localvault.pangolock.data.ParsedDocument
import com.localvault.pangolock.data.SourceDeleteCandidate
import com.localvault.pangolock.data.TransferKind
import com.localvault.pangolock.data.TransferProgress
import com.localvault.pangolock.data.VaultAuditReport
import com.localvault.pangolock.data.VaultFolder
import com.localvault.pangolock.data.VaultIndex
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.VaultMediaType
import com.localvault.pangolock.data.VaultOrganizer
import com.localvault.pangolock.data.VaultPerVaultPrefs
import com.localvault.pangolock.data.VaultPreferences
import com.localvault.pangolock.data.VaultRepository
import com.localvault.pangolock.data.VaultSortOrder
import java.io.File
import com.localvault.pangolock.player.PlaybackUiState
import com.localvault.pangolock.player.VaultPlayerController
import com.localvault.pangolock.service.VaultTransferService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher

enum class VaultAuthState {
    SETUP,
    LOCKED,
    UNLOCKED
}

data class PendingMediaStoreDelete(
    val uris: List<Uri>,
    val alreadyDeletedFiles: Int,
    val deletedFolders: Int,
    val unremovableFiles: Int
)

data class VaultUiState(
    val authState: VaultAuthState = VaultAuthState.SETUP,
    val isBusy: Boolean = false,
    val authError: String? = null,
    val isBiometricEnabled: Boolean = false,
    val isPrimaryVault: Boolean = true,
    val showBiometricOnboarding: Boolean = false,
    val autoPromptBiometric: Boolean = true,
    val autoLockDelaySeconds: Int = 0,
    val showThumbnails: Boolean = true,
    val isGridView: Boolean = false,
    val viewMode: Int = 0,
    val fastScrollOnLeft: Boolean = false,
    val readingKeepScreenSeconds: Int = 0,
    val panicShakeLock: Boolean = false,
    val deleteAfterImportPolicy: DeleteAfterImportPolicy = DeleteAfterImportPolicy.ASK,
    val heroCollapsed: Boolean = false,
    val unreadFailedAttempts: Int = 0,
    val failedUnlockLog: List<FailedUnlockEvent> = emptyList(),
    val sortOrder: VaultSortOrder = VaultSortOrder.DATE_DESC,
    val selectedItemIds: Set<String> = emptySet(),
    val allFolders: List<VaultFolder> = emptyList(),
    val folderTree: List<FolderTreeNode> = emptyList(),
    val biometricStatusError: String? = null,
    val passwordChangeError: String? = null,
    val passwordChangeSuccess: Boolean = false,
    val currentFolderId: String? = null,
    val breadcrumbs: List<VaultFolder> = emptyList(),
    val selectedFilter: MediaFilter = MediaFilter.ALL,
    val isGlobalFilterScope: Boolean = false,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val visibleFolders: List<VaultFolder> = emptyList(),
    val folderCounts: Map<String, Int> = emptyMap(),
    val folderSizes: Map<String, Long> = emptyMap(),
    val relativeFolderPaths: Map<String, String> = emptyMap(),
    val visibleItems: List<VaultItem> = emptyList(),
    val categoryCounts: Map<MediaFilter, Int> = emptyMap(),
    val totalStorageBytes: Long = 0L,
    val totalFolderCount: Int = 0,
    val totalItemCount: Int = 0,
    val activeVideoItem: VaultItem? = null,
    val activeVideoList: List<VaultItem> = emptyList(),
    val activeVideoIndex: Int = 0,
    val activePdfItem: VaultItem? = null,
    val initialPdfPageIndex: Int = 0,
    val activeDocumentItem: VaultItem? = null,
    val activeParsedDocument: ParsedDocument? = null,
    val initialDocScrollIndex: Int = 0,
    val initialDocSheetIndex: Int = 0,
    val pendingHomeScrollIndex: Int? = null,
    val activeImageItem: VaultItem? = null,
    val activeImageBytes: ByteArray? = null,
    val prevImageBytes: ByteArray? = null,
    val nextImageBytes: ByteArray? = null,
    val activeImageList: List<VaultItem> = emptyList(),
    val activeImageIndex: Int = 0,
    val isAudioSheetExpanded: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val isDoctorOpen: Boolean = false,
    val isNoteEditorOpen: Boolean = false,
    val editingNoteItem: VaultItem? = null,
    val editingNoteInitialContent: String = "",
    val doctorAuditReport: VaultAuditReport? = null,
    val doctorDuplicates: List<DuplicateGroup> = emptyList(),
    val doctorHasScannedDuplicates: Boolean = false,
    val doctorThumbnailsBytes: Long = 0L,
    val pendingBackupAudit: BackupInspection? = null,
    val backupAuditError: String? = null,
    val isImporting: Boolean = false,
    val transferProgress: TransferProgress? = null,
    val pendingRestore: BackupInspection? = null,
    val restoreError: String? = null,
    val pendingHiddenRestore: BackupInspection? = null,
    val hiddenRestoreError: String? = null,
    val pendingSourceDelete: SourceDeleteCandidate? = null,
    val pendingMediaStoreDelete: PendingMediaStoreDelete? = null,
    val hiddenVaultError: String? = null,
    val deleteVaultError: String? = null,
    val statusMessage: String? = null
)

class VaultViewModel(application: Application) : AndroidViewModel(application) {
    private val keyManager = VaultKeyManager(application)
    private val repository = VaultRepository(application)
    private val prefsStore = VaultPreferences(application)
    private val session = VaultSession()
    private var activeVaultId: String = VaultKeyManager.PRIMARY_VAULT_ID
    private var currentPrefs = prefsStore.load()
    private var backgroundedAtElapsedMs: Long? = null

    val playerController = VaultPlayerController(
        context = application,
        blobsDir = repository.blobsDir,
        keyProvider = { session.keyCopy() },
        scope = viewModelScope
    )

    val playbackState: StateFlow<PlaybackUiState> = playerController.state

    private var rawIndex = VaultIndex()

    private val sessionEpoch = AtomicLong(0L)
    @Volatile
    private var isAppInForeground: Boolean = true
    @Volatile
    private var pendingLockAfterTransfer: Boolean = false
    @Volatile
    private var systemPromptOpenedAtElapsedMs: Long? = null
    private var autoLockJob: Job? = null
    private var resumeReaperJob: Job? = null
    private var sealedResumeCheckpoint: SealedResumeCheckpoint? = null

    private var currentHomeScrollIndex: Int = 0
    private var currentPdfPageIndex: Int = 0
    private var currentDocScrollIndex: Int = 0
    private var currentDocSheetIndex: Int = 0
    private val folderScrollPositions = mutableMapOf<String?, Pair<Int, Int>>()

    private val preloadedImages = LinkedHashMap<String, ByteArray>()
    private var preloadJob: Job? = null
    private var recomputeJob: Job? = null
    private var searchDebounceJob: Job? = null

    private data class CachedIndexMetrics(
        val sourceIndex: VaultIndex,
        val allFoldersSorted: List<VaultFolder>,
        val folderTree: List<FolderTreeNode>,
        val folderCounts: Map<String, Int>,
        val folderSizes: Map<String, Long>,
        val totalStorageBytes: Long
    )
    private var cachedMetrics: CachedIndexMetrics? = null

    private var activeTransferJob: Job? = null
    private val transferCancelled = AtomicBoolean(false)
    private var pendingSharedUris: List<Uri> = emptyList()

    private fun savedSortOrder(): VaultSortOrder =
        runCatching { VaultSortOrder.valueOf(currentPrefs.sortOrderName) }.getOrDefault(VaultSortOrder.DATE_DESC)

    private fun savedDeleteAfterImportPolicy(): DeleteAfterImportPolicy =
        runCatching { DeleteAfterImportPolicy.valueOf(currentPrefs.deleteAfterImportPolicyName) }
            .getOrDefault(DeleteAfterImportPolicy.ASK)

    private fun beginBackgroundTransfer(initial: TransferProgress) {
        VaultTransferService.start(getApplication(), initial) { cancelActiveTransfer() }
    }

    private fun updateBackgroundTransfer(progress: TransferProgress) {
        VaultTransferService.updateProgress(progress)
    }

    private fun endBackgroundTransfer() {
        VaultTransferService.stop(getApplication())
    }

    fun markSystemPromptOpened() {
        systemPromptOpenedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    fun markSystemPromptClosed() {
        systemPromptOpenedAtElapsedMs = null
    }

    private fun isWithinSystemPromptGrace(): Boolean {
        val openedAt = systemPromptOpenedAtElapsedMs ?: return false
        return (SystemClock.elapsedRealtime() - openedAt) < SYSTEM_PROMPT_GRACE_MS
    }

    private val _uiState = MutableStateFlow(
        VaultUiState(
            authState = if (keyManager.hasVault()) VaultAuthState.LOCKED else VaultAuthState.SETUP,
            isBiometricEnabled = keyManager.isBiometricEnabled(),
            autoPromptBiometric = currentPrefs.autoPromptBiometric,
            autoLockDelaySeconds = currentPrefs.autoLockDelaySeconds,
            showThumbnails = currentPrefs.showThumbnails,
            isGridView = currentPrefs.viewMode != 0,
            viewMode = currentPrefs.viewMode,
            fastScrollOnLeft = currentPrefs.fastScrollOnLeft,
            readingKeepScreenSeconds = currentPrefs.readingKeepScreenSeconds,
            panicShakeLock = currentPrefs.panicShakeLock,
            deleteAfterImportPolicy = savedDeleteAfterImportPolicy(),
            sortOrder = savedSortOrder()
        )
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private fun str(@StringRes id: Int, vararg args: Any): String {
        val app = getApplication<Application>()
        val ctx = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val locales = AppCompatDelegate.getApplicationLocales()
            if (!locales.isEmpty) {
                val config = Configuration(app.resources.configuration).apply {
                    setLocales(LocaleList.forLanguageTags(locales.toLanguageTags()))
                }
                app.createConfigurationContext(config)
            } else {
                app
            }
        } else {
            app
        }
        return ctx.getString(id, *args)
    }

    fun dismissBiometricOnboarding() {
        _uiState.update { it.copy(showBiometricOnboarding = false) }
    }

    fun createVault(password: String) {
        if (password.length < VaultKeyManager.MIN_PASSWORD_LENGTH) {
            _uiState.update {
                it.copy(authError = str(R.string.setup_err_min_len, VaultKeyManager.MIN_PASSWORD_LENGTH))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val mvk = keyManager.createVault(password.toCharArray())
                    try {
                        session.unlock(mvk)
                        repository.loadIndex(mvk, VaultKeyManager.PRIMARY_VAULT_ID)
                    } finally {
                        Arrays.fill(mvk, 0.toByte())
                    }
                }
            }
            result.onSuccess { index ->
                activeVaultId = VaultKeyManager.PRIMARY_VAULT_ID
                rawIndex = index
                _uiState.update {
                    it.copy(
                        authState = VaultAuthState.UNLOCKED,
                        isPrimaryVault = true,
                        isBusy = false,
                        authError = null,
                        isBiometricEnabled = keyManager.isBiometricEnabled(),
                        showBiometricOnboarding = true,
                        currentFolderId = null,
                        selectedFilter = MediaFilter.ALL,
                        searchQuery = "",
                        statusMessage = str(R.string.msg_vault_created)
                    )
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, authError = err.message ?: str(R.string.msg_vault_create_error))
                }
            }
        }
    }

    private fun currentBootCount(): Int = runCatching {
        Settings.Global.getInt(getApplication<Application>().contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)

    private fun recordFailedUnlockAttempt(method: String): Pair<Int, Long> {
        val failures = currentPrefs.failedUnlockAttempts + 1
        val cooldownSec = when {
            failures >= 8 -> 300L
            failures == 7 -> 60L
            failures == 6 -> 30L
            failures == 5 -> 15L
            else -> 0L
        }
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        val boot = currentBootCount()
        val lockoutUntilWall = if (cooldownSec > 0L) nowWall + cooldownSec * 1000L else 0L
        val lockoutUntilElapsed = if (cooldownSec > 0L) nowElapsed + cooldownSec * 1000L else 0L
        val updatedLog = (currentPrefs.failedUnlockLog + FailedUnlockEvent(nowWall, method))
            .takeLast(VaultPreferences.MAX_FAILED_LOG_ENTRIES)
        currentPrefs = currentPrefs.copy(
            failedUnlockAttempts = failures,
            unlockLockoutUntilMs = lockoutUntilWall,
            unlockLockoutUntilElapsedMs = lockoutUntilElapsed,
            unlockLockoutBootCount = if (cooldownSec > 0L) boot else -1,
            unreadFailedAttempts = currentPrefs.unreadFailedAttempts + 1,
            failedUnlockLog = updatedLog
        )
        prefsStore.save(currentPrefs)
        return failures to cooldownSec
    }

    fun unlockWithPassword(password: String) {
        if (password.isEmpty()) {
            _uiState.update { it.copy(authError = str(R.string.unlock_err_empty)) }
            return
        }
        val remainingSec = VaultPreferences.computeRemainingLockoutSec(
            prefs = currentPrefs,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            currentBootCount = currentBootCount(),
            nowWallMs = System.currentTimeMillis()
        )
        if (remainingSec > 0L) {
            _uiState.update {
                it.copy(authError = str(R.string.unlock_err_locked, remainingSec.toInt()))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val unlocked = keyManager.unlockAnyVaultWithPassword(password.toCharArray())
            if (unlocked == null) {
                val (failures, cooldownSec) = recordFailedUnlockAttempt("PASSWORD")
                val msg = if (cooldownSec > 0L) {
                    str(R.string.unlock_err_wrong_cooldown, failures, cooldownSec.toInt())
                } else {
                    str(R.string.unlock_err_wrong)
                }
                _uiState.update { it.copy(isBusy = false, authError = msg) }
                return@launch
            }
            resetUnlockThrottle()
            completeUnlock(
                vaultId = unlocked.vaultId,
                isPrimary = unlocked.isPrimary,
                mvk = unlocked.masterKey
            )
        }
    }

    private fun resetUnlockThrottle() {
        if (currentPrefs.failedUnlockAttempts != 0 ||
            currentPrefs.unlockLockoutUntilMs != 0L ||
            currentPrefs.unlockLockoutUntilElapsedMs != 0L
        ) {
            currentPrefs = currentPrefs.copy(
                failedUnlockAttempts = 0,
                unlockLockoutUntilMs = 0L,
                unlockLockoutUntilElapsedMs = 0L,
                unlockLockoutBootCount = -1
            )
            prefsStore.save(currentPrefs)
        }
    }

    fun dismissFailedUnlockBanner() {
        if (currentPrefs.unreadFailedAttempts != 0) {
            currentPrefs = currentPrefs.copy(unreadFailedAttempts = 0)
            prefsStore.save(currentPrefs)
        }
        _uiState.update { it.copy(unreadFailedAttempts = 0) }
    }

    fun clearFailedUnlockLog() {
        currentPrefs = currentPrefs.copy(unreadFailedAttempts = 0, failedUnlockLog = emptyList())
        prefsStore.save(currentPrefs)
        _uiState.update { it.copy(unreadFailedAttempts = 0, failedUnlockLog = emptyList()) }
    }

    fun getSavedBiometricMode(): BiometricMode? = keyManager.getBiometricMode()

    fun prepareStrongUnlockCipher(): Cipher? {
        val iv = keyManager.getBiometricIv() ?: return null
        return runCatching {
            BiometricKeyWrapper.createStrongDecryptCipher(iv)
        }.getOrElse {
            _uiState.update {
                it.copy(authError = str(R.string.unlock_err_bio_invalid))
            }
            null
        }
    }

    fun unlockWithBiometricCipher(cipher: Cipher) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.unlockWithBiometricCipher(cipher)
            }
            if (mvk == null) {
                recordFailedUnlockAttempt("BIOMETRIC")
                _uiState.update {
                    it.copy(isBusy = false, authError = str(R.string.unlock_err_bio_failed))
                }
                return@launch
            }
            resetUnlockThrottle()
            completeUnlock(
                vaultId = VaultKeyManager.PRIMARY_VAULT_ID,
                isPrimary = true,
                mvk = mvk
            )
        }
    }

    fun unlockWithDeviceCredentialHardware() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.unlockWithDeviceCredentialHardware()
            }
            if (mvk == null) {
                _uiState.update {
                    it.copy(isBusy = false, authError = str(R.string.unlock_err_cred_unavailable))
                }
                return@launch
            }
            resetUnlockThrottle()
            completeUnlock(
                vaultId = VaultKeyManager.PRIMARY_VAULT_ID,
                isPrimary = true,
                mvk = mvk
            )
        }
    }

    fun prepareStrongEnrollCipher(): Cipher? {
        return runCatching {
            BiometricKeyWrapper.createFreshStrongEncryptCipher()
        }.getOrNull()
    }

    fun completeStrongBiometricEnrollment(cipher: Cipher) {
        val keyCopy = session.keyCopy() ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { keyManager.enableBiometricStrong(keyCopy, cipher) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        isBiometricEnabled = true,
                        showBiometricOnboarding = false,
                        biometricStatusError = null,
                        statusMessage = str(R.string.bio_activated_strong)
                    )
                }
            }.onFailure { err ->
                val msg = str(R.string.bio_activation_error, err.message ?: "")
                _uiState.update {
                    it.copy(
                        biometricStatusError = msg,
                        statusMessage = msg
                    )
                }
            }
        }
    }

    fun completeDeviceCredentialEnrollment() {
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { keyManager.enableDeviceCredentialHardware(keyCopy) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch != sessionEpoch.get()) return@launch
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        isBiometricEnabled = true,
                        showBiometricOnboarding = false,
                        biometricStatusError = null,
                        statusMessage = str(R.string.bio_activated_devcred)
                    )
                }
            }.onFailure { err ->
                val msg = str(R.string.bio_activation_error, err.message ?: "")
                _uiState.update {
                    it.copy(
                        biometricStatusError = msg,
                        statusMessage = msg
                    )
                }
            }
        }
    }

    fun setBiometricStatusError(error: String?) {
        _uiState.update { it.copy(biometricStatusError = error) }
    }

    fun setAutoPromptBiometric(enabled: Boolean) {
        currentPrefs = currentPrefs.copy(autoPromptBiometric = enabled)
        prefsStore.save(currentPrefs)
        _uiState.update { it.copy(autoPromptBiometric = enabled) }
    }

    private fun currentPerVaultPrefsSnapshot(): VaultPerVaultPrefs {
        val s = _uiState.value
        return VaultPerVaultPrefs(
            viewMode = s.viewMode,
            sortOrderName = s.sortOrder.name,
            showThumbnails = s.showThumbnails,
            fastScrollOnLeft = s.fastScrollOnLeft,
            readingKeepScreenSeconds = s.readingKeepScreenSeconds,
            panicShakeLock = s.panicShakeLock,
            deleteAfterImportPolicyName = s.deleteAfterImportPolicy.name,
            heroCollapsed = s.heroCollapsed
        )
    }

    private fun persistActiveVaultPrefs() {
        val snapshot = currentPerVaultPrefsSnapshot()
        // Keep Primary vault prefs also aligned as legacy fallback; NEVER let hidden secondary vaults bleed globally.
        if (_uiState.value.isPrimaryVault) {
            currentPrefs = currentPrefs.copy(
                viewMode = snapshot.viewMode,
                isGridView = snapshot.viewMode != 0,
                sortOrderName = snapshot.sortOrderName,
                showThumbnails = snapshot.showThumbnails,
                fastScrollOnLeft = snapshot.fastScrollOnLeft,
                readingKeepScreenSeconds = snapshot.readingKeepScreenSeconds,
                panicShakeLock = snapshot.panicShakeLock,
                deleteAfterImportPolicyName = snapshot.deleteAfterImportPolicyName
            )
            prefsStore.save(currentPrefs)
        }
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.saveVaultPrefs(keyCopy, snapshot, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch == sessionEpoch.get()) {
                res.onSuccess { rawIndex = it }
            }
        }
    }

    fun setShowThumbnails(enabled: Boolean) {
        if (!enabled) repository.thumbnailStore.clearMemoryCache()
        _uiState.update { it.copy(showThumbnails = enabled) }
        persistActiveVaultPrefs()
    }

    fun toggleViewMode() {
        cycleViewMode()
    }

    fun cycleViewMode() {
        val nextMode = (_uiState.value.viewMode + 1) % 3
        _uiState.update { it.copy(viewMode = nextMode, isGridView = nextMode != 0) }
        persistActiveVaultPrefs()
    }

    fun setFastScrollOnLeft(onLeft: Boolean) {
        _uiState.update { it.copy(fastScrollOnLeft = onLeft) }
        persistActiveVaultPrefs()
    }

    fun setReadingKeepScreenSeconds(seconds: Int) {
        val safe = seconds.takeIf { it == 0 || it == 120 || it == 180 } ?: 0
        _uiState.update { it.copy(readingKeepScreenSeconds = safe) }
        persistActiveVaultPrefs()
    }

    fun setPanicShakeLock(enabled: Boolean) {
        _uiState.update { it.copy(panicShakeLock = enabled) }
        persistActiveVaultPrefs()
    }

    fun setDeleteAfterImportPolicy(policy: DeleteAfterImportPolicy) {
        _uiState.update { it.copy(deleteAfterImportPolicy = policy) }
        persistActiveVaultPrefs()
    }

    fun toggleHeroCollapsed() {
        _uiState.update { it.copy(heroCollapsed = !it.heroCollapsed) }
        persistActiveVaultPrefs()
    }

    fun confirmDeleteSourceOriginals() {
        val candidate = _uiState.value.pendingSourceDelete ?: return
        _uiState.update { it.copy(pendingSourceDelete = null) }
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            executeSourceDeletion(candidate, epoch)
        }
    }

    fun dismissDeleteSourceOriginals() {
        _uiState.update { it.copy(pendingSourceDelete = null) }
    }

    fun consumePendingMediaStoreDelete() {
        _uiState.update { it.copy(pendingMediaStoreDelete = null) }
    }

    fun onMediaStoreDeleteResult(pending: PendingMediaStoreDelete, approved: Boolean) {
        val totalDeleted = pending.alreadyDeletedFiles + if (approved) pending.uris.size else 0
        val unremovable = pending.unremovableFiles + if (approved) 0 else pending.uris.size
        val msg = formatSourceDeleteMessage(
            deletedFiles = totalDeleted,
            deletedFolders = pending.deletedFolders,
            unremovableFiles = unremovable
        )
        _uiState.update { it.copy(statusMessage = msg) }
    }

    private suspend fun executeSourceDeletion(candidate: SourceDeleteCandidate, epoch: Long) {
        val outcome = withContext(Dispatchers.IO) {
            repository.deleteSourceOriginals(candidate)
        }
        if (epoch != sessionEpoch.get()) return
        if (outcome.pendingMediaStoreUris.isNotEmpty() && isAppInForeground && !pendingLockAfterTransfer) {
            _uiState.update {
                it.copy(
                    pendingMediaStoreDelete = PendingMediaStoreDelete(
                        uris = outcome.pendingMediaStoreUris,
                        alreadyDeletedFiles = outcome.deletedFiles,
                        deletedFolders = outcome.deletedFolders,
                        unremovableFiles = outcome.unremovableFiles
                    )
                )
            }
        } else {
            val totalUnremovable = outcome.unremovableFiles + outcome.pendingMediaStoreUris.size
            val msg = formatSourceDeleteMessage(
                deletedFiles = outcome.deletedFiles,
                deletedFolders = outcome.deletedFolders,
                unremovableFiles = totalUnremovable
            )
            _uiState.update { it.copy(statusMessage = msg) }
        }
    }

    private fun formatSourceDeleteMessage(
        deletedFiles: Int,
        deletedFolders: Int,
        unremovableFiles: Int
    ): String {
        val base = when {
            deletedFiles > 0 && deletedFolders > 0 ->
                str(R.string.delete_originals_done_files_folders, deletedFiles, deletedFolders)
            deletedFiles == 1 ->
                str(R.string.delete_originals_done_one)
            deletedFiles > 1 ->
                str(R.string.delete_originals_done_many, deletedFiles)
            deletedFolders > 0 ->
                str(R.string.delete_originals_done_folders, deletedFolders)
            else ->
                str(R.string.delete_originals_none_deleted)
        }
        return if (unremovableFiles > 0 && (deletedFiles > 0 || deletedFolders > 0)) {
            "$base ${str(R.string.delete_originals_unremovable_suffix, unremovableFiles)}"
        } else if (unremovableFiles > 0) {
            str(R.string.delete_originals_unremovable_only, unremovableFiles)
        } else {
            base
        }
    }

    fun saveFolderScroll(folderId: String?, index: Int, offset: Int) {
        folderScrollPositions[folderId] = index to offset
        if (folderId == _uiState.value.currentFolderId) {
            currentHomeScrollIndex = index
        }
    }

    fun getFolderScroll(folderId: String?): Pair<Int, Int> =
        folderScrollPositions[folderId] ?: (0 to 0)

    fun consumePendingHomeScroll() {
        _uiState.update { it.copy(pendingHomeScrollIndex = null) }
    }

    fun onPdfPageChanged(pageIndex: Int) {
        currentPdfPageIndex = pageIndex.coerceAtLeast(0)
    }

    fun onDocumentPositionChanged(scrollIndex: Int, sheetIndex: Int) {
        currentDocScrollIndex = scrollIndex.coerceAtLeast(0)
        currentDocSheetIndex = sheetIndex.coerceAtLeast(0)
    }

    fun getFolderPathForItem(item: VaultItem): String {
        return VaultOrganizer.buildRelativeFolderPath(rawIndex.folders, item.folderId, null) ?: "Home"
    }

    fun setGlobalFilterScope(global: Boolean) {
        _uiState.update { it.copy(isGlobalFilterScope = global) }
        recomputeVisibleState()
    }

    fun setSortOrder(order: VaultSortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
        persistActiveVaultPrefs()
        recomputeVisibleState()
    }

    fun toggleItemSelection(itemId: String) {
        _uiState.update { state ->
            val next = if (itemId in state.selectedItemIds) {
                state.selectedItemIds - itemId
            } else {
                state.selectedItemIds + itemId
            }
            state.copy(selectedItemIds = next)
        }
    }

    fun selectAllVisibleItems() {
        _uiState.update { state ->
            state.copy(selectedItemIds = state.visibleItems.map { it.id }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedItemIds = emptySet()) }
    }

    fun moveItems(itemIds: Set<String>, targetFolderId: String?) {
        if (itemIds.isEmpty()) return
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.moveItems(keyCopy, itemIds, targetFolderId, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch != sessionEpoch.get()) return@launch
            res.onSuccess { updated ->
                rawIndex = updated
                _uiState.update {
                    it.copy(
                        selectedItemIds = emptySet(),
                        statusMessage = if (itemIds.size == 1) str(R.string.msg_file_moved_one) else str(R.string.msg_file_moved_many, itemIds.size)
                    )
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_file_move_error)) }
            }
        }
    }

    fun deleteSelectedItems() {
        val ids = _uiState.value.selectedItemIds
        if (ids.isEmpty()) return
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.deleteItems(keyCopy, ids, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch != sessionEpoch.get()) return@launch
            res.onSuccess { updated ->
                rawIndex = updated
                val activeId = playbackState.value.activeItem?.id
                if (activeId != null && activeId in ids) {
                    playerController.stopAndClear()
                }
                val activeDocId = _uiState.value.activeDocumentItem?.id
                if (activeDocId != null && activeDocId in ids) {
                    closeDocumentViewer()
                }
                _uiState.update {
                    it.copy(
                        selectedItemIds = emptySet(),
                        statusMessage = if (ids.size == 1) str(R.string.msg_file_deleted_one) else str(R.string.msg_file_deleted_many, ids.size)
                    )
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_bulk_delete_error)) }
            }
        }
    }

    suspend fun loadThumbnail(item: VaultItem): Bitmap? {
        if (!_uiState.value.showThumbnails) return null
        val keyCopy = session.keyCopy() ?: return null
        return withContext(Dispatchers.IO) {
            try {
                repository.thumbnailStore.loadOrGenerateBitmap(item, repository.getBlobFile(item), keyCopy)
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
        }
    }

    fun openPdfKeyAndBlob(item: VaultItem): Pair<File, ByteArray>? {
        val keyCopy = session.keyCopy() ?: return null
        return runCatching { repository.getBlobFile(item) to keyCopy }
            .onFailure { Arrays.fill(keyCopy, 0.toByte()) }
            .getOrNull()
    }

    fun queueSharedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_uiState.value.authState == VaultAuthState.UNLOCKED) {
            importUris(uris)
        } else {
            pendingSharedUris = pendingSharedUris + uris
            _uiState.update {
                it.copy(
                    authError = null,
                    statusMessage = str(R.string.msg_shared_queued, pendingSharedUris.size)
                )
            }
        }
    }

    fun setAutoLockDelaySeconds(seconds: Int) {
        currentPrefs = currentPrefs.copy(autoLockDelaySeconds = seconds)
        prefsStore.save(currentPrefs)
        _uiState.update { it.copy(autoLockDelaySeconds = seconds) }
    }

    fun canCreateHiddenVault(): Boolean = keyManager.canCreateAdditionalVault()

    fun clearHiddenVaultError() {
        _uiState.update { it.copy(hiddenVaultError = null) }
    }

    fun clearDeleteVaultError() {
        _uiState.update { it.copy(deleteVaultError = null) }
    }

    fun dismissPendingHiddenRestore() {
        _uiState.update { it.copy(pendingHiddenRestore = null, hiddenRestoreError = null) }
    }

    fun createHiddenVault(password: String) {
        if (password.length < VaultKeyManager.MIN_PASSWORD_LENGTH) {
            _uiState.update {
                it.copy(hiddenVaultError = str(R.string.setup_err_min_len, VaultKeyManager.MIN_PASSWORD_LENGTH))
            }
            return
        }
        if (!keyManager.canCreateAdditionalVault()) {
            _uiState.update {
                it.copy(hiddenVaultError = str(R.string.hidden_vault_err_limit, VaultKeyManager.MAX_TOTAL_VAULTS))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, hiddenVaultError = null) }
            val isDuplicate = keyManager.isPasswordUsedByAnyVault(password.toCharArray())
            if (isDuplicate) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        hiddenVaultError = str(R.string.hidden_vault_err_duplicate_pwd)
                    )
                }
                return@launch
            }
            val result = withContext(Dispatchers.Default) {
                runCatching { keyManager.createHiddenVault(password.toCharArray()) }
            }
            result.onSuccess { created ->
                switchSessionToVault(created)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        hiddenVaultError = err.message ?: str(R.string.msg_vault_create_error)
                    )
                }
            }
        }
    }

    fun inspectBackupForHiddenVault(treeUri: Uri) {
        if (!keyManager.canCreateAdditionalVault()) {
            _uiState.update {
                it.copy(statusMessage = str(R.string.hidden_vault_err_limit, VaultKeyManager.MAX_TOTAL_VAULTS))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, hiddenRestoreError = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { repository.inspectBackupTree(treeUri) }
            }
            result.onSuccess { inspection ->
                _uiState.update {
                    it.copy(isBusy = false, pendingHiddenRestore = inspection, hiddenRestoreError = null)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = err.message ?: str(R.string.restore_err_invalid_dir)
                    )
                }
            }
        }
    }

    fun confirmRestoreIntoHiddenVault(password: String) {
        val inspection = _uiState.value.pendingHiddenRestore ?: return
        if (password.isEmpty()) {
            _uiState.update { it.copy(hiddenRestoreError = str(R.string.restore_err_empty_pwd)) }
            return
        }
        if (!keyManager.canCreateAdditionalVault()) {
            _uiState.update {
                it.copy(hiddenRestoreError = str(R.string.hidden_vault_err_limit, VaultKeyManager.MAX_TOTAL_VAULTS))
            }
            return
        }
        transferCancelled.set(false)
        val epoch = sessionEpoch.get()
        activeTransferJob = viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, hiddenRestoreError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.verifyPasswordAgainstHeaderJson(inspection.headerJson, password.toCharArray())
            }
            if (mvk == null) {
                _uiState.update { it.copy(isBusy = false, hiddenRestoreError = str(R.string.restore_err_wrong_pwd)) }
                return@launch
            }
            val isDuplicate = keyManager.isPasswordUsedByAnyVault(password.toCharArray())
            if (isDuplicate) {
                Arrays.fill(mvk, 0.toByte())
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        hiddenRestoreError = str(R.string.hidden_vault_err_duplicate_pwd)
                    )
                }
                return@launch
            }

            val newVaultId = UUID.randomUUID().toString()
            val initialProgress = TransferProgress(
                kind = TransferKind.RESTORE,
                processedFiles = 0,
                totalFiles = inspection.blobNodes.size,
                totalBytes = inspection.totalBytes,
                currentFileName = str(R.string.transfer_preparing_restore)
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    pendingHiddenRestore = null,
                    transferProgress = initialProgress
                )
            }
            beginBackgroundTransfer(initialProgress)

            val restoreResult = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val completed = repository.restoreEncryptedVaultFromTree(
                            inspection = inspection,
                            vaultId = newVaultId,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = progress) }
                                    updateBackgroundTransfer(progress)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                        if (completed) {
                            keyManager.installPortableHeaderJson(inspection.headerJson, newVaultId)
                        }
                        completed
                    }
                }
            } finally {
                endBackgroundTransfer()
            }

            if (epoch != sessionEpoch.get()) {
                Arrays.fill(mvk, 0.toByte())
                return@launch
            }

            restoreResult.onSuccess { completed ->
                if (!completed) {
                    Arrays.fill(mvk, 0.toByte())
                    _uiState.update {
                        it.copy(
                            transferProgress = null,
                            statusMessage = str(R.string.restore_cancelled)
                        )
                    }
                } else {
                    _uiState.update { it.copy(transferProgress = null) }
                    if (isAppInForeground && !pendingLockAfterTransfer) {
                        switchSessionToVault(
                            UnlockedVault(vaultId = newVaultId, isPrimary = false, masterKey = mvk)
                        )
                    } else {
                        Arrays.fill(mvk, 0.toByte())
                        pendingLockAfterTransfer = false
                        lockVault()
                    }
                }
            }.onFailure { err ->
                Arrays.fill(mvk, 0.toByte())
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        statusMessage = str(R.string.restore_error, err.message ?: str(R.string.common_unknown_error))
                    )
                }
            }
        }
    }

    fun deleteCurrentSecondaryVault(password: String) {
        val vaultId = activeVaultId
        if (vaultId == VaultKeyManager.PRIMARY_VAULT_ID) return
        if (password.isEmpty()) {
            _uiState.update { it.copy(deleteVaultError = str(R.string.pwd_err_current_empty)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, deleteVaultError = null) }
            val valid = withContext(Dispatchers.Default) {
                keyManager.verifyVaultPassword(vaultId, password.toCharArray())
            }
            if (!valid) {
                _uiState.update { it.copy(isBusy = false, deleteVaultError = str(R.string.pwd_err_wrong)) }
                return@launch
            }
            val indexSnapshot = rawIndex
            withContext(Dispatchers.IO) {
                repository.deleteSecondaryVaultData(vaultId, indexSnapshot)
                keyManager.deleteSecondaryVaultHeader(vaultId)
            }
            lockVault()
        }
    }

    private suspend fun switchSessionToVault(target: UnlockedVault) {
        clearSealedResumeCheckpoint()
        clearViewerRuntimeState()
        sessionEpoch.incrementAndGet()
        playerController.stopAndClear()
        repository.thumbnailStore.clearMemoryCache()
        wipeActiveImageBytes()
        closeDocumentViewer()
        session.wipe()
        _uiState.update {
            it.copy(
                isSettingsOpen = false,
                hiddenVaultError = null,
                deleteVaultError = null,
                pendingSourceDelete = null,
                pendingMediaStoreDelete = null,
                showBiometricOnboarding = false,
                selectedItemIds = emptySet(),
                activeVideoItem = null,
                activeVideoList = emptyList(),
                activePdfItem = null,
                activeImageItem = null,
                activeImageBytes = null
            )
        }
        completeUnlock(
            vaultId = target.vaultId,
            isPrimary = target.isPrimary,
            mvk = target.masterKey
        )
    }

    fun changeMasterPassword(currentPassword: String, newPassword: String) {
        val targetVaultId = activeVaultId
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, passwordChangeError = null, passwordChangeSuccess = false) }
            val curValid = withContext(Dispatchers.Default) {
                keyManager.verifyVaultPassword(targetVaultId, currentPassword.toCharArray())
            }
            if (!curValid) {
                _uiState.update {
                    it.copy(isBusy = false, passwordChangeError = str(R.string.pwd_err_wrong))
                }
                return@launch
            }
            val collides = keyManager.isPasswordUsedByAnyVault(
                password = newPassword.toCharArray(),
                excludeVaultId = targetVaultId
            )
            if (collides) {
                _uiState.update {
                    it.copy(isBusy = false, passwordChangeError = str(R.string.pwd_err_choose_different))
                }
                return@launch
            }
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    keyManager.changeMasterPassword(
                        currentPassword = currentPassword.toCharArray(),
                        newPassword = newPassword.toCharArray(),
                        vaultId = targetVaultId
                    )
                }
            }
            result.onSuccess { changed ->
                if (changed) {
                    val isPrimary = targetVaultId == VaultKeyManager.PRIMARY_VAULT_ID
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            isBiometricEnabled = if (isPrimary) false else it.isBiometricEnabled,
                            passwordChangeError = null,
                            passwordChangeSuccess = true,
                            statusMessage = str(
                                if (isPrimary) R.string.pwd_updated_msg else R.string.pwd_updated_secondary_msg
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(isBusy = false, passwordChangeError = str(R.string.pwd_err_wrong))
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, passwordChangeError = err.message ?: str(R.string.pwd_err_generic))
                }
            }
        }
    }

    fun clearPasswordChangeState() {
        _uiState.update { it.copy(passwordChangeError = null, passwordChangeSuccess = false) }
    }

    fun postStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun disableBiometric() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                keyManager.disableBiometric()
            }
            _uiState.update {
                it.copy(
                    isBiometricEnabled = false,
                    statusMessage = str(R.string.bio_disabled)
                )
            }
        }
    }

    private fun clearSealedResumeCheckpoint() {
        resumeReaperJob?.cancel()
        resumeReaperJob = null
        sealedResumeCheckpoint?.let { ResumeCheckpointCrypto.wipe(it) }
        sealedResumeCheckpoint = null
    }

    private fun captureSealedResumeCheckpoint() {
        val state = _uiState.value
        if (state.authState != VaultAuthState.UNLOCKED) return
        val keyCopy = session.keyCopy() ?: return
        try {
            val viewerKind: String
            val viewerItemId: String?
            var videoPos = 0L
            when {
                state.activeVideoItem != null -> {
                    viewerKind = "VIDEO"
                    viewerItemId = state.activeVideoItem.id
                    videoPos = playbackState.value.positionMs.coerceAtLeast(0L)
                }
                state.activeImageItem != null -> {
                    viewerKind = "IMAGE"
                    viewerItemId = state.activeImageItem.id
                }
                state.activePdfItem != null -> {
                    viewerKind = "PDF"
                    viewerItemId = state.activePdfItem.id
                }
                state.activeDocumentItem != null -> {
                    viewerKind = "DOC"
                    viewerItemId = state.activeDocumentItem.id
                }
                else -> {
                    viewerKind = "NONE"
                    viewerItemId = null
                }
            }
            val payload = ResumeCheckpointPayload(
                folderId = state.currentFolderId,
                filterName = state.selectedFilter.name,
                isGlobalFilterScope = state.isGlobalFilterScope,
                homeScrollIndex = currentHomeScrollIndex,
                viewerKind = viewerKind,
                itemId = viewerItemId,
                videoPositionMs = videoPos,
                pdfPageIndex = currentPdfPageIndex,
                docScrollIndex = currentDocScrollIndex,
                docSheetIndex = currentDocSheetIndex
            )
            val expiresAt = SystemClock.elapsedRealtime() + RESUME_TTL_MS
            clearSealedResumeCheckpoint()
            sealedResumeCheckpoint = ResumeCheckpointCrypto.seal(
                payload = payload,
                masterKey = keyCopy,
                vaultId = activeVaultId,
                expiresAtElapsedMs = expiresAt
            )
            resumeReaperJob = viewModelScope.launch {
                delay(RESUME_TTL_MS)
                clearSealedResumeCheckpoint()
            }
        } catch (_: Throwable) {
            clearSealedResumeCheckpoint()
        } finally {
            Arrays.fill(keyCopy, 0.toByte())
        }
    }

    private fun clearViewerRuntimeState() {
        currentHomeScrollIndex = 0
        currentPdfPageIndex = 0
        currentDocScrollIndex = 0
        currentDocSheetIndex = 0
        folderScrollPositions.clear()
        clearPreloadedImages()
    }

    fun lockVault(preserveResume: Boolean = false) {
        if (_uiState.value.authState == VaultAuthState.SETUP) return
        if (preserveResume) {
            captureSealedResumeCheckpoint()
        } else {
            clearSealedResumeCheckpoint()
        }
        sessionEpoch.incrementAndGet()
        autoLockJob?.cancel()
        autoLockJob = null
        backgroundedAtElapsedMs = null
        systemPromptOpenedAtElapsedMs = null
        pendingLockAfterTransfer = false
        transferCancelled.set(true)
        activeTransferJob?.cancel()
        activeTransferJob = null
        endBackgroundTransfer()
        playerController.stopAndClear()
        repository.thumbnailStore.clearMemoryCache()
        wipeActiveImageBytes()
        clearViewerRuntimeState()
        session.wipe()
        activeVaultId = VaultKeyManager.PRIMARY_VAULT_ID
        rawIndex = VaultIndex()
        _uiState.update {
            VaultUiState(
                authState = if (keyManager.hasVault()) VaultAuthState.LOCKED else VaultAuthState.SETUP,
                isBiometricEnabled = keyManager.isBiometricEnabled(),
                autoPromptBiometric = currentPrefs.autoPromptBiometric,
                autoLockDelaySeconds = currentPrefs.autoLockDelaySeconds,
                showThumbnails = currentPrefs.showThumbnails,
                isGridView = currentPrefs.viewMode != 0,
                viewMode = currentPrefs.viewMode,
                fastScrollOnLeft = currentPrefs.fastScrollOnLeft,
                readingKeepScreenSeconds = currentPrefs.readingKeepScreenSeconds,
                panicShakeLock = currentPrefs.panicShakeLock,
                deleteAfterImportPolicy = savedDeleteAfterImportPolicy(),
                sortOrder = savedSortOrder()
            )
        }
    }

    fun onAppStopped() {
        isAppInForeground = false
        if (_uiState.value.authState != VaultAuthState.UNLOCKED) return
        // Always pause decrypted audio/video immediately on background, even during active transfers.
        playerController.player.pause()
        if (activeTransferJob?.isActive == true) {
            pendingLockAfterTransfer = true
            return
        }
        if (isWithinSystemPromptGrace()) {
            // Even during a system prompt, bound the background grace window and never leave unlocked forever.
            backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
            scheduleAutoLockTimer(SYSTEM_PROMPT_GRACE_MS)
            return
        }
        if (currentPrefs.autoLockDelaySeconds <= 0) {
            lockVault(preserveResume = true)
        } else {
            backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
            scheduleAutoLockTimer(currentPrefs.autoLockDelaySeconds * 1000L)
        }
    }

    fun onAppStarted() {
        isAppInForeground = true
        autoLockJob?.cancel()
        autoLockJob = null
        val ts = backgroundedAtElapsedMs ?: return
        backgroundedAtElapsedMs = null
        val maxAllowedMs = if (isWithinSystemPromptGrace()) {
            SYSTEM_PROMPT_GRACE_MS
        } else {
            currentPrefs.autoLockDelaySeconds * 1000L
        }
        val elapsedMs = SystemClock.elapsedRealtime() - ts
        if (elapsedMs >= maxAllowedMs &&
            _uiState.value.authState == VaultAuthState.UNLOCKED &&
            activeTransferJob?.isActive != true
        ) {
            lockVault(preserveResume = true)
        }
    }

    fun onScreenOff() {
        if (_uiState.value.authState != VaultAuthState.UNLOCKED) return
        // Security invariant: never let decrypted media play with the screen off, even during active transfers.
        playerController.stopAndClear()
        if (activeTransferJob?.isActive == true) {
            pendingLockAfterTransfer = true
            wipeActiveImageBytes()
            clearPreloadedImages()
            _uiState.update {
                it.copy(
                    activeVideoItem = null,
                    activeVideoList = emptyList(),
                    activePdfItem = null,
                    activeDocumentItem = null,
                    activeParsedDocument = null,
                    activeImageItem = null,
                    activeImageBytes = null,
                    isAudioSheetExpanded = false
                )
            }
        } else {
            lockVault(preserveResume = true)
        }
    }

    private fun scheduleAutoLockTimer(delayMs: Long) {
        autoLockJob?.cancel()
        autoLockJob = viewModelScope.launch {
            delay(delayMs)
            if (!isAppInForeground && activeTransferJob?.isActive != true) {
                lockVault(preserveResume = true)
            }
        }
    }

    private fun finishTransferAndCheckLock() {
        if (pendingLockAfterTransfer || (!isAppInForeground && _uiState.value.authState == VaultAuthState.UNLOCKED)) {
            pendingLockAfterTransfer = false
            lockVault(preserveResume = true)
        }
    }

    fun cancelActiveTransfer() {
        transferCancelled.set(true)
        _uiState.update { it.copy(statusMessage = str(R.string.transfer_cancelling)) }
    }

    fun openFolder(folderId: String?) {
        _uiState.update {
            it.copy(
                currentFolderId = folderId,
                selectedFilter = MediaFilter.ALL,
                isGlobalFilterScope = false
            )
        }
        recomputeVisibleState()
    }

    fun navigateUp(): Boolean {
        val current = _uiState.value.currentFolderId ?: return false
        val parent = rawIndex.folders.firstOrNull { it.id == current }?.parentId
        _uiState.update {
            it.copy(
                currentFolderId = parent,
                isGlobalFilterScope = false
            )
        }
        recomputeVisibleState()
        return true
    }

    fun selectFilter(filter: MediaFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
        recomputeVisibleState()
    }

    fun toggleSearch() {
        _uiState.update {
            val nextVisible = !it.isSearchVisible
            it.copy(
                isSearchVisible = nextVisible,
                searchQuery = if (nextVisible) it.searchQuery else ""
            )
        }
        recomputeVisibleState()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchDebounceJob?.cancel()
        searchDebounceJob = viewModelScope.launch {
            if (query.isNotEmpty()) delay(120L)
            recomputeVisibleState()
        }
    }

    fun moveFolder(folderId: String, targetParentId: String?) {
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.moveFolder(keyCopy, folderId, targetParentId, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                _uiState.update { it.copy(statusMessage = str(R.string.msg_folder_moved)) }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_move_error)) }
            }
        }
    }

    fun toggleFavoriteForSelected() {
        val ids = _uiState.value.selectedItemIds
        if (ids.isEmpty()) return
        val selectedItems = rawIndex.items.filter { it.id in ids }
        val targetFav = selectedItems.any { !it.isFavorite }
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.setFavoriteForItems(keyCopy, ids, targetFav, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                _uiState.update { it.copy(selectedItemIds = emptySet()) }
                recomputeVisibleState()
            }
        }
    }

    fun exportSelectedItems(destinationTreeUri: Uri) {
        val ids = _uiState.value.selectedItemIds
        val items = rawIndex.items.filter { it.id in ids }
        if (items.isEmpty()) return
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        val totalBytes = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initial = TransferProgress(
                kind = TransferKind.EXPORT,
                processedFiles = 0,
                totalFiles = items.size,
                totalBytes = totalBytes,
                currentFileName = str(R.string.transfer_preparing_export)
            )
            _uiState.update { it.copy(selectedItemIds = emptySet(), transferProgress = initial) }
            beginBackgroundTransfer(initial)
            val res = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.exportSelectedItems(
                            masterKey = keyCopy,
                            items = items,
                            destinationTreeUri = destinationTreeUri,
                            onProgress = { p ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = p) }
                                    updateBackgroundTransfer(p)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            res.onSuccess { summary ->
                val msg = when {
                    summary.cancelled -> str(R.string.msg_export_cancelled)
                    summary.failedFiles == 0 -> str(R.string.msg_export_batch_ok, summary.exportedFiles)
                    else -> str(R.string.msg_export_folder_partial, summary.exportedFiles, summary.failedFiles)
                }
                _uiState.update { it.copy(transferProgress = null, statusMessage = msg) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(transferProgress = null, statusMessage = err.message ?: str(R.string.common_unknown_error))
                }
            }
            finishTransferAndCheckLock()
        }
    }

    fun openNewNoteEditor() {
        _uiState.update {
            it.copy(
                isNoteEditorOpen = true,
                editingNoteItem = null,
                editingNoteInitialContent = ""
            )
        }
    }

    fun openEditNoteEditor(item: VaultItem) {
        if (item.sizeBytes > VaultRepository.MAX_NOTE_BYTES) {
            _uiState.update { it.copy(statusMessage = str(R.string.note_too_large)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val textRes = withContext(Dispatchers.IO) {
                var bytes: ByteArray? = null
                try {
                    runCatching {
                        val dec = repository.decryptItemToMemory(keyCopy, item)
                        bytes = dec
                        String(dec, Charsets.UTF_8)
                    }
                } finally {
                    bytes?.let { Arrays.fill(it, 0.toByte()) }
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch != sessionEpoch.get()) return@launch
            textRes.onSuccess { text ->
                closeDocumentViewer()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isNoteEditorOpen = true,
                        editingNoteItem = item,
                        editingNoteInitialContent = text
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = err.message ?: str(R.string.common_unknown_error))
                }
            }
        }
    }

    fun closeNoteEditor() {
        _uiState.update {
            it.copy(
                isNoteEditorOpen = false,
                editingNoteItem = null,
                editingNoteInitialContent = ""
            )
        }
    }

    fun savePrivateNote(title: String, content: String) {
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        val existingId = _uiState.value.editingNoteItem?.id
        val folderId = _uiState.value.editingNoteItem?.folderId ?: _uiState.value.currentFolderId
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching {
                        repository.createOrUpdateTextNote(
                            masterKey = keyCopy,
                            folderId = folderId,
                            existingItemId = existingId,
                            rawTitle = title,
                            content = content,
                            vaultId = vaultId
                        )
                    }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch != sessionEpoch.get()) return@launch
            res.onSuccess { (updatedIndex, _) ->
                rawIndex = updatedIndex
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        isNoteEditorOpen = false,
                        editingNoteItem = null,
                        editingNoteInitialContent = "",
                        statusMessage = str(R.string.note_saved)
                    )
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = err.message ?: str(R.string.common_unknown_error))
                }
            }
        }
    }

    fun setDoctorOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isDoctorOpen = open,
                doctorThumbnailsBytes = if (open) {
                    repository.thumbnailStore.calculateThumbnailsBytesForItems(
                        rawIndex.items.mapTo(mutableSetOf()) { item -> item.id }
                    )
                } else it.doctorThumbnailsBytes
            )
        }
    }

    fun getAllVaultItemsSnapshot(): List<VaultItem> = rawIndex.items

    fun runCleanupTempFiles() {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { repository.cleanupStaleTempFiles() }
            _uiState.update { it.copy(statusMessage = str(R.string.doctor_cleaned_tmp, removed)) }
        }
    }

    fun runLocalVaultAudit(deepGcmScrub: Boolean) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val snapshot = rawIndex
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initial = TransferProgress(TransferKind.RESTORE, 0, snapshot.items.size, currentFileName = str(R.string.doctor_audit_running))
            _uiState.update { it.copy(transferProgress = initial, doctorAuditReport = null) }
            beginBackgroundTransfer(initial)
            val report = try {
                withContext(Dispatchers.IO) {
                    repository.auditLocalVaultIntegrity(
                        index = snapshot,
                        masterKey = keyCopy,
                        deepGcmScrub = deepGcmScrub,
                        onProgress = { p ->
                            if (epoch == sessionEpoch.get()) {
                                _uiState.update { it.copy(transferProgress = p) }
                                updateBackgroundTransfer(p)
                            }
                        },
                        isCancelled = { transferCancelled.get() }
                    )
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            _uiState.update { it.copy(transferProgress = null, doctorAuditReport = report) }
            finishTransferAndCheckLock()
        }
    }

    fun inspectBackupForAudit(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, backupAuditError = null) }
            val res = withContext(Dispatchers.IO) {
                runCatching { repository.inspectBackupTree(treeUri) }
            }
            res.onSuccess { insp ->
                _uiState.update { it.copy(isBusy = false, pendingBackupAudit = insp, backupAuditError = null) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = err.message ?: str(R.string.restore_err_invalid_dir)) }
            }
        }
    }

    fun dismissPendingBackupAudit() {
        _uiState.update { it.copy(pendingBackupAudit = null, backupAuditError = null) }
    }

    fun confirmBackupIntegrityAudit(password: String) {
        val inspection = _uiState.value.pendingBackupAudit ?: return
        if (password.isEmpty()) {
            _uiState.update { it.copy(backupAuditError = str(R.string.restore_err_empty_pwd)) }
            return
        }
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, backupAuditError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.verifyPasswordAgainstHeaderJson(inspection.headerJson, password.toCharArray())
            }
            if (mvk == null) {
                _uiState.update { it.copy(isBusy = false, backupAuditError = str(R.string.restore_err_wrong_pwd)) }
                return@launch
            }
            val initial = TransferProgress(TransferKind.BACKUP, 0, inspection.blobNodes.size, totalBytes = inspection.totalBytes, currentFileName = str(R.string.doctor_audit_running))
            _uiState.update { it.copy(isBusy = false, pendingBackupAudit = null, transferProgress = initial, doctorAuditReport = null) }
            beginBackgroundTransfer(initial)
            val report = try {
                withContext(Dispatchers.IO) {
                    repository.auditExternalBackupIntegrity(
                        inspection = inspection,
                        masterKey = mvk,
                        onProgress = { p ->
                            if (epoch == sessionEpoch.get()) {
                                _uiState.update { it.copy(transferProgress = p) }
                                updateBackgroundTransfer(p)
                            }
                        },
                        isCancelled = { transferCancelled.get() }
                    )
                }
            } finally {
                Arrays.fill(mvk, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            _uiState.update { it.copy(transferProgress = null, doctorAuditReport = report) }
            finishTransferAndCheckLock()
        }
    }

    fun runDuplicateScan() {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val snapshot = rawIndex
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initial = TransferProgress(TransferKind.IMPORT, 0, 0, currentFileName = str(R.string.doctor_dup_scanning))
            _uiState.update { it.copy(transferProgress = initial, doctorDuplicates = emptyList(), doctorHasScannedDuplicates = false) }
            beginBackgroundTransfer(initial)
            val res = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.findExactDuplicates(
                            index = snapshot,
                            masterKey = keyCopy,
                            onProgress = { p ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = p) }
                                    updateBackgroundTransfer(p)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            res.onSuccess { groups ->
                _uiState.update {
                    it.copy(transferProgress = null, doctorDuplicates = groups, doctorHasScannedDuplicates = true)
                }
            }.onFailure {
                _uiState.update { it.copy(transferProgress = null) }
            }
            finishTransferAndCheckLock()
        }
    }

    fun deleteDuplicateExtras(group: DuplicateGroup) {
        if (group.items.size <= 1) return
        val extraIds = group.items.drop(1).map { it.id }.toSet()
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.deleteItems(keyCopy, extraIds, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                _uiState.update { state ->
                    state.copy(
                        doctorDuplicates = state.doctorDuplicates.filterNot { it.sha256Hex == group.sha256Hex },
                        statusMessage = str(R.string.msg_file_deleted_many, extraIds.size)
                    )
                }
                recomputeVisibleState()
            }
        }
    }

    fun generateMissingThumbnails() {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val items = rawIndex.items
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initial = TransferProgress(TransferKind.IMPORT, 0, items.size, currentFileName = str(R.string.doctor_thumbs_running))
            _uiState.update { it.copy(transferProgress = initial) }
            beginBackgroundTransfer(initial)
            val res = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.thumbnailStore.generateMissingThumbnails(
                            items = items,
                            blobProvider = { repository.getBlobFile(it) },
                            masterKey = keyCopy,
                            onProgress = { done, total, name ->
                                if (epoch == sessionEpoch.get()) {
                                    val p = TransferProgress(TransferKind.IMPORT, done, total, currentFileName = name)
                                    _uiState.update { it.copy(transferProgress = p) }
                                    updateBackgroundTransfer(p)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            val thumbBytes = repository.thumbnailStore.calculateThumbnailsBytesForItems(
                rawIndex.items.mapTo(mutableSetOf()) { it.id }
            )
            val generated = res.getOrDefault(0)
            _uiState.update {
                it.copy(
                    transferProgress = null,
                    doctorThumbnailsBytes = thumbBytes,
                    statusMessage = str(R.string.doctor_thumbs_done, generated)
                )
            }
            finishTransferAndCheckLock()
        }
    }

    fun clearActiveVaultThumbnails() {
        val ids = rawIndex.items.mapTo(mutableSetOf()) { it.id }
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                repository.thumbnailStore.clearDiskThumbnailsForItems(ids)
            }
            _uiState.update {
                it.copy(
                    doctorThumbnailsBytes = 0L,
                    statusMessage = str(R.string.doctor_thumbs_cleared, removed)
                )
            }
        }
    }

    fun setSettingsOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isSettingsOpen = open,
                biometricStatusError = if (!open) null else it.biometricStatusError
            )
        }
    }

    fun setAudioSheetExpanded(expanded: Boolean) {
        _uiState.update { it.copy(isAudioSheetExpanded = expanded) }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun createFolder(name: String) {
        val keyCopy = session.keyCopy() ?: return
        val parentId = _uiState.value.currentFolderId
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.createFolder(keyCopy, parentId, name, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                _uiState.update { it.copy(statusMessage = str(R.string.msg_folder_created)) }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_folder_create_error)) }
            }
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.renameFolder(keyCopy, folderId, newName, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_folder_rename_error)) }
            }
        }
    }

    fun deleteFolder(folderId: String) {
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.deleteFolderRecursive(keyCopy, folderId, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                // Stop playback if active item was removed.
                val activeId = playbackState.value.activeItem?.id
                if (activeId != null && updated.items.none { it.id == activeId }) {
                    playerController.stopAndClear()
                }
                val currentFolder = _uiState.value.currentFolderId
                if (currentFolder != null && updated.folders.none { it.id == currentFolder }) {
                    _uiState.update { it.copy(currentFolderId = null) }
                }
                _uiState.update { it.copy(statusMessage = str(R.string.msg_folder_deleted)) }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_folder_delete_error)) }
            }
        }
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val folderId = _uiState.value.currentFolderId
        val vaultId = activeVaultId
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initialProgress = TransferProgress(
                kind = TransferKind.IMPORT,
                processedFiles = 0,
                totalFiles = uris.size,
                currentFileName = str(R.string.transfer_preparing)
            )
            _uiState.update {
                it.copy(
                    isImporting = true,
                    transferProgress = initialProgress
                )
            }
            beginBackgroundTransfer(initialProgress)
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.importMultipleUris(
                            masterKey = keyCopy,
                            folderId = folderId,
                            uris = uris,
                            vaultId = vaultId,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    val transfer = progress.toTransferProgress()
                                    _uiState.update { it.copy(transferProgress = transfer) }
                                    updateBackgroundTransfer(transfer)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { bulk ->
                rawIndex = bulk.index
                val msg = when {
                    bulk.importedFiles == 1 && bulk.failedFiles == 0 ->
                        str(R.string.msg_import_one_ok)
                    bulk.importedFiles > 1 && bulk.failedFiles == 0 ->
                        str(R.string.msg_import_many_ok, bulk.importedFiles)
                    bulk.importedFiles > 0 ->
                        str(R.string.msg_import_partial, bulk.importedFiles, bulk.failedFiles, bulk.lastError ?: "")
                    else ->
                        str(R.string.msg_import_failed, bulk.lastError ?: str(R.string.common_unknown_error))
                }
                _uiState.update { it.copy(isImporting = false, transferProgress = null, statusMessage = msg) }
                recomputeVisibleState()
                val candidate = bulk.deleteCandidate
                if (candidate != null) {
                    when (savedDeleteAfterImportPolicy()) {
                        DeleteAfterImportPolicy.KEEP -> Unit
                        DeleteAfterImportPolicy.ASK -> {
                            if (isAppInForeground && !pendingLockAfterTransfer) {
                                _uiState.update { it.copy(pendingSourceDelete = candidate) }
                            }
                        }
                        DeleteAfterImportPolicy.AUTO -> {
                            executeSourceDeletion(candidate, epoch)
                        }
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        transferProgress = null,
                        statusMessage = str(R.string.msg_import_failed, err.message ?: str(R.string.common_unknown_error))
                    )
                }
            }
            finishTransferAndCheckLock()
        }
    }

    fun importFolderTree(treeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val parentFolderId = _uiState.value.currentFolderId
        val vaultId = activeVaultId
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initialProgress = TransferProgress(
                kind = TransferKind.IMPORT,
                processedFiles = 0,
                totalFiles = 0,
                currentFileName = str(R.string.transfer_scanning)
            )
            _uiState.update {
                it.copy(
                    isImporting = true,
                    transferProgress = initialProgress
                )
            }
            beginBackgroundTransfer(initialProgress)
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.importFolderTree(
                            masterKey = keyCopy,
                            targetParentFolderId = parentFolderId,
                            treeUri = treeUri,
                            vaultId = vaultId,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    val transfer = progress.toTransferProgress()
                                    _uiState.update { it.copy(transferProgress = transfer) }
                                    updateBackgroundTransfer(transfer)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { bulk ->
                rawIndex = bulk.index
                val msg = when {
                    bulk.failedFiles == 0 ->
                        str(R.string.msg_import_folder_ok, bulk.createdFolders, bulk.importedFiles)
                    else ->
                        str(R.string.msg_import_folder_partial, bulk.createdFolders, bulk.importedFiles, bulk.failedFiles)
                }
                _uiState.update { it.copy(isImporting = false, transferProgress = null, statusMessage = msg) }
                recomputeVisibleState()
                val candidate = bulk.deleteCandidate
                if (candidate != null) {
                    when (savedDeleteAfterImportPolicy()) {
                        DeleteAfterImportPolicy.KEEP -> Unit
                        DeleteAfterImportPolicy.ASK -> {
                            if (isAppInForeground && !pendingLockAfterTransfer) {
                                _uiState.update { it.copy(pendingSourceDelete = candidate) }
                            }
                        }
                        DeleteAfterImportPolicy.AUTO -> {
                            executeSourceDeletion(candidate, epoch)
                        }
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        transferProgress = null,
                        statusMessage = str(R.string.msg_import_folder_failed, err.message ?: str(R.string.common_unknown_error))
                    )
                }
            }
            finishTransferAndCheckLock()
        }
    }

    fun startEncryptedBackup(destinationTreeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val vaultId = activeVaultId
        val activeBlobNames = rawIndex.items.map { it.blobFileName }.toSet()
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initialProgress = TransferProgress(
                kind = TransferKind.BACKUP,
                processedFiles = 0,
                totalFiles = 0,
                currentFileName = str(R.string.transfer_analyzing_backup)
            )
            _uiState.update {
                it.copy(transferProgress = initialProgress)
            }
            beginBackgroundTransfer(initialProgress)
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val portableHeader = keyManager.exportPortableHeaderJson(vaultId)
                        repository.backupEncryptedVaultToTree(
                            destinationTreeUri = destinationTreeUri,
                            portableHeaderJson = portableHeader,
                            vaultId = vaultId,
                            activeVaultBlobNames = activeBlobNames,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = progress) }
                                    updateBackgroundTransfer(progress)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { summary ->
                val msg = when {
                    summary.cancelled ->
                        str(R.string.msg_backup_cancelled, summary.copiedBlobs)
                    summary.copiedBlobs == 0 && summary.removedOrphans == 0 ->
                        str(R.string.msg_backup_up_to_date, summary.skippedBlobs)
                    else ->
                        str(R.string.msg_backup_done, summary.copiedBlobs, formatFileSize(summary.bytesCopied), summary.skippedBlobs)
                }
                _uiState.update { it.copy(transferProgress = null, statusMessage = msg) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        statusMessage = str(R.string.msg_backup_error, err.message ?: str(R.string.common_unknown_error))
                    )
                }
            }
            finishTransferAndCheckLock()
        }
    }

    fun inspectBackupForRestore(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null, restoreError = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { repository.inspectBackupTree(treeUri) }
            }
            result.onSuccess { inspection ->
                _uiState.update {
                    it.copy(isBusy = false, pendingRestore = inspection, restoreError = null)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        authError = err.message ?: str(R.string.restore_err_invalid_dir)
                    )
                }
            }
        }
    }

    fun dismissPendingRestore() {
        _uiState.update { it.copy(pendingRestore = null, restoreError = null) }
    }

    fun confirmRestoreWithPassword(password: String) {
        val inspection = _uiState.value.pendingRestore ?: return
        if (password.isEmpty()) {
            _uiState.update { it.copy(restoreError = str(R.string.restore_err_empty_pwd)) }
            return
        }
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, restoreError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.verifyPasswordAgainstHeaderJson(inspection.headerJson, password.toCharArray())
            }
            if (mvk == null) {
                _uiState.update { it.copy(isBusy = false, restoreError = str(R.string.restore_err_wrong_pwd)) }
                return@launch
            }

            val initialProgress = TransferProgress(
                kind = TransferKind.RESTORE,
                processedFiles = 0,
                totalFiles = inspection.blobNodes.size,
                totalBytes = inspection.totalBytes,
                currentFileName = str(R.string.transfer_preparing_restore)
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    pendingRestore = null,
                    transferProgress = initialProgress
                )
            }
            beginBackgroundTransfer(initialProgress)

            val restoreResult = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val completed = repository.restoreEncryptedVaultFromTree(
                            inspection = inspection,
                            onProgress = { progress ->
                                _uiState.update { it.copy(transferProgress = progress) }
                                updateBackgroundTransfer(progress)
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                        if (completed) {
                            keyManager.installPortableHeaderJson(inspection.headerJson)
                        }
                        completed
                    }
                }
            } finally {
                endBackgroundTransfer()
            }

            restoreResult.onSuccess { completed ->
                if (!completed) {
                    Arrays.fill(mvk, 0.toByte())
                    _uiState.update {
                        it.copy(
                            transferProgress = null,
                            authError = str(R.string.restore_cancelled)
                        )
                    }
                } else {
                    _uiState.update { it.copy(transferProgress = null) }
                    if (isAppInForeground && !pendingLockAfterTransfer) {
                        completeUnlock(
                            vaultId = VaultKeyManager.PRIMARY_VAULT_ID,
                            isPrimary = true,
                            mvk = mvk
                        )
                    } else {
                        // App was backgrounded during restore: keep vault locked and wipe MVK.
                        pendingLockAfterTransfer = false
                        Arrays.fill(mvk, 0.toByte())
                        _uiState.update {
                            VaultUiState(
                                authState = if (keyManager.hasVault()) VaultAuthState.LOCKED else VaultAuthState.SETUP,
                                isBiometricEnabled = keyManager.isBiometricEnabled(),
                                autoPromptBiometric = currentPrefs.autoPromptBiometric,
                                autoLockDelaySeconds = currentPrefs.autoLockDelaySeconds
                            )
                        }
                    }
                }
            }.onFailure { err ->
                Arrays.fill(mvk, 0.toByte())
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        authError = str(R.string.restore_error, err.message ?: str(R.string.common_unknown_error))
                    )
                }
            }
        }
    }

    fun exportSingleItem(item: VaultItem, destinationUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initialProgress = TransferProgress(
                kind = TransferKind.EXPORT,
                processedFiles = 0,
                totalFiles = 1,
                totalBytes = item.sizeBytes,
                currentFileName = item.name
            )
            _uiState.update { it.copy(transferProgress = initialProgress) }
            beginBackgroundTransfer(initialProgress)
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.exportItemDecrypted(
                            masterKey = keyCopy,
                            item = item,
                            destinationUri = destinationUri,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = progress) }
                                    updateBackgroundTransfer(progress)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { written ->
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        statusMessage = str(R.string.msg_export_done, item.name, formatFileSize(written))
                    )
                }
            }.onFailure { err ->
                val msg = if (err is CancellationException) {
                    str(R.string.msg_export_cancelled)
                } else {
                    str(R.string.msg_export_error, err.message ?: str(R.string.common_unknown_error))
                }
                _uiState.update { it.copy(transferProgress = null, statusMessage = msg) }
            }
            finishTransferAndCheckLock()
        }
    }

    fun exportFolderDecrypted(folder: VaultFolder, destinationTreeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = str(R.string.transfer_wait_active)) }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            val initialProgress = TransferProgress(
                kind = TransferKind.EXPORT,
                processedFiles = 0,
                totalFiles = 0,
                currentFileName = str(R.string.transfer_preparing_export, folder.name)
            )
            _uiState.update {
                it.copy(transferProgress = initialProgress)
            }
            beginBackgroundTransfer(initialProgress)
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.exportFolderDecryptedToTree(
                            masterKey = keyCopy,
                            folderId = folder.id,
                            destinationTreeUri = destinationTreeUri,
                            vaultId = vaultId,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = progress) }
                                    updateBackgroundTransfer(progress)
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
                endBackgroundTransfer()
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { summary ->
                val msg = when {
                    summary.cancelled ->
                        str(R.string.msg_export_folder_cancelled, summary.exportedFiles)
                    summary.failedFiles == 0 ->
                        str(R.string.msg_export_folder_ok, summary.createdFolders, summary.exportedFiles)
                    else ->
                        str(R.string.msg_export_folder_partial, summary.exportedFiles, summary.failedFiles)
                }
                _uiState.update { it.copy(transferProgress = null, statusMessage = msg) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        statusMessage = str(R.string.msg_export_folder_error, err.message ?: str(R.string.common_unknown_error))
                    )
                }
            }
            finishTransferAndCheckLock()
        }
    }

    private fun ImportProgress.toTransferProgress(): TransferProgress = TransferProgress(
        kind = TransferKind.IMPORT,
        processedFiles = processedFiles,
        totalFiles = totalFiles,
        bytesTransferred = bytesTransferred,
        totalBytes = totalBytes,
        extraLabel = if (createdFolders > 0) str(R.string.transfer_folders_extra, createdFolders) else "",
        currentFileName = currentFileName
    )

    fun toggleFavorite(itemId: String) {
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.toggleFavorite(keyCopy, itemId, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                val refreshedItem = updated.items.firstOrNull { it.id == itemId }
                if (refreshedItem != null) {
                    playerController.updateActiveItemMetadata(refreshedItem)
                    _uiState.update { state ->
                        state.copy(
                            activeVideoItem = state.activeVideoItem?.let { if (it.id == itemId) refreshedItem else it },
                            activeImageItem = state.activeImageItem?.let { if (it.id == itemId) refreshedItem else it },
                            activePdfItem = state.activePdfItem?.let { if (it.id == itemId) refreshedItem else it },
                            activeDocumentItem = state.activeDocumentItem?.let { if (it.id == itemId) refreshedItem else it },
                            activeVideoList = state.activeVideoList.map { if (it.id == itemId) refreshedItem else it },
                            activeImageList = state.activeImageList.map { if (it.id == itemId) refreshedItem else it }
                        )
                    }
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_file_rename_error)) }
            }
        }
    }

    fun renameItem(itemId: String, newName: String) {
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.renameItem(keyCopy, itemId, newName, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_file_rename_error)) }
            }
        }
    }

    fun deleteItem(itemId: String) {
        val keyCopy = session.keyCopy() ?: return
        val vaultId = activeVaultId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.deleteItem(keyCopy, itemId, vaultId) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                if (playbackState.value.activeItem?.id == itemId) {
                    playerController.stopAndClear()
                }
                if (_uiState.value.activeVideoItem?.id == itemId) {
                    _uiState.update { it.copy(activeVideoItem = null) }
                }
                if (_uiState.value.activeImageItem?.id == itemId) {
                    closeImageViewer()
                }
                if (_uiState.value.activeDocumentItem?.id == itemId) {
                    closeDocumentViewer()
                }
                _uiState.update { it.copy(statusMessage = str(R.string.msg_file_deleted)) }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: str(R.string.msg_file_delete_error)) }
            }
        }
    }

    fun openItem(item: VaultItem) {
        val docKind = DocumentParser.detectKind(item)
        when {
            item.mediaType == VaultMediaType.VIDEO -> {
                val playlist = _uiState.value.visibleItems.filter { it.mediaType == VaultMediaType.VIDEO }
                val idx = playlist.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                _uiState.update {
                    it.copy(
                        activeVideoItem = item,
                        activeVideoList = if (playlist.isEmpty()) listOf(item) else playlist,
                        activeVideoIndex = idx,
                        activePdfItem = null,
                        activeDocumentItem = null,
                        activeParsedDocument = null,
                        isAudioSheetExpanded = false
                    )
                }
                playerController.playItem(item)
            }
            item.mediaType == VaultMediaType.AUDIO -> {
                _uiState.update {
                    it.copy(
                        activeVideoItem = null,
                        activePdfItem = null,
                        activeDocumentItem = null,
                        activeParsedDocument = null
                    )
                }
                playerController.playItem(item)
            }
            item.mediaType == VaultMediaType.IMAGE -> {
                val gallery = _uiState.value.visibleItems.filter { it.mediaType == VaultMediaType.IMAGE }
                val idx = gallery.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                _uiState.update {
                    it.copy(
                        activePdfItem = null,
                        activeDocumentItem = null,
                        activeParsedDocument = null,
                        activeImageList = if (gallery.isEmpty()) listOf(item) else gallery,
                        activeImageIndex = idx
                    )
                }
                openImageInMemory(item)
            }
            docKind == DocumentKind.PDF -> {
                _uiState.update {
                    it.copy(
                        activePdfItem = item,
                        activeVideoItem = null,
                        activeDocumentItem = null,
                        activeParsedDocument = null
                    )
                }
            }
            docKind == DocumentKind.TEXT || docKind == DocumentKind.DOCX || docKind == DocumentKind.XLSX -> {
                openDocumentInMemory(item)
            }
            else -> {
                _uiState.update {
                    it.copy(
                        statusMessage = str(R.string.msg_doc_unsupported)
                    )
                }
            }
        }
    }

    fun closeDocumentViewer() {
        currentDocScrollIndex = 0
        currentDocSheetIndex = 0
        _uiState.update {
            it.copy(
                activeDocumentItem = null,
                activeParsedDocument = null,
                initialDocScrollIndex = 0,
                initialDocSheetIndex = 0
            )
        }
    }

    private fun openDocumentInMemory(
        item: VaultItem,
        initialScrollIndex: Int = 0,
        initialSheetIndex: Int = 0
    ) {
        if (item.sizeBytes > MAX_IN_MEMORY_DOCUMENT_BYTES) {
            _uiState.update {
                it.copy(
                    statusMessage = str(R.string.msg_doc_too_large, formatFileSize(item.sizeBytes))
                )
            }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                var decrypted: ByteArray? = null
                try {
                    runCatching {
                        val bytes = repository.decryptItemToMemory(keyCopy, item)
                        decrypted = bytes
                        DocumentParser.parse(bytes, item.mimeType, item.name)
                    }
                } finally {
                    decrypted?.let { Arrays.fill(it, 0.toByte()) }
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch != sessionEpoch.get()) return@launch
            res.onSuccess { parsed ->
                currentDocScrollIndex = initialScrollIndex.coerceAtLeast(0)
                currentDocSheetIndex = initialSheetIndex.coerceAtLeast(0)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activePdfItem = null,
                        activeVideoItem = null,
                        activeDocumentItem = item,
                        activeParsedDocument = parsed,
                        initialDocScrollIndex = currentDocScrollIndex,
                        initialDocSheetIndex = currentDocSheetIndex
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = str(R.string.msg_doc_open_error, err.message ?: str(R.string.common_invalid_format))
                    )
                }
            }
        }
    }

    fun navigateImageTo(index: Int) {
        val gallery = _uiState.value.activeImageList
        if (index !in gallery.indices) return
        val target = gallery[index]
        _uiState.update { it.copy(activeImageIndex = index) }
        openImageInMemory(target)
    }

    fun closePdfViewer() {
        currentPdfPageIndex = 0
        _uiState.update { it.copy(activePdfItem = null, initialPdfPageIndex = 0) }
    }

    fun navigateVideoTo(index: Int) {
        val playlist = _uiState.value.activeVideoList
        if (index !in playlist.indices) return
        val target = playlist[index]
        _uiState.update { it.copy(activeVideoItem = target, activeVideoIndex = index) }
        playerController.playItem(target)
    }

    fun closeVideoPlayer() {
        playerController.stopAndClear()
        _uiState.update {
            it.copy(activeVideoItem = null, activeVideoList = emptyList(), activeVideoIndex = 0)
        }
    }

    fun closeImageViewer() {
        wipeActiveImageBytes()
        clearPreloadedImages()
        _uiState.update {
            it.copy(
                activeImageItem = null,
                activeImageBytes = null,
                prevImageBytes = null,
                nextImageBytes = null,
                activeImageList = emptyList(),
                activeImageIndex = 0
            )
        }
    }

    private fun clearPreloadedImages() {
        preloadJob?.cancel()
        preloadJob = null
        val activeRef = _uiState.value.activeImageBytes
        for (bytes in preloadedImages.values) {
            if (bytes !== activeRef) {
                Arrays.fill(bytes, 0.toByte())
            }
        }
        preloadedImages.clear()
    }

    private fun refreshAdjacentImageBytes() {
        val gallery = _uiState.value.activeImageList
        val idx = _uiState.value.activeImageIndex
        val prevBytes = gallery.getOrNull(idx - 1)?.id?.let { preloadedImages[it] }
        val nextBytes = gallery.getOrNull(idx + 1)?.id?.let { preloadedImages[it] }
        _uiState.update {
            it.copy(prevImageBytes = prevBytes, nextImageBytes = nextBytes)
        }
    }

    private fun scheduleNeighborImagePreload() {
        val gallery = _uiState.value.activeImageList
        val idx = _uiState.value.activeImageIndex
        if (gallery.size <= 1 || idx !in gallery.indices) {
            refreshAdjacentImageBytes()
            return
        }
        val keepIds = linkedSetOf<String>()
        keepIds += gallery[idx].id
        if (idx + 1 in gallery.indices) keepIds += gallery[idx + 1].id
        if (idx - 1 in gallery.indices) keepIds += gallery[idx - 1].id

        val activeRef = _uiState.value.activeImageBytes
        val iterator = preloadedImages.entries.iterator()
        while (iterator.hasNext()) {
            val (id, bytes) = iterator.next()
            if (id !in keepIds) {
                if (bytes !== activeRef) Arrays.fill(bytes, 0.toByte())
                iterator.remove()
            }
        }

        // Enforce 32 MiB byte budget across neighbor preload cache (never evict active image).
        fun currentCacheBytes(): Long = preloadedImages.values.sumOf { it.size.toLong() }
        val toLoad = listOfNotNull(
            gallery.getOrNull(idx + 1),
            gallery.getOrNull(idx - 1)
        ).filter { it.id !in preloadedImages && it.sizeBytes <= MAX_PRELOAD_BUDGET_BYTES }

        refreshAdjacentImageBytes()
        if (toLoad.isEmpty()) return

        preloadJob?.cancel()
        val epoch = sessionEpoch.get()
        preloadJob = viewModelScope.launch(Dispatchers.IO) {
            for (neighbor in toLoad) {
                if (epoch != sessionEpoch.get()) return@launch
                if (currentCacheBytes() + neighbor.sizeBytes > MAX_PRELOAD_BUDGET_BYTES) continue
                val keyCopy = session.keyCopy() ?: return@launch
                val bytes = try {
                    runCatching { repository.decryptItemToMemory(keyCopy, neighbor) }.getOrNull()
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
                if (bytes != null) {
                    withContext(Dispatchers.Main) {
                        if (epoch == sessionEpoch.get() && _uiState.value.activeImageItem != null &&
                            currentCacheBytes() + bytes.size.toLong() <= MAX_PRELOAD_BUDGET_BYTES
                        ) {
                            preloadedImages[neighbor.id] = bytes
                            refreshAdjacentImageBytes()
                        } else {
                            Arrays.fill(bytes, 0.toByte())
                        }
                    }
                }
            }
        }
    }

    private fun openImageInMemory(item: VaultItem) {
        if (item.sizeBytes > MAX_IN_MEMORY_IMAGE_BYTES) {
            _uiState.update {
                it.copy(
                    statusMessage = str(R.string.msg_image_too_large, formatFileSize(item.sizeBytes))
                )
            }
            return
        }
        val cached = preloadedImages[item.id]
        if (cached != null) {
            _uiState.update {
                it.copy(
                    isBusy = false,
                    activeImageItem = item,
                    activeImageBytes = cached
                )
            }
            scheduleNeighborImagePreload()
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.decryptItemToMemory(keyCopy, item) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            if (epoch != sessionEpoch.get()) {
                res.getOrNull()?.let { Arrays.fill(it, 0.toByte()) }
                return@launch
            }
            res.onSuccess { bytes ->
                preloadedImages[item.id] = bytes
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activeImageItem = item,
                        activeImageBytes = bytes
                    )
                }
                scheduleNeighborImagePreload()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = str(R.string.msg_image_open_error, err.message ?: ""))
                }
            }
        }
    }

    companion object {
        private const val SYSTEM_PROMPT_GRACE_MS = 60_000L
        private const val RESUME_TTL_MS = 120_000L
        private const val MAX_IN_MEMORY_IMAGE_BYTES = 64L * 1024L * 1024L
        private const val MAX_PRELOAD_BUDGET_BYTES = 32L * 1024L * 1024L
        private const val MAX_IN_MEMORY_DOCUMENT_BYTES = 32L * 1024L * 1024L
    }

    private suspend fun completeUnlock(
        vaultId: String,
        isPrimary: Boolean,
        mvk: ByteArray
    ) {
        val checkpointToCheck = sealedResumeCheckpoint
        sealedResumeCheckpoint = null
        resumeReaperJob?.cancel()
        resumeReaperJob = null
        val resumePayload = if (checkpointToCheck != null) {
            try {
                ResumeCheckpointCrypto.unseal(
                    sealed = checkpointToCheck,
                    masterKey = mvk,
                    vaultId = vaultId,
                    nowElapsedMs = SystemClock.elapsedRealtime()
                )
            } finally {
                ResumeCheckpointCrypto.wipe(checkpointToCheck)
            }
        } else {
            null
        }

        val res = withContext(Dispatchers.IO) {
            try {
                session.unlock(mvk)
                runCatching { repository.loadIndex(mvk, vaultId) }
            } finally {
                Arrays.fill(mvk, 0.toByte())
            }
        }
        res.onSuccess { index ->
            activeVaultId = vaultId
            rawIndex = index
            cachedMetrics = null
            val validFolderId = resumePayload?.folderId?.takeIf { fid -> index.folders.any { it.id == fid } }
            val validFilter = resumePayload?.filterName?.let { fname ->
                runCatching { MediaFilter.valueOf(fname) }.getOrDefault(MediaFilter.ALL)
            } ?: MediaFilter.ALL
            val validScope = if (validFolderId != null) resumePayload?.isGlobalFilterScope ?: false else false
            currentHomeScrollIndex = resumePayload?.homeScrollIndex ?: 0

            // Apply strictly per-vault encrypted prefs (eliminates cross-vault bleed across stealth vaults).
            val vPrefs = index.prefs
            val resolvedViewMode = vPrefs?.viewMode ?: if (isPrimary) currentPrefs.viewMode else 0
            val resolvedSort = vPrefs?.sortOrderName?.let { s ->
                runCatching { VaultSortOrder.valueOf(s) }.getOrDefault(VaultSortOrder.DATE_DESC)
            } ?: if (isPrimary) savedSortOrder() else VaultSortOrder.DATE_DESC
            val resolvedPolicy = vPrefs?.deleteAfterImportPolicyName?.let { s ->
                runCatching { DeleteAfterImportPolicy.valueOf(s) }.getOrDefault(DeleteAfterImportPolicy.ASK)
            } ?: if (isPrimary) savedDeleteAfterImportPolicy() else DeleteAfterImportPolicy.ASK

            _uiState.update {
                it.copy(
                    authState = VaultAuthState.UNLOCKED,
                    isPrimaryVault = isPrimary,
                    isBusy = false,
                    authError = null,
                    isBiometricEnabled = keyManager.isBiometricEnabled(),
                    viewMode = resolvedViewMode,
                    isGridView = resolvedViewMode != 0,
                    sortOrder = resolvedSort,
                    showThumbnails = vPrefs?.showThumbnails ?: if (isPrimary) currentPrefs.showThumbnails else true,
                    fastScrollOnLeft = vPrefs?.fastScrollOnLeft ?: if (isPrimary) currentPrefs.fastScrollOnLeft else false,
                    readingKeepScreenSeconds = vPrefs?.readingKeepScreenSeconds ?: if (isPrimary) currentPrefs.readingKeepScreenSeconds else 0,
                    panicShakeLock = vPrefs?.panicShakeLock ?: if (isPrimary) currentPrefs.panicShakeLock else false,
                    deleteAfterImportPolicy = resolvedPolicy,
                    heroCollapsed = vPrefs?.heroCollapsed ?: false,
                    unreadFailedAttempts = if (isPrimary) currentPrefs.unreadFailedAttempts else 0,
                    failedUnlockLog = if (isPrimary) currentPrefs.failedUnlockLog else emptyList(),
                    currentFolderId = validFolderId,
                    selectedFilter = validFilter,
                    isGlobalFilterScope = validScope,
                    searchQuery = "",
                    pendingHomeScrollIndex = resumePayload?.homeScrollIndex?.takeIf { idx -> idx > 0 }
                )
            }
            recomputeVisibleState()

            if (resumePayload != null && resumePayload.itemId != null && pendingSharedUris.isEmpty()) {
                val targetItem = index.items.firstOrNull { it.id == resumePayload.itemId }
                if (targetItem != null) {
                    when (resumePayload.viewerKind) {
                        "VIDEO" -> if (targetItem.mediaType == VaultMediaType.VIDEO) {
                            val playlist = _uiState.value.visibleItems.filter { it.mediaType == VaultMediaType.VIDEO }
                                .ifEmpty { listOf(targetItem) }
                            val idx = playlist.indexOfFirst { it.id == targetItem.id }.coerceAtLeast(0)
                            _uiState.update {
                                it.copy(
                                    activeVideoItem = targetItem,
                                    activeVideoList = playlist,
                                    activeVideoIndex = idx
                                )
                            }
                            playerController.playItem(
                                item = targetItem,
                                startPositionMs = resumePayload.videoPositionMs,
                                autoPlay = false
                            )
                        }
                        "IMAGE" -> if (targetItem.mediaType == VaultMediaType.IMAGE) {
                            val gallery = _uiState.value.visibleItems.filter { it.mediaType == VaultMediaType.IMAGE }
                                .ifEmpty { listOf(targetItem) }
                            val idx = gallery.indexOfFirst { it.id == targetItem.id }.coerceAtLeast(0)
                            _uiState.update {
                                it.copy(activeImageList = gallery, activeImageIndex = idx)
                            }
                            openImageInMemory(targetItem)
                        }
                        "PDF" -> if (DocumentParser.detectKind(targetItem) == DocumentKind.PDF) {
                            currentPdfPageIndex = resumePayload.pdfPageIndex.coerceAtLeast(0)
                            _uiState.update {
                                it.copy(
                                    activePdfItem = targetItem,
                                    initialPdfPageIndex = currentPdfPageIndex
                                )
                            }
                        }
                        "DOC" -> {
                            val kind = DocumentParser.detectKind(targetItem)
                            if (kind == DocumentKind.TEXT || kind == DocumentKind.DOCX || kind == DocumentKind.XLSX) {
                                openDocumentInMemory(
                                    item = targetItem,
                                    initialScrollIndex = resumePayload.docScrollIndex,
                                    initialSheetIndex = resumePayload.docSheetIndex
                                )
                            }
                        }
                    }
                }
            }

            if (pendingSharedUris.isNotEmpty()) {
                val toImport = pendingSharedUris
                pendingSharedUris = emptyList()
                importUris(toImport)
            }
        }.onFailure { err ->
            session.wipe()
            activeVaultId = VaultKeyManager.PRIMARY_VAULT_ID
            _uiState.update {
                it.copy(
                    isBusy = false,
                    authError = str(R.string.unlock_err_index, err.message ?: "")
                )
            }
        }
    }

    private fun recomputeVisibleState() {
        val indexSnapshot = rawIndex
        val current = _uiState.value
        val currentFolderId = current.currentFolderId
        val filter = current.selectedFilter
        val query = current.searchQuery.trim().lowercase()
        val sortOrder = current.sortOrder
        val isGlobalScope = current.isGlobalFilterScope
        val epoch = sessionEpoch.get()

        recomputeJob?.cancel()
        recomputeJob = viewModelScope.launch(Dispatchers.Default) {
            val metrics = cachedMetrics?.takeIf { it.sourceIndex === indexSnapshot } ?: run {
                val stats = VaultOrganizer.computeRecursiveFolderStats(indexSnapshot.folders, indexSnapshot.items)
                CachedIndexMetrics(
                    sourceIndex = indexSnapshot,
                    allFoldersSorted = indexSnapshot.folders.sortedBy { it.name.lowercase() },
                    folderTree = VaultOrganizer.buildHierarchicalFolderTree(indexSnapshot.folders),
                    folderCounts = stats.mapValues { it.value.directChildCount },
                    folderSizes = stats.mapValues { it.value.recursiveBytes },
                    totalStorageBytes = repository.calculateVaultStorageBytes(indexSnapshot)
                ).also { cachedMetrics = it }
            }

            val isSearching = query.isNotEmpty()
            val isFilteringOrSearching = filter != MediaFilter.ALL || isSearching
            val effectiveGlobalScope = currentFolderId == null || isGlobalScope

            val folderMap = indexSnapshot.folders.associateBy { it.id }
            val breadcrumbs = mutableListOf<VaultFolder>()
            var cursorId = currentFolderId
            val visited = mutableSetOf<String>()
            while (cursorId != null && visited.add(cursorId)) {
                val folder = folderMap[cursorId] ?: break
                breadcrumbs.add(0, folder)
                cursorId = folder.parentId
            }

            val subtreeIds = if (currentFolderId != null) {
                VaultOrganizer.collectSubtreeFolderIds(indexSnapshot.folders, currentFolderId)
            } else null

            val scopeItems = if (!effectiveGlobalScope && subtreeIds != null) {
                indexSnapshot.items.filter { it.folderId in subtreeIds }
            } else {
                indexSnapshot.items
            }

            val visibleFolders = if (isFilteringOrSearching) {
                if (!isSearching) {
                    emptyList()
                } else if (!effectiveGlobalScope && subtreeIds != null) {
                    indexSnapshot.folders
                        .filter { it.id in subtreeIds && it.id != currentFolderId && it.name.lowercase().contains(query) }
                        .sortedBy { it.name.lowercase() }
                } else {
                    indexSnapshot.folders
                        .filter { it.name.lowercase().contains(query) }
                        .sortedBy { it.name.lowercase() }
                }
            } else {
                indexSnapshot.folders
                    .filter { it.parentId == currentFolderId }
                    .sortedBy { it.name.lowercase() }
            }

            val filteredItems = if (isFilteringOrSearching) {
                scopeItems.filter { item ->
                    filter.matches(item) && (!isSearching || item.name.lowercase().contains(query))
                }
            } else {
                indexSnapshot.items.filter { it.folderId == currentFolderId }
            }
            val visibleItems = VaultOrganizer.sortItems(filteredItems, sortOrder)

            val relativeBaseFolderId = if (effectiveGlobalScope) null else currentFolderId
            val relativeFolderPaths = if (isFilteringOrSearching) {
                visibleItems.mapNotNull { item ->
                    VaultOrganizer.buildRelativeFolderPath(indexSnapshot.folders, item.folderId, relativeBaseFolderId)
                        ?.let { rel -> item.id to rel }
                }.toMap()
            } else emptyMap()

            val categoryCounts = MediaFilter.entries.associateWith { f ->
                scopeItems.count { f.matches(it) }
            }

            if (epoch != sessionEpoch.get()) return@launch
            _uiState.update {
                it.copy(
                    breadcrumbs = breadcrumbs,
                    allFolders = metrics.allFoldersSorted,
                    folderTree = metrics.folderTree,
                    visibleFolders = visibleFolders,
                    folderCounts = metrics.folderCounts,
                    folderSizes = metrics.folderSizes,
                    relativeFolderPaths = relativeFolderPaths,
                    visibleItems = visibleItems,
                    categoryCounts = categoryCounts,
                    totalStorageBytes = metrics.totalStorageBytes,
                    totalFolderCount = indexSnapshot.folders.size,
                    totalItemCount = indexSnapshot.items.size
                )
            }
        }
    }

    private fun wipeActiveImageBytes() {
        _uiState.value.activeImageBytes?.let { Arrays.fill(it, 0.toByte()) }
    }

    override fun onCleared() {
        super.onCleared()
        clearSealedResumeCheckpoint()
        clearPreloadedImages()
        endBackgroundTransfer()
        wipeActiveImageBytes()
        playerController.release()
        session.wipe()
    }
}
