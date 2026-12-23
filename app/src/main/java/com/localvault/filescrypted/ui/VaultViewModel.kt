package com.localvault.filescrypted.ui

import android.app.Application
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
import com.localvault.filescrypted.data.VaultPreferences
import com.localvault.filescrypted.data.VaultRepository
import com.localvault.filescrypted.player.PlaybackUiState
import com.localvault.filescrypted.player.VaultPlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Arrays
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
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
    val activeImageItem: VaultItem? = null,
    val activeImageBytes: ByteArray? = null,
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

    /** Prevents auto-lock while a system picker, biometric prompt, or settings screen is open. */
    @Volatile
    var isSystemPromptOpen: Boolean = false

    private var activeTransferJob: Job? = null
    private val transferCancelled = AtomicBoolean(false)

    private val _uiState = MutableStateFlow(
        VaultUiState(
            authState = if (keyManager.hasVault()) VaultAuthState.LOCKED else VaultAuthState.SETUP,
            isBiometricEnabled = keyManager.isBiometricEnabled(),
            autoPromptBiometric = currentPrefs.autoPromptBiometric,
            autoLockDelaySeconds = currentPrefs.autoLockDelaySeconds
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
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.unlockWithPassword(password.toCharArray())
            }
            if (mvk == null) {
                _uiState.update {
                    it.copy(isBusy = false, authError = "Password errata.")
                }
                return@launch
            }
            completeUnlock(mvk)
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
            completeUnlock(mvk)
        }
    }

    fun unlockWithBiometricGated() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, authError = null) }
            val mvk = withContext(Dispatchers.Default) {
                keyManager.unlockWithBiometricGated()
            }
            if (mvk == null) {
                _uiState.update {
                    it.copy(isBusy = false, authError = "Chiave biometrica non disponibile. Usa la Master Password.")
                }
                return@launch
            }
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

    fun completeGatedBiometricEnrollment(mode: BiometricMode) {
        val keyCopy = session.keyCopy() ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { keyManager.enableBiometricGated(keyCopy, mode) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
            }
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        isBiometricEnabled = true,
                        biometricStatusError = null,
                        statusMessage = "Sblocco rapido attivato con AndroidKeyStore."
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
                            passwordChangeError = null,
                            passwordChangeSuccess = true,
                            statusMessage = "Master Password aggiornata. Ricorda di aggiornare eventuali backup cifrati."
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
        backgroundedAtElapsedMs = null
        playerController.stopAndClear()
        wipeActiveImageBytes()
        session.wipe()
        rawIndex = VaultIndex()
        _uiState.update {
            VaultUiState(
                authState = if (keyManager.hasVault()) VaultAuthState.LOCKED else VaultAuthState.SETUP,
                isBiometricEnabled = keyManager.isBiometricEnabled(),
                autoPromptBiometric = currentPrefs.autoPromptBiometric,
                autoLockDelaySeconds = currentPrefs.autoLockDelaySeconds
            )
        }
    }

    fun onAppStopped() {
        val transferActive = activeTransferJob?.isActive == true
        if (!isSystemPromptOpen && !transferActive && _uiState.value.authState == VaultAuthState.UNLOCKED) {
            if (currentPrefs.autoLockDelaySeconds <= 0) {
                lockVault()
            } else {
                backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }

    fun onAppStarted() {
        val ts = backgroundedAtElapsedMs ?: return
        backgroundedAtElapsedMs = null
        val elapsedMs = SystemClock.elapsedRealtime() - ts
        if (elapsedMs >= currentPrefs.autoLockDelaySeconds * 1000L &&
            _uiState.value.authState == VaultAuthState.UNLOCKED &&
            activeTransferJob?.isActive != true
        ) {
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
                                _uiState.update { it.copy(transferProgress = progress.toTransferProgress()) }
                            }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
            result.onSuccess { bulk ->
                rawIndex = bulk.index
                val msg = when {
                    bulk.importedFiles == 1 && bulk.failedFiles == 0 -> "1 file cifrato e salvato nel caveau."
                    bulk.importedFiles > 1 && bulk.failedFiles == 0 -> "${bulk.importedFiles} file cifrati e salvati nel caveau."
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
        }
    }

    fun importFolderTree(treeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
        val keyCopy = session.keyCopy() ?: return
        val parentFolderId = _uiState.value.currentFolderId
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
                                _uiState.update { it.copy(transferProgress = progress.toTransferProgress()) }
                            }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
            result.onSuccess { bulk ->
                rawIndex = bulk.index
                val msg = when {
                    bulk.failedFiles == 0 ->
                        "Importate ${bulk.createdFolders} cartelle e ${bulk.importedFiles} file cifrati."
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
        }
    }

    fun startEncryptedBackup(destinationTreeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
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
                            _uiState.update { it.copy(transferProgress = progress) }
                        },
                        isCancelled = { transferCancelled.get() }
                    )
                }
            }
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
                    completeUnlock(mvk)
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
                                _uiState.update { it.copy(transferProgress = progress) }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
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
        }
    }

    fun exportFolderDecrypted(folder: VaultFolder, destinationTreeUri: Uri) {
        if (activeTransferJob?.isActive == true) {
            _uiState.update { it.copy(statusMessage = "Attendi la fine del trasferimento in corso.") }
            return
        }
        val keyCopy = session.keyCopy() ?: return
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
                                _uiState.update { it.copy(transferProgress = progress) }
                            },
                            isCancelled = { transferCancelled.get() }
                        )
                    }
                }
            } finally {
                Arrays.fill(keyCopy, 0.toByte())
            }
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
        when (item.mediaType) {
            VaultMediaType.VIDEO -> {
                _uiState.update { it.copy(activeVideoItem = item, isAudioSheetExpanded = false) }
                playerController.playItem(item)
            }
            VaultMediaType.AUDIO -> {
                _uiState.update { it.copy(activeVideoItem = null) }
                playerController.playItem(item)
            }
            VaultMediaType.IMAGE -> {
                openImageInMemory(item)
            }
            VaultMediaType.DOCUMENT, VaultMediaType.OTHER -> {
                _uiState.update {
                    it.copy(
                        statusMessage = "File cifrato nel caveau (${formatFileSize(item.sizeBytes)}). Export cifrato in arrivo nel prossimo step."
                    )
                }
            }
        }
    }

    fun closeVideoPlayer() {
        playerController.stopAndClear()
        _uiState.update { it.copy(activeVideoItem = null) }
    }

    fun closeImageViewer() {
        wipeActiveImageBytes()
        _uiState.update { it.copy(activeImageItem = null, activeImageBytes = null) }
    }

    private fun openImageInMemory(item: VaultItem) {
        val keyCopy = session.keyCopy() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = withContext(Dispatchers.IO) {
                try {
                    runCatching { repository.decryptItemToMemory(keyCopy, item) }
                } finally {
                    Arrays.fill(keyCopy, 0.toByte())
                }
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

        val visibleItems = rawIndex.items
            .filter { item ->
                val matchesFolder = isGlobalFilter || item.folderId == currentFolderId
                val matchesFilter = filter.matches(item.mediaType)
                val matchesQuery = !isSearching || item.name.lowercase().contains(query)
                matchesFolder && matchesFilter && matchesQuery
            }
            .sortedByDescending { it.createdAt }

        val categoryCounts = MediaFilter.entries.associateWith { f ->
            rawIndex.items.count { f.matches(it.mediaType) }
        }

        val storageBytes = repository.calculateVaultStorageBytes()

        _uiState.update {
            it.copy(
                breadcrumbs = breadcrumbs,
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
