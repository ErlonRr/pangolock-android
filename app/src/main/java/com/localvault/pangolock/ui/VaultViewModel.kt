package com.localvault.pangolock.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localvault.pangolock.R
import com.localvault.pangolock.crypto.BiometricKeyWrapper
import com.localvault.pangolock.crypto.BiometricMode
import com.localvault.pangolock.crypto.UnlockedVault
import com.localvault.pangolock.crypto.VaultKeyManager
import com.localvault.pangolock.crypto.VaultSession
import com.localvault.pangolock.data.BackupInspection
import com.localvault.pangolock.data.DocumentKind
import com.localvault.pangolock.data.DocumentParser
import com.localvault.pangolock.data.ImportProgress
import com.localvault.pangolock.data.MediaFilter
import com.localvault.pangolock.data.ParsedDocument
import com.localvault.pangolock.data.TransferKind
import com.localvault.pangolock.data.TransferProgress
import com.localvault.pangolock.data.VaultFolder
import com.localvault.pangolock.data.VaultIndex
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.VaultMediaType
import com.localvault.pangolock.data.VaultOrganizer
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
    val sortOrder: VaultSortOrder = VaultSortOrder.DATE_DESC,
    val selectedItemIds: Set<String> = emptySet(),
    val allFolders: List<VaultFolder> = emptyList(),
    val biometricStatusError: String? = null,
    val passwordChangeError: String? = null,
    val passwordChangeSuccess: Boolean = false,
    val currentFolderId: String? = null,
    val breadcrumbs: List<VaultFolder> = emptyList(),
    val selectedFilter: MediaFilter = MediaFilter.ALL,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val visibleFolders: List<VaultFolder> = emptyList(),
    val folderCounts: Map<String, Int> = emptyMap(),
    val visibleItems: List<VaultItem> = emptyList(),
    val categoryCounts: Map<MediaFilter, Int> = emptyMap(),
    val totalStorageBytes: Long = 0L,
    val totalFolderCount: Int = 0,
    val totalItemCount: Int = 0,
    val activeVideoItem: VaultItem? = null,
    val activeVideoList: List<VaultItem> = emptyList(),
    val activeVideoIndex: Int = 0,
    val activePdfItem: VaultItem? = null,
    val activeDocumentItem: VaultItem? = null,
    val activeParsedDocument: ParsedDocument? = null,
    val activeImageItem: VaultItem? = null,
    val activeImageBytes: ByteArray? = null,
    val activeImageList: List<VaultItem> = emptyList(),
    val activeImageIndex: Int = 0,
    val isAudioSheetExpanded: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val isImporting: Boolean = false,
    val transferProgress: TransferProgress? = null,
    val pendingRestore: BackupInspection? = null,
    val restoreError: String? = null,
    val pendingHiddenRestore: BackupInspection? = null,
    val hiddenRestoreError: String? = null,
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

    private var activeTransferJob: Job? = null
    private val transferCancelled = AtomicBoolean(false)
    private var pendingSharedUris: List<Uri> = emptyList()

    private fun savedSortOrder(): VaultSortOrder =
        runCatching { VaultSortOrder.valueOf(currentPrefs.sortOrderName) }.getOrDefault(VaultSortOrder.DATE_DESC)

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
            isGridView = currentPrefs.isGridView,
            sortOrder = savedSortOrder()
        )
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    private fun str(@StringRes id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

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

    fun unlockWithPassword(password: String) {
        if (password.isEmpty()) {
            _uiState.update { it.copy(authError = str(R.string.unlock_err_empty)) }
            return
        }
        val now = System.currentTimeMillis()
        if (currentPrefs.unlockLockoutUntilMs > now) {
            val remainingSec = ((currentPrefs.unlockLockoutUntilMs - now) + 999L) / 1000L
            _uiState.update {
                it.copy(authError = str(R.string.unlock_err_locked, remainingSec.toInt()))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val unlocked = keyManager.unlockAnyVaultWithPassword(password.toCharArray())
            if (unlocked == null) {
                val failures = currentPrefs.failedUnlockAttempts + 1
                val cooldownSec = when {
                    failures >= 8 -> 300L
                    failures == 7 -> 60L
                    failures == 6 -> 30L
                    failures == 5 -> 15L
                    else -> 0L
                }
                val lockoutUntil = if (cooldownSec > 0L) System.currentTimeMillis() + cooldownSec * 1000L else 0L
                currentPrefs = currentPrefs.copy(
                    failedUnlockAttempts = failures,
                    unlockLockoutUntilMs = lockoutUntil
                )
                prefsStore.save(currentPrefs)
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
        if (currentPrefs.failedUnlockAttempts != 0 || currentPrefs.unlockLockoutUntilMs != 0L) {
            currentPrefs = currentPrefs.copy(failedUnlockAttempts = 0, unlockLockoutUntilMs = 0L)
            prefsStore.save(currentPrefs)
        }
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

    fun setShowThumbnails(enabled: Boolean) {
        currentPrefs = currentPrefs.copy(showThumbnails = enabled)
        prefsStore.save(currentPrefs)
        if (!enabled) repository.thumbnailStore.clearMemoryCache()
        _uiState.update { it.copy(showThumbnails = enabled) }
    }

    fun toggleViewMode() {
        val next = !currentPrefs.isGridView
        currentPrefs = currentPrefs.copy(isGridView = next)
        prefsStore.save(currentPrefs)
        _uiState.update { it.copy(isGridView = next) }
    }

    fun setSortOrder(order: VaultSortOrder) {
        currentPrefs = currentPrefs.copy(sortOrderName = order.name)
        prefsStore.save(currentPrefs)
        _uiState.update { it.copy(sortOrder = order) }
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

    fun lockVault() {
        if (_uiState.value.authState == VaultAuthState.SETUP) return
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
                isGridView = currentPrefs.isGridView,
                sortOrder = savedSortOrder()
            )
        }
    }

    fun onAppStopped() {
        isAppInForeground = false
        if (_uiState.value.authState != VaultAuthState.UNLOCKED) return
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
            lockVault()
        } else {
            // Always pause decrypted audio playback immediately on background.
            playerController.player.pause()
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
            lockVault()
        }
    }

    fun onScreenOff() {
        if (_uiState.value.authState != VaultAuthState.UNLOCKED) return
        if (activeTransferJob?.isActive == true) {
            pendingLockAfterTransfer = true
        } else {
            lockVault()
        }
    }

    private fun scheduleAutoLockTimer(delayMs: Long) {
        autoLockJob?.cancel()
        autoLockJob = viewModelScope.launch {
            delay(delayMs)
            if (!isAppInForeground && activeTransferJob?.isActive != true) {
                lockVault()
            }
        }
    }

    private fun finishTransferAndCheckLock() {
        if (pendingLockAfterTransfer || (!isAppInForeground && _uiState.value.authState == VaultAuthState.UNLOCKED)) {
            pendingLockAfterTransfer = false
            lockVault()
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
                selectedFilter = MediaFilter.ALL
            )
        }
        recomputeVisibleState()
    }

    fun navigateUp(): Boolean {
        val current = _uiState.value.currentFolderId ?: return false
        val parent = rawIndex.folders.firstOrNull { it.id == current }?.parentId
        _uiState.update { it.copy(currentFolderId = parent) }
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
        recomputeVisibleState()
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
        extraLabel = if (createdFolders > 0) str(R.string.transfer_folders_extra, createdFolders) else "",
        currentFileName = currentFileName
    )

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
        _uiState.update {
            it.copy(
                activeDocumentItem = null,
                activeParsedDocument = null
            )
        }
    }

    private fun openDocumentInMemory(item: VaultItem) {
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
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activePdfItem = null,
                        activeVideoItem = null,
                        activeDocumentItem = item,
                        activeParsedDocument = parsed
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
        _uiState.update { it.copy(activePdfItem = null) }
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
        _uiState.update {
            it.copy(
                activeImageItem = null,
                activeImageBytes = null,
                activeImageList = emptyList(),
                activeImageIndex = 0
            )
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
                wipeActiveImageBytes()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activeImageItem = item,
                        activeImageBytes = bytes
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = str(R.string.msg_image_open_error, err.message ?: ""))
                }
            }
        }
    }

    companion object {
        private const val SYSTEM_PROMPT_GRACE_MS = 60_000L
        private const val MAX_IN_MEMORY_IMAGE_BYTES = 64L * 1024L * 1024L
        private const val MAX_IN_MEMORY_DOCUMENT_BYTES = 32L * 1024L * 1024L
    }

    private suspend fun completeUnlock(
        vaultId: String,
        isPrimary: Boolean,
        mvk: ByteArray
    ) {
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
            _uiState.update {
                it.copy(
                    authState = VaultAuthState.UNLOCKED,
                    isPrimaryVault = isPrimary,
                    isBusy = false,
                    authError = null,
                    isBiometricEnabled = keyManager.isBiometricEnabled(),
                    currentFolderId = null,
                    selectedFilter = MediaFilter.ALL,
                    searchQuery = ""
                )
            }
            recomputeVisibleState()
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
        val current = _uiState.value
        val currentFolderId = current.currentFolderId
        val filter = current.selectedFilter
        val query = current.searchQuery.trim().lowercase()
        val isSearching = query.isNotEmpty()
        val isGlobalFilter = filter != MediaFilter.ALL || isSearching

        val folderMap = rawIndex.folders.associateBy { it.id }
        val breadcrumbs = mutableListOf<VaultFolder>()
        var cursorId = currentFolderId
        val visited = mutableSetOf<String>()
        while (cursorId != null && visited.add(cursorId)) {
            val folder = folderMap[cursorId] ?: break
            breadcrumbs.add(0, folder)
            cursorId = folder.parentId
        }

        val visibleFolders = if (isGlobalFilter) {
            rawIndex.folders
                .filter { isSearching && it.name.lowercase().contains(query) }
                .sortedBy { it.name.lowercase() }
        } else {
            rawIndex.folders
                .filter { it.parentId == currentFolderId }
                .sortedBy { it.name.lowercase() }
        }

        val folderCounts = rawIndex.folders.associate { folder ->
            val subCount = rawIndex.folders.count { it.parentId == folder.id }
            val itemCount = rawIndex.items.count { it.folderId == folder.id }
            folder.id to (subCount + itemCount)
        }

        val filteredItems = rawIndex.items
            .filter { item ->
                val matchesFolder = isGlobalFilter || item.folderId == currentFolderId
                val matchesFilter = filter.matches(item.mediaType)
                val matchesQuery = !isSearching || item.name.lowercase().contains(query)
                matchesFolder && matchesFilter && matchesQuery
            }
        val visibleItems = VaultOrganizer.sortItems(filteredItems, current.sortOrder)

        val categoryCounts = MediaFilter.entries.associateWith { f ->
            rawIndex.items.count { f.matches(it.mediaType) }
        }

        val storageBytes = repository.calculateVaultStorageBytes(rawIndex)

        _uiState.update {
            it.copy(
                breadcrumbs = breadcrumbs,
                allFolders = rawIndex.folders.sortedBy { f -> f.name.lowercase() },
                visibleFolders = visibleFolders,
                folderCounts = folderCounts,
                visibleItems = visibleItems,
                categoryCounts = categoryCounts,
                totalStorageBytes = storageBytes,
                totalFolderCount = rawIndex.folders.size,
                totalItemCount = rawIndex.items.size
            )
        }
    }

    private fun wipeActiveImageBytes() {
        _uiState.value.activeImageBytes?.let { Arrays.fill(it, 0.toByte()) }
    }

    override fun onCleared() {
        super.onCleared()
        endBackgroundTransfer()
        wipeActiveImageBytes()
        playerController.release()
        session.wipe()
    }
}
