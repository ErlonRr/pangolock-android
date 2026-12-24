package com.localvault.filescrypted.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.localvault.filescrypted.crypto.BiometricKeyWrapper
import com.localvault.filescrypted.crypto.BiometricMode
import com.localvault.filescrypted.crypto.VaultKeyManager
import com.localvault.filescrypted.crypto.VaultSession
import com.localvault.filescrypted.data.BackupInspection
import com.localvault.filescrypted.data.ImportProgress
import com.localvault.filescrypted.data.MediaFilter
import com.localvault.filescrypted.data.TransferKind
import com.localvault.filescrypted.data.TransferProgress
import com.localvault.filescrypted.data.VaultFolder
import com.localvault.filescrypted.data.VaultIndex
import com.localvault.filescrypted.data.VaultItem
import com.localvault.filescrypted.data.VaultMediaType
import com.localvault.filescrypted.data.VaultOrganizer
import com.localvault.filescrypted.data.VaultPreferences
import com.localvault.filescrypted.data.VaultRepository
import com.localvault.filescrypted.data.VaultSortOrder
import java.io.File
import com.localvault.filescrypted.player.PlaybackUiState
import com.localvault.filescrypted.player.VaultPlayerController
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
    val statusMessage: String? = null
)

class VaultViewModel(application: Application) : AndroidViewModel(application) {
    private val keyManager = VaultKeyManager(application)
    private val repository = VaultRepository(application)
    private val prefsStore = VaultPreferences(application)
    private val session = VaultSession()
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

    fun createVault(password: String) {
        if (password.length < VaultKeyManager.MIN_PASSWORD_LENGTH) {
            _uiState.update {
                it.copy(authError = "Usa almeno ${VaultKeyManager.MIN_PASSWORD_LENGTH} caratteri.")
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
                        repository.loadIndex(mvk)
                    } finally {
                        Arrays.fill(mvk, 0.toByte())
                    }
                }
            }
            result.onSuccess { index ->
                rawIndex = index
                _uiState.update {
                    it.copy(
                        authState = VaultAuthState.UNLOCKED,
                        isBusy = false,
                        authError = null,
                        isBiometricEnabled = keyManager.isBiometricEnabled(),
                        currentFolderId = null,
                        selectedFilter = MediaFilter.ALL,
                        searchQuery = "",
                        statusMessage = "Caveau locale creato."
                    )
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, authError = err.message ?: "Errore nella creazione del caveau.")
                }
            }
        }
    }

    fun unlockWithPassword(password: String) {
        if (password.isEmpty()) {
            _uiState.update { it.copy(authError = "Inserisci la Master Password.") }
            return
        }
        val now = System.currentTimeMillis()
        if (currentPrefs.unlockLockoutUntilMs > now) {
            val remainingSec = ((currentPrefs.unlockLockoutUntilMs - now) + 999L) / 1000L
            _uiState.update {
                it.copy(authError = "Troppi tentativi errati. Riprova tra $remainingSec secondi.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.unlockWithPassword(password.toCharArray())
            }
            if (mvk == null) {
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
                    "Password errata ($failures tentativi). Attendi $cooldownSec secondi."
                } else {
                    "Password errata."
                }
                _uiState.update { it.copy(isBusy = false, authError = msg) }
                return@launch
            }
            resetUnlockThrottle()
            completeUnlock(mvk)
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
                it.copy(authError = "Chiave biometrica non valida (biometria cambiata?). Usa la Master Password.")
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
                    it.copy(isBusy = false, authError = "Sblocco biometrico fallito. Usa la Master Password.")
                }
                return@launch
            }
            resetUnlockThrottle()
            completeUnlock(mvk)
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
                    it.copy(isBusy = false, authError = "Chiave credenziali non disponibile. Usa la Master Password.")
                }
                return@launch
            }
            resetUnlockThrottle()
            completeUnlock(mvk)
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
                        biometricStatusError = null,
                        statusMessage = "Sblocco biometrico forte attivato."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        biometricStatusError = "Errore attivazione biometria: ${err.message}",
                        statusMessage = "Errore attivazione biometria: ${err.message}"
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
                        biometricStatusError = null,
                        statusMessage = "Sblocco hardware dispositivo attivato (AndroidKeyStore)."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        biometricStatusError = "Errore attivazione biometria: ${err.message}",
                        statusMessage = "Errore attivazione biometria: ${err.message}"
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
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.moveItems(keyCopy, itemIds, targetFolderId) }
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
                        statusMessage = if (itemIds.size == 1) "1 file spostato." else "${itemIds.size} file spostati."
                    )
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Errore spostamento file.") }
            }
        }
    }

    fun deleteSelectedItems() {
        val ids = _uiState.value.selectedItemIds
        if (ids.isEmpty()) return
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.deleteItems(keyCopy, ids) }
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
                _uiState.update {
                    it.copy(
                        selectedItemIds = emptySet(),
                        statusMessage = if (ids.size == 1) "1 file eliminato." else "${ids.size} file eliminati."
                    )
                }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Errore eliminazione multipla.") }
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
                    statusMessage = "Sblocca il caveau per importare ${pendingSharedUris.size} file condivisi."
                )
            }
        }
    }

    fun setAutoLockDelaySeconds(seconds: Int) {
        currentPrefs = currentPrefs.copy(autoLockDelaySeconds = seconds)
        prefsStore.save(currentPrefs)
        _uiState.update { it.copy(autoLockDelaySeconds = seconds) }
    }

    fun changeMasterPassword(currentPassword: String, newPassword: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, passwordChangeError = null, passwordChangeSuccess = false) }
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    keyManager.changeMasterPassword(
                        currentPassword = currentPassword.toCharArray(),
                        newPassword = newPassword.toCharArray()
                    )
                }
            }
            result.onSuccess { changed ->
                if (changed) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            isBiometricEnabled = false,
                            passwordChangeError = null,
                            passwordChangeSuccess = true,
                            statusMessage = "Master Password aggiornata (600.000 iterazioni). Biometria revocata: riattivala dalle Impostazioni."
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(isBusy = false, passwordChangeError = "Password attuale errata.")
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, passwordChangeError = err.message ?: "Errore cambio password.")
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
                    statusMessage = "Sblocco biometrico disattivato."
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
        playerController.stopAndClear()
        repository.thumbnailStore.clearMemoryCache()
        wipeActiveImageBytes()
        session.wipe()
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
        _uiState.update { it.copy(statusMessage = "Annullamento in corso…") }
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
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.createFolder(keyCopy, parentId, name) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                _uiState.update { it.copy(statusMessage = "Cartella creata.") }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Errore creazione cartella.") }
            }
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        val keyCopy = session.keyCopy() ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.renameFolder(keyCopy, folderId, newName) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Errore rinomina cartella.") }
            }
        }
    }

    fun deleteFolder(folderId: String) {
        val keyCopy = session.keyCopy() ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.deleteFolderRecursive(keyCopy, folderId) }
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
                _uiState.update { it.copy(statusMessage = "Cartella eliminata.") }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Errore eliminazione cartella.") }
            }
        }
    }

    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val folderId = _uiState.value.currentFolderId
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    transferProgress = TransferProgress(
                        kind = TransferKind.IMPORT,
                        processedFiles = 0,
                        totalFiles = uris.size,
                        currentFileName = "Preparazione…"
                    )
                )
            }
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.importMultipleUris(
                            masterKey = keyCopy,
                            folderId = folderId,
                            uris = uris,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = progress.toTransferProgress()) }
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { bulk ->
                rawIndex = bulk.index
                val msg = when {
                    bulk.importedFiles == 1 && bulk.failedFiles == 0 ->
                        "1 file cifrato. Gli originali esterni restano intatti (eliminali manualmente se vuoi rimuoverli)."
                    bulk.importedFiles > 1 && bulk.failedFiles == 0 ->
                        "${bulk.importedFiles} file cifrati. Gli originali esterni restano intatti."
                    bulk.importedFiles > 0 -> "${bulk.importedFiles} importati, ${bulk.failedFiles} errori (${bulk.lastError ?: ""})."
                    else -> "Importazione fallita: ${bulk.lastError ?: "errore sconosciuto"}"
                }
                _uiState.update { it.copy(isImporting = false, transferProgress = null, statusMessage = msg) }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        transferProgress = null,
                        statusMessage = "Importazione fallita: ${err.message ?: "errore sconosciuto"}"
                    )
                }
            }
            finishTransferAndCheckLock()
        }
    }

    fun importFolderTree(treeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val parentFolderId = _uiState.value.currentFolderId
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    transferProgress = TransferProgress(
                        kind = TransferKind.IMPORT,
                        processedFiles = 0,
                        totalFiles = 0,
                        currentFileName = "Scansione cartelle e sottocartelle…"
                    )
                )
            }
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.importFolderTree(
                            masterKey = keyCopy,
                            targetParentFolderId = parentFolderId,
                            treeUri = treeUri,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = progress.toTransferProgress()) }
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { bulk ->
                rawIndex = bulk.index
                val msg = when {
                    bulk.failedFiles == 0 ->
                        "Importate ${bulk.createdFolders} cartelle e ${bulk.importedFiles} file cifrati. Gli originali esterni restano intatti."
                    else ->
                        "Importate ${bulk.createdFolders} cartelle e ${bulk.importedFiles} file (${bulk.failedFiles} errori)."
                }
                _uiState.update { it.copy(isImporting = false, transferProgress = null, statusMessage = msg) }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isImporting = false,
                        transferProgress = null,
                        statusMessage = "Importazione cartella fallita: ${err.message ?: "errore sconosciuto"}"
                    )
                }
            }
            finishTransferAndCheckLock()
        }
    }

    fun startEncryptedBackup(destinationTreeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    transferProgress = TransferProgress(
                        kind = TransferKind.BACKUP,
                        processedFiles = 0,
                        totalFiles = 0,
                        currentFileName = "Analisi differenze incrementali…"
                    )
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val portableHeader = keyManager.exportPortableHeaderJson()
                    repository.backupEncryptedVaultToTree(
                        destinationTreeUri = destinationTreeUri,
                        portableHeaderJson = portableHeader,
                        onProgress = { progress ->
                            if (epoch == sessionEpoch.get()) {
                                _uiState.update { it.copy(transferProgress = progress) }
                            }
                        },
                        isCancelled = { transferCancelled.get() }
                    )
                }
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { summary ->
                val msg = when {
                    summary.cancelled ->
                        "Backup interrotto (${summary.copiedBlobs} file copiati). Riprova sulla stessa cartella per riprendere."
                    summary.copiedBlobs == 0 && summary.removedOrphans == 0 ->
                        "Backup già aggiornato (${summary.skippedBlobs} file verificati)."
                    else ->
                        "Backup completato: ${summary.copiedBlobs} nuovi (${formatFileSize(summary.bytesCopied)}), ${summary.skippedBlobs} invariati."
                }
                _uiState.update { it.copy(transferProgress = null, statusMessage = msg) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        statusMessage = "Errore backup cifrato: ${err.message ?: "errore sconosciuto"}"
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
                        authError = err.message ?: "Cartella di backup non valida."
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
            _uiState.update { it.copy(restoreError = "Inserisci la Master Password del backup.") }
            return
        }
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, restoreError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.verifyPasswordAgainstHeaderJson(inspection.headerJson, password.toCharArray())
            }
            if (mvk == null) {
                _uiState.update { it.copy(isBusy = false, restoreError = "Master Password errata o header non valido.") }
                return@launch
            }

            _uiState.update {
                it.copy(
                    isBusy = false,
                    pendingRestore = null,
                    transferProgress = TransferProgress(
                        kind = TransferKind.RESTORE,
                        processedFiles = 0,
                        totalFiles = inspection.blobNodes.size,
                        totalBytes = inspection.totalBytes,
                        currentFileName = "Preparazione ripristino…"
                    )
                )
            }

            val restoreResult = withContext(Dispatchers.IO) {
                runCatching {
                    val completed = repository.restoreEncryptedVaultFromTree(
                        inspection = inspection,
                        onProgress = { progress ->
                            _uiState.update { it.copy(transferProgress = progress) }
                        },
                        isCancelled = { transferCancelled.get() }
                    )
                    if (completed) {
                        keyManager.installPortableHeaderJson(inspection.headerJson)
                    }
                    completed
                }
            }

            restoreResult.onSuccess { completed ->
                if (!completed) {
                    Arrays.fill(mvk, 0.toByte())
                    _uiState.update {
                        it.copy(
                            transferProgress = null,
                            authError = "Ripristino annullato. Puoi riprendere selezionando di nuovo la cartella di backup."
                        )
                    }
                } else {
                    _uiState.update { it.copy(transferProgress = null) }
                    if (isAppInForeground && !pendingLockAfterTransfer) {
                        completeUnlock(mvk)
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
                        authError = "Errore ripristino: ${err.message ?: "errore sconosciuto"}"
                    )
                }
            }
        }
    }

    fun exportSingleItem(item: VaultItem, destinationUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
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
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { written ->
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        statusMessage = "Esportato \"${item.name}\" (${formatFileSize(written)})."
                    )
                }
            }.onFailure { err ->
                val msg = if (err is CancellationException) {
                    "Esportazione annullata."
                } else {
                    "Errore esportazione: ${err.message ?: "errore sconosciuto"}"
                }
                _uiState.update { it.copy(transferProgress = null, statusMessage = msg) }
            }
            finishTransferAndCheckLock()
        }
    }

    fun exportFolderDecrypted(folder: VaultFolder, destinationTreeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val epoch = sessionEpoch.get()
        transferCancelled.set(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    transferProgress = TransferProgress(
                        kind = TransferKind.EXPORT,
                        processedFiles = 0,
                        totalFiles = 0,
                        currentFileName = "Preparazione esportazione \"${folder.name}\"…"
                    )
                )
            }
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        repository.exportFolderDecryptedToTree(
                            masterKey = keyCopy,
                            folderId = folder.id,
                            destinationTreeUri = destinationTreeUri,
                            onProgress = { progress ->
                                if (epoch == sessionEpoch.get()) {
                                    _uiState.update { it.copy(transferProgress = progress) }
                                }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
            if (epoch != sessionEpoch.get()) return@launch
            result.onSuccess { summary ->
                val msg = when {
                    summary.cancelled ->
                        "Esportazione annullata (${summary.exportedFiles} file esportati)."
                    summary.failedFiles == 0 ->
                        "Esportate ${summary.createdFolders} cartelle e ${summary.exportedFiles} file in chiaro."
                    else ->
                        "Esportati ${summary.exportedFiles} file (${summary.failedFiles} errori)."
                }
                _uiState.update { it.copy(transferProgress = null, statusMessage = msg) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        transferProgress = null,
                        statusMessage = "Errore esportazione cartella: ${err.message ?: "errore sconosciuto"}"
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
        extraLabel = if (createdFolders > 0) "$createdFolders cartelle" else "",
        currentFileName = currentFileName
    )

    fun renameItem(itemId: String, newName: String) {
        val keyCopy = session.keyCopy() ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.renameItem(keyCopy, itemId, newName) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess { updated ->
                rawIndex = updated
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Errore rinomina file.") }
            }
        }
    }

    fun deleteItem(itemId: String) {
        val keyCopy = session.keyCopy() ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.deleteItem(keyCopy, itemId) }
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
                _uiState.update { it.copy(statusMessage = "File eliminato dal caveau.") }
                recomputeVisibleState()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "Errore eliminazione file.") }
            }
        }
    }

    fun openItem(item: VaultItem) {
        val isPdf = item.mimeType.equals("application/pdf", ignoreCase = true) ||
            item.name.endsWith(".pdf", ignoreCase = true)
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
                        isAudioSheetExpanded = false
                    )
                }
                playerController.playItem(item)
            }
            item.mediaType == VaultMediaType.AUDIO -> {
                _uiState.update { it.copy(activeVideoItem = null, activePdfItem = null) }
                playerController.playItem(item)
            }
            item.mediaType == VaultMediaType.IMAGE -> {
                val gallery = _uiState.value.visibleItems.filter { it.mediaType == VaultMediaType.IMAGE }
                val idx = gallery.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                _uiState.update {
                    it.copy(
                        activePdfItem = null,
                        activeImageList = if (gallery.isEmpty()) listOf(item) else gallery,
                        activeImageIndex = idx
                    )
                }
                openImageInMemory(item)
            }
            isPdf -> {
                _uiState.update { it.copy(activePdfItem = item, activeVideoItem = null) }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        statusMessage = "File cifrato nel caveau (${formatFileSize(item.sizeBytes)}). Usa il menu ⋮ per esportarlo quando serve."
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
                    statusMessage = "Immagine troppo grande per la decifratura in RAM (${formatFileSize(item.sizeBytes)}). Limite: 64 MB."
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
                    it.copy(isBusy = false, statusMessage = "Impossibile aprire la foto: ${err.message}")
                }
            }
        }
    }

    companion object {
        private const val SYSTEM_PROMPT_GRACE_MS = 60_000L
        private const val MAX_IN_MEMORY_IMAGE_BYTES = 64L * 1024L * 1024L
    }

    private suspend fun completeUnlock(mvk: ByteArray) {
        val res = withContext(Dispatchers.IO) {
            try {
                session.unlock(mvk)
                runCatching { repository.loadIndex(mvk) }
            } finally {
                Arrays.fill(mvk, 0.toByte())
            }
        }
        res.onSuccess { index ->
            rawIndex = index
            _uiState.update {
                it.copy(
                    authState = VaultAuthState.UNLOCKED,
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
            _uiState.update {
                it.copy(
                    isBusy = false,
                    authError = "Errore apertura indice cifrato: ${err.message}"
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

        val storageBytes = repository.calculateVaultStorageBytes()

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
        wipeActiveImageBytes()
        playerController.release()
        session.wipe()
    }
}
