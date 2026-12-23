package com.localvault.filescrypted.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFolderUpload
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localvault.filescrypted.data.MediaFilter
import com.localvault.filescrypted.data.TransferProgress
import com.localvault.filescrypted.data.VaultFolder
import com.localvault.filescrypted.data.VaultItem
import com.localvault.filescrypted.data.VaultMediaType
import com.localvault.filescrypted.player.PlaybackUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultHomeScreen(
    uiState: VaultUiState,
    playbackState: PlaybackUiState,
    onNavigateUp: () -> Unit,
    onOpenFolder: (String?) -> Unit,
    onSelectFilter: (MediaFilter) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onLockVault: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onExportFolder: (VaultFolder) -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    onRenameItem: (String, String) -> Unit,
    onExportItem: (VaultItem) -> Unit,
    onDeleteItem: (String) -> Unit,
    onCancelTransfer: () -> Unit,
    onExpandAudioPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStopAudio: () -> Unit,
    onConsumeStatusMessage: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddSheet by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var folderToRename by remember { mutableStateOf<VaultFolder?>(null) }
    var folderToDelete by remember { mutableStateOf<VaultFolder?>(null) }
    var folderToExport by remember { mutableStateOf<VaultFolder?>(null) }
    var itemToRename by remember { mutableStateOf<VaultItem?>(null) }
    var itemToDelete by remember { mutableStateOf<VaultItem?>(null) }
    var itemToExport by remember { mutableStateOf<VaultItem?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onConsumeStatusMessage()
    }

    val currentTitle = uiState.breadcrumbs.lastOrNull()?.name ?: "Encrypted Files"
    val showAudioMiniPlayer = playbackState.isAudioMode && playbackState.activeItem != null && uiState.activeVideoItem == null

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
                    if (uiState.currentFolderId != null) {
                        IconButton(onClick = onNavigateUp) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Indietro",
                                tint = VaultColors.TextPrimary
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .padding(start = 12.dp)
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VaultColors.PrimaryDark),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = VaultColors.Primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = currentTitle,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (uiState.currentFolderId == null) {
                            Text(
                                text = "Offline • ${formatFileSize(uiState.totalStorageBytes)} cifrati",
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextSecondary
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onToggleSearch) {
                        Icon(
                            imageVector = if (uiState.isSearchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                            contentDescription = "Cerca",
                            tint = VaultColors.TextPrimary
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Impostazioni",
                            tint = VaultColors.TextPrimary
                        )
                    }
                    IconButton(onClick = onLockVault) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Blocca caveau",
                            tint = VaultColors.TextPrimary
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddSheet = true },
                containerColor = VaultColors.Primary,
                contentColor = VaultColors.OnPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.padding(bottom = if (showAudioMiniPlayer) 68.dp else 0.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Aggiungi"
                )
            }
        },
        bottomBar = {
            if (showAudioMiniPlayer) {
                DockedAudioMiniPlayer(
                    state = playbackState,
                    onExpand = onExpandAudioPlayer,
                    onTogglePlayPause = onTogglePlayPause,
                    onClose = onStopAudio
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val progress = uiState.transferProgress
            if (progress != null) {
                TransferProgressCard(
                    progress = progress,
                    onCancel = onCancelTransfer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            } else if (uiState.isBusy) {
                LinearProgressIndicator(
                    color = VaultColors.Primary,
                    trackColor = VaultColors.SurfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(visible = uiState.isSearchVisible) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Cerca cartelle o file…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false
                    ),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = VaultColors.TextSecondary
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Pulisci",
                                    tint = VaultColors.TextSecondary
                                )
                            }
                        }
                    },
                    colors = vaultTextFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (uiState.breadcrumbs.isNotEmpty() && uiState.selectedFilter == MediaFilter.ALL && uiState.searchQuery.isBlank()) {
                BreadcrumbRow(
                    breadcrumbs = uiState.breadcrumbs,
                    onOpenFolder = onOpenFolder
                )
            }

            FilterChipsRow(
                selectedFilter = uiState.selectedFilter,
                counts = uiState.categoryCounts,
                onSelectFilter = onSelectFilter
            )

            val showHero = uiState.currentFolderId == null &&
                uiState.selectedFilter == MediaFilter.ALL &&
                uiState.searchQuery.isBlank()

            val isEmpty = uiState.visibleFolders.isEmpty() && uiState.visibleItems.isEmpty()
            if (isEmpty) {
                VaultEmptyState(
                    isFiltered = uiState.selectedFilter != MediaFilter.ALL || uiState.searchQuery.isNotBlank(),
                    onCreateFolder = { showCreateFolderDialog = true },
                    onImportFiles = onImportFiles,
                    onImportFolder = onImportFolder,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = if (showAudioMiniPlayer) 96.dp else 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (showHero) {
                        item(key = "section_hero") {
                            VaultHeroCard(
                                storageBytes = uiState.totalStorageBytes,
                                folderCount = uiState.totalFolderCount,
                                itemCount = uiState.totalItemCount,
                                onImportFolder = onImportFolder,
                                onImportFiles = onImportFiles,
                                onCreateFolder = { showCreateFolderDialog = true }
                            )
                        }
                    }

                    if (uiState.visibleFolders.isNotEmpty()) {
                        item(key = "section_folders") {
                            Text(
                                text = "Cartelle",
                                style = MaterialTheme.typography.labelMedium,
                                color = VaultColors.TextSecondary,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                            )
                        }
                        val folderRows = uiState.visibleFolders.chunked(2)
                        items(folderRows, key = { row -> "row_${row.first().id}" }) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                row.forEach { folder ->
                                    FolderCard(
                                        folder = folder,
                                        entryCount = uiState.folderCounts[folder.id] ?: 0,
                                        onClick = { onOpenFolder(folder.id) },
                                        onExport = { folderToExport = folder },
                                        onRename = { folderToRename = folder },
                                        onDelete = { folderToDelete = folder },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (row.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (uiState.visibleItems.isNotEmpty()) {
                        item(key = "section_files") {
                            Text(
                                text = if (uiState.selectedFilter == MediaFilter.ALL) "File" else uiState.selectedFilter.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = VaultColors.TextSecondary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }
                        items(uiState.visibleItems, key = { it.id }) { item ->
                            FileRowCard(
                                item = item,
                                isCurrentlyPlaying = playbackState.activeItem?.id == item.id && playbackState.isPlaying,
                                onClick = { onOpenItem(item) },
                                onExport = { itemToExport = item },
                                onRename = { itemToRename = item },
                                onDelete = { itemToDelete = item }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = VaultColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Aggiungi al caveau",
                    style = MaterialTheme.typography.titleLarge,
                    color = VaultColors.TextPrimary
                )
                AddActionRow(
                    icon = Icons.Outlined.CreateNewFolder,
                    title = "Nuova cartella",
                    subtitle = "Crea una cartella (anche dentro altre cartelle)",
                    onClick = {
                        showAddSheet = false
                        showCreateFolderDialog = true
                    }
                )
                AddActionRow(
                    icon = Icons.Outlined.DriveFolderUpload,
                    title = "Importa cartella intera (bulk)",
                    subtitle = "Importa una cartella con tutte le sottocartelle e i file (video, audio, foto)",
                    onClick = {
                        showAddSheet = false
                        onImportFolder()
                    }
                )
                AddActionRow(
                    icon = Icons.Outlined.UploadFile,
                    title = "Importa file",
                    subtitle = "Video, audio, foto o documenti tramite Storage Access Framework",
                    onClick = {
                        showAddSheet = false
                        onImportFiles()
                    }
                )
            }
        }
    }

    if (showCreateFolderDialog) {
        NameInputDialog(
            title = "Nuova cartella",
            initialValue = "",
            confirmLabel = "Crea",
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name ->
                showCreateFolderDialog = false
                onCreateFolder(name)
            }
        )
    }

    folderToRename?.let { folder ->
        NameInputDialog(
            title = "Rinomina cartella",
            initialValue = folder.name,
            confirmLabel = "Salva",
            onDismiss = { folderToRename = null },
            onConfirm = { newName ->
                folderToRename = null
                onRenameFolder(folder.id, newName)
            }
        )
    }

    folderToDelete?.let { folder ->
        ConfirmDeleteDialog(
            title = "Elimina cartella",
            message = "Vuoi eliminare \"${folder.name}\" e tutto il suo contenuto cifrato? L'operazione non è reversibile.",
            onDismiss = { folderToDelete = null },
            onConfirm = {
                folderToDelete = null
                onDeleteFolder(folder.id)
            }
        )
    }

    itemToRename?.let { item ->
        NameInputDialog(
            title = "Rinomina file",
            initialValue = item.name,
            confirmLabel = "Salva",
            onDismiss = { itemToRename = null },
            onConfirm = { newName ->
                itemToRename = null
                onRenameItem(item.id, newName)
            }
        )
    }

    itemToDelete?.let { item ->
        ConfirmDeleteDialog(
            title = "Elimina file",
            message = "Vuoi eliminare definitivamente \"${item.name}\" dal caveau?",
            onDismiss = { itemToDelete = null },
            onConfirm = {
                itemToDelete = null
                onDeleteItem(item.id)
            }
        )
    }

    folderToExport?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderToExport = null },
            containerColor = VaultColors.SurfaceElevated,
            title = { Text("Esporta cartella in chiaro", color = VaultColors.TextPrimary) },
            text = {
                Text(
                    text = "I file in \"${folder.name}\" verranno decifrati e salvati senza protezione nella cartella esterna scelta. Saranno visibili alla Galleria, a Google Foto e ad altre app.",
                    color = VaultColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    folderToExport = null
                    onExportFolder(folder)
                }) {
                    Text("Continua", color = VaultColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToExport = null }) {
                    Text("Annulla", color = VaultColors.TextSecondary)
                }
            }
        )
    }

    itemToExport?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToExport = null },
            containerColor = VaultColors.SurfaceElevated,
            title = { Text("Esporta file in chiaro", color = VaultColors.TextPrimary) },
            text = {
                Text(
                    text = "\"${item.name}\" verrà decifrato e salvato senza protezione fuori dal caveau. Sarà visibile alle altre app e ai backup di sistema.",
                    color = VaultColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    itemToExport = null
                    onExportItem(item)
                }) {
                    Text("Continua", color = VaultColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToExport = null }) {
                    Text("Annulla", color = VaultColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun VaultHeroCard(
    storageBytes: Long,
    folderCount: Int,
    itemCount: Int,
    onImportFolder: () -> Unit,
    onImportFiles: () -> Unit,
    onCreateFolder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(VaultColors.HeroGradient)
            .border(1.dp, VaultColors.Primary.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = formatFileSize(storageBytes),
                    style = MaterialTheme.typography.headlineMedium,
                    color = VaultColors.TextPrimary
                )
                Text(
                    text = "$folderCount cartelle • $itemCount file cifrati",
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
            }
            Text(
                text = "Offline • AES-256",
                style = MaterialTheme.typography.labelMedium,
                color = VaultColors.Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(VaultColors.Primary.copy(alpha = 0.14f))
                    .border(1.dp, VaultColors.Primary.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionButton(
                icon = Icons.Outlined.DriveFolderUpload,
                label = "Cartella",
                onClick = onImportFolder,
                modifier = Modifier.weight(1f)
            )
            QuickActionButton(
                icon = Icons.Outlined.UploadFile,
                label = "File",
                onClick = onImportFiles,
                modifier = Modifier.weight(1f)
            )
            QuickActionButton(
                icon = Icons.Outlined.CreateNewFolder,
                label = "Nuova",
                onClick = onCreateFolder,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(VaultColors.Surface.copy(alpha = 0.72f))
            .border(1.dp, VaultColors.Border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VaultColors.Primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = VaultColors.TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun BreadcrumbRow(
    breadcrumbs: List<VaultFolder>,
    onOpenFolder: (String?) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Home",
            style = MaterialTheme.typography.labelMedium,
            color = VaultColors.Primary,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenFolder(null) }
                .padding(horizontal = 6.dp, vertical = 4.dp)
        )
        breadcrumbs.forEachIndexed { index, folder ->
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = VaultColors.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            val isLast = index == breadcrumbs.lastIndex
            Text(
                text = folder.name,
                style = MaterialTheme.typography.labelMedium,
                color = if (isLast) VaultColors.TextPrimary else VaultColors.Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isLast) { onOpenFolder(folder.id) }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun FilterChipsRow(
    selectedFilter: MediaFilter,
    counts: Map<MediaFilter, Int>,
    onSelectFilter: (MediaFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MediaFilter.entries.forEach { filter ->
            val selected = filter == selectedFilter
            val count = counts[filter] ?: 0
            FilterChip(
                selected = selected,
                onClick = { onSelectFilter(filter) },
                label = {
                    Text(
                        text = if (count > 0) "${filter.label} ($count)" else filter.label,
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = VaultColors.Surface,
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

@Composable
private fun FolderCard(
    folder: VaultFolder,
    entryCount: Int,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(VaultColors.Surface)
            .border(1.dp, VaultColors.Border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(VaultColors.PrimaryDark),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = VaultColors.FolderAccent,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleMedium,
                color = VaultColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (entryCount == 1) "1 elemento" else "$entryCount elementi",
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
                maxLines = 1
            )
        }
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Azioni cartella",
                    tint = VaultColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = VaultColors.SurfaceElevated
            ) {
                DropdownMenuItem(
                    text = { Text("Esporta cartella (in chiaro)", color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Outlined.Download, null, tint = VaultColors.Primary) },
                    onClick = {
                        menuExpanded = false
                        onExport()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Rinomina", color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = VaultColors.TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Elimina", color = VaultColors.Danger) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = VaultColors.Danger) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
private fun FileRowCard(
    item: VaultItem,
    isCurrentlyPlaying: Boolean,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val (icon, badgeColor) = mediaIconAndColor(item.mediaType)
    val metaParts = buildList {
        add(formatFileSize(item.sizeBytes))
        item.durationMs?.takeIf { it > 0L }?.let { add(formatDuration(it)) }
        if (isCurrentlyPlaying) add("In riproduzione")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(VaultColors.Surface)
            .border(
                width = 1.dp,
                color = if (isCurrentlyPlaying) badgeColor.copy(alpha = 0.6f) else VaultColors.Border,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(badgeColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                color = VaultColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metaParts.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = if (isCurrentlyPlaying) badgeColor else VaultColors.TextSecondary,
                maxLines = 1
            )
        }
        if (item.mediaType == VaultMediaType.VIDEO || item.mediaType == VaultMediaType.AUDIO) {
            Icon(
                imageVector = Icons.Outlined.PlayArrow,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Azioni file",
                    tint = VaultColors.TextSecondary
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = VaultColors.SurfaceElevated
            ) {
                DropdownMenuItem(
                    text = { Text("Apri", color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(icon, null, tint = badgeColor) },
                    onClick = {
                        menuExpanded = false
                        onClick()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Esporta (in chiaro)", color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Outlined.Download, null, tint = VaultColors.Primary) },
                    onClick = {
                        menuExpanded = false
                        onExport()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Rinomina", color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = VaultColors.TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Elimina", color = VaultColors.Danger) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = VaultColors.Danger) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
fun TransferProgressCard(
    progress: TransferProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(VaultColors.SurfaceElevated)
            .border(1.dp, VaultColors.Primary.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
    ) {
        val header = buildString {
            append(progress.kind.title)
            if (progress.totalFiles > 0) {
                append(": ${progress.processedFiles}/${progress.totalFiles} file")
            }
            if (progress.extraLabel.isNotEmpty()) {
                append(" (${progress.extraLabel})")
            }
        }
        val subtitle = buildString {
            if (progress.totalBytes > 0L) {
                append("${formatFileSize(progress.bytesTransferred)} / ${formatFileSize(progress.totalBytes)}")
                if (progress.currentFileName.isNotEmpty()) append(" • ")
            }
            append(progress.currentFileName)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = header,
                    style = MaterialTheme.typography.labelMedium,
                    color = VaultColors.Primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(onClick = onCancel) {
                Text("Annulla", color = VaultColors.Danger, style = MaterialTheme.typography.labelMedium)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        val fraction = when {
            progress.totalBytes > 0L ->
                (progress.bytesTransferred.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
            progress.totalFiles > 0 ->
                (progress.processedFiles.toFloat() / progress.totalFiles.toFloat()).coerceIn(0f, 1f)
            else -> null
        }
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                color = VaultColors.Primary,
                trackColor = VaultColors.Border,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        } else {
            LinearProgressIndicator(
                color = VaultColors.Primary,
                trackColor = VaultColors.Border,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun VaultEmptyState(
    isFiltered: Boolean,
    onCreateFolder: () -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(VaultColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.FolderOpen,
                contentDescription = null,
                tint = VaultColors.Primary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isFiltered) "Nessun risultato" else "Il caveau è pronto",
            style = MaterialTheme.typography.titleLarge,
            color = VaultColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isFiltered) {
                "Prova a cambiare filtro o testo di ricerca."
            } else {
                "Crea cartelle personalizzate o importa intere cartelle/file per cifrarli in locale e riprodurli in streaming RAM."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = VaultColors.TextSecondary,
            textAlign = TextAlign.Center
        )
        if (!isFiltered) {
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onImportFolder) {
                    Icon(Icons.Outlined.DriveFolderUpload, null, tint = VaultColors.Primary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Importa cartella", color = VaultColors.Primary)
                }
                TextButton(onClick = onImportFiles) {
                    Icon(Icons.Outlined.UploadFile, null, tint = VaultColors.Primary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Importa file", color = VaultColors.Primary)
                }
            }
            TextButton(onClick = onCreateFolder) {
                Icon(Icons.Outlined.CreateNewFolder, null, tint = VaultColors.TextSecondary)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Nuova cartella vuota", color = VaultColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun AddActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(VaultColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(VaultColors.PrimaryDark),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VaultColors.Primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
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
private fun NameInputDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = { Text(title, color = VaultColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("Nome") },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false
                ),
                colors = vaultTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) {
                Text(confirmLabel, color = VaultColors.Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla", color = VaultColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = { Text(title, color = VaultColors.TextPrimary) },
        text = { Text(message, color = VaultColors.TextSecondary) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Elimina", color = VaultColors.Danger)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla", color = VaultColors.TextSecondary)
            }
        }
    )
}

private fun mediaIconAndColor(type: VaultMediaType): Pair<ImageVector, Color> = when (type) {
    VaultMediaType.VIDEO -> Icons.Outlined.VideoFile to VaultColors.VideoBadge
    VaultMediaType.AUDIO -> Icons.Outlined.AudioFile to VaultColors.AudioBadge
    VaultMediaType.IMAGE -> Icons.Outlined.Image to VaultColors.ImageBadge
    VaultMediaType.DOCUMENT, VaultMediaType.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile to VaultColors.FileBadge
}
