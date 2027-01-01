package com.localvault.pangolock.ui

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFolderUpload
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.snapshotFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localvault.pangolock.R
import com.localvault.pangolock.data.DocumentKind
import com.localvault.pangolock.data.DocumentParser
import com.localvault.pangolock.data.FolderTreeNode
import com.localvault.pangolock.data.MediaFilter
import com.localvault.pangolock.data.TransferProgress
import com.localvault.pangolock.data.VaultFolder
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.VaultMediaType
import com.localvault.pangolock.data.VaultOrganizer
import com.localvault.pangolock.data.VaultSortOrder
import com.localvault.pangolock.player.PlaybackUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultHomeScreen(
    uiState: VaultUiState,
    playbackState: PlaybackUiState,
    onNavigateUp: () -> Unit,
    onOpenFolder: (String?) -> Unit,
    onSelectFilter: (MediaFilter) -> Unit,
    onSetGlobalFilterScope: (Boolean) -> Unit,
    onSelectSortOrder: (VaultSortOrder) -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleHeroCollapsed: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onLockVault: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onMoveFolder: (String, String?) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onExportFolder: (VaultFolder) -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    onNewEncryptedNote: () -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleFavoriteSelected: () -> Unit,
    onRenameItem: (String, String) -> Unit,
    onExportItem: (VaultItem) -> Unit,
    onExportSelectedItems: () -> Unit,
    onDeleteItem: (String) -> Unit,
    onToggleItemSelection: (String) -> Unit,
    onSelectAllItems: () -> Unit,
    onClearSelection: () -> Unit,
    onMoveItems: (Set<String>, String?) -> Unit,
    onDeleteSelectedItems: () -> Unit,
    onDismissFailedUnlockBanner: () -> Unit,
    onClearFailedUnlockLog: () -> Unit,
    getFolderPathForItem: (VaultItem) -> String,
    onLoadThumbnail: suspend (VaultItem) -> Bitmap?,
    onScrollPositionChanged: (String?, Int, Int) -> Unit,
    getSavedFolderScroll: (String?) -> Pair<Int, Int>,
    onConsumePendingHomeScroll: () -> Unit,
    onCancelTransfer: () -> Unit,
    onConfirmDeleteOriginals: () -> Unit,
    onDismissDeleteOriginals: () -> Unit,
    onExpandAudioPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStopAudio: () -> Unit,
    onConsumeStatusMessage: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val hostView = LocalView.current
    var showAddSheet by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var folderToRename by remember { mutableStateOf<VaultFolder?>(null) }
    var folderToMove by remember { mutableStateOf<VaultFolder?>(null) }
    var folderToDelete by remember { mutableStateOf<VaultFolder?>(null) }
    var folderToExport by remember { mutableStateOf<VaultFolder?>(null) }
    var itemToRename by remember { mutableStateOf<VaultItem?>(null) }
    var itemToInfo by remember { mutableStateOf<VaultItem?>(null) }
    var itemToDelete by remember { mutableStateOf<VaultItem?>(null) }
    var itemToExport by remember { mutableStateOf<VaultItem?>(null) }
    var moveTargetIds by remember { mutableStateOf<Set<String>?>(null) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var confirmBatchExport by remember { mutableStateOf(false) }
    var showFailedLogDialog by remember { mutableStateOf(false) }

    val toggleSelectWithHaptic: (String) -> Unit = { id ->
        if (uiState.selectedItemIds.isEmpty()) {
            hostView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        onToggleItemSelection(id)
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onConsumeStatusMessage()
    }

    val isSelectionMode = uiState.selectedItemIds.isNotEmpty()
    val currentTitle = uiState.breadcrumbs.lastOrNull()?.name ?: stringResource(R.string.app_name)
    val showAudioMiniPlayer = playbackState.isAudioMode && playbackState.activeItem != null && uiState.activeVideoItem == null

    Scaffold(
        containerColor = VaultColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = VaultColors.SurfaceElevated,
                        titleContentColor = VaultColors.TextPrimary
                    ),
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.common_cancel), tint = VaultColors.TextPrimary)
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.home_selected_count, uiState.selectedItemIds.size),
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    actions = {
                        IconButton(onClick = onSelectAllItems) {
                            Icon(Icons.Outlined.SelectAll, stringResource(R.string.home_select_all), tint = VaultColors.TextPrimary)
                        }
                        IconButton(onClick = { moveTargetIds = uiState.selectedItemIds }) {
                            Icon(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.home_btn_move), tint = VaultColors.Primary)
                        }
                        IconButton(onClick = { confirmBulkDelete = true }) {
                            Icon(Icons.Outlined.Delete, stringResource(R.string.common_delete), tint = VaultColors.Danger)
                        }
                    }
                )
            } else {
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
                                    contentDescription = stringResource(R.string.common_back),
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
                                    text = "${stringResource(R.string.home_vault_subtitle)} • ${formatFileSize(uiState.totalStorageBytes)}",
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
                                contentDescription = stringResource(R.string.common_search),
                                tint = VaultColors.TextPrimary
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.common_settings),
                                tint = VaultColors.TextPrimary
                            )
                        }
                        IconButton(onClick = onLockVault) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = stringResource(R.string.home_lock_vault),
                                tint = VaultColors.TextPrimary
                            )
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!isSelectionMode) {
                FloatingActionButton(
                    onClick = { showAddSheet = true },
                    containerColor = VaultColors.Primary,
                    contentColor = VaultColors.OnPrimary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(bottom = if (showAudioMiniPlayer) 68.dp else 0.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.common_add))
                }
            }
        },
        bottomBar = {
            if (isSelectionMode) {
                val singleSelected = if (uiState.selectedItemIds.size == 1) {
                    val onlyId = uiState.selectedItemIds.first()
                    uiState.visibleItems.firstOrNull { it.id == onlyId }
                } else null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VaultColors.Surface)
                        .border(1.dp, VaultColors.Primary.copy(alpha = 0.28f))
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockActionButton(Icons.Outlined.Star, stringResource(R.string.filter_favorites), Color(0xFFFBBF24), onToggleFavoriteSelected)
                    DockActionButton(Icons.AutoMirrored.Outlined.DriveFileMove, stringResource(R.string.home_btn_move), VaultColors.Primary) {
                        moveTargetIds = uiState.selectedItemIds
                    }
                    DockActionButton(Icons.Outlined.Download, stringResource(R.string.common_export_plaintext).substringBefore(' '), VaultColors.Primary) {
                        confirmBatchExport = true
                    }
                    if (singleSelected != null) {
                        DockActionButton(Icons.Outlined.Edit, stringResource(R.string.common_rename), VaultColors.TextPrimary) {
                            itemToRename = singleSelected
                        }
                        DockActionButton(Icons.Outlined.Info, stringResource(R.string.info_dialog_title), VaultColors.TextPrimary) {
                            itemToInfo = singleSelected
                        }
                    }
                    DockActionButton(Icons.Outlined.Delete, stringResource(R.string.common_delete), VaultColors.Danger) {
                        confirmBulkDelete = true
                    }
                }
            } else if (showAudioMiniPlayer) {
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
                    placeholder = { Text(stringResource(R.string.home_search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false
                    ),
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, null, tint = VaultColors.TextSecondary)
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Outlined.Close, stringResource(R.string.common_clear), tint = VaultColors.TextSecondary)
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

            // Discreet failed-unlock notice (Primary vault only; zero camera/network)
            if (uiState.isPrimaryVault && uiState.unreadFailedAttempts > 0 && !isSelectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(VaultColors.Danger.copy(alpha = 0.14f))
                        .border(1.dp, VaultColors.Danger.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .clickable { showFailedLogDialog = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.WarningAmber, null, tint = VaultColors.Danger, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.failed_banner_msg, uiState.unreadFailedAttempts),
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismissFailedUnlockBanner,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.common_cancel), tint = VaultColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Breadcrumbs stay ALWAYS visible inside folders so users never lose spatial context.
            if (uiState.breadcrumbs.isNotEmpty()) {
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

            val showScopeToggle = uiState.currentFolderId != null &&
                (uiState.selectedFilter != MediaFilter.ALL || uiState.isSearchVisible)
            if (showScopeToggle) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val folderSelected = !uiState.isGlobalFilterScope
                    Text(
                        text = stringResource(R.string.scope_this_folder),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (folderSelected) VaultColors.Primary else VaultColors.TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (folderSelected) VaultColors.PrimaryDark else VaultColors.Surface)
                            .border(
                                1.dp,
                                if (folderSelected) VaultColors.Primary.copy(alpha = 0.6f) else VaultColors.Border,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { onSetGlobalFilterScope(false) }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                    Text(
                        text = stringResource(R.string.scope_all_vault),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (!folderSelected) VaultColors.Primary else VaultColors.TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (!folderSelected) VaultColors.PrimaryDark else VaultColors.Surface)
                            .border(
                                1.dp,
                                if (!folderSelected) VaultColors.Primary.copy(alpha = 0.6f) else VaultColors.Border,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { onSetGlobalFilterScope(true) }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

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
                val listState = rememberLazyListState()
                val monthYearFmt = remember { SimpleDateFormat("MMM yyyy", Locale.getDefault()) }
                val cols = when (uiState.viewMode) {
                    1 -> 2
                    2 -> 3
                    else -> 1
                }
                val itemRowsCount = if (cols > 1) (uiState.visibleItems.size + cols - 1) / cols else uiState.visibleItems.size
                val headerPrefixCount = (if (showHero && !isSelectionMode) 1 else 0) +
                    (if (uiState.visibleFolders.isNotEmpty()) 1 + (uiState.visibleFolders.size + 1) / 2 else 0) +
                    (if (uiState.visibleItems.isNotEmpty()) 1 else 0)
                val totalListEntries = headerPrefixCount + itemRowsCount

                // Restore per-folder scroll position or post-unlock resume position.
                LaunchedEffect(uiState.currentFolderId) {
                    val pendingIdx = uiState.pendingHomeScrollIndex
                    if (pendingIdx != null) {
                        listState.scrollToItem(pendingIdx.coerceAtLeast(0))
                        onConsumePendingHomeScroll()
                    } else {
                        val (savedIdx, savedOff) = getSavedFolderScroll(uiState.currentFolderId)
                        listState.scrollToItem(savedIdx.coerceAtLeast(0), savedOff.coerceAtLeast(0))
                    }
                }

                LaunchedEffect(listState, uiState.currentFolderId) {
                    snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                        .distinctUntilChanged()
                        .collect { (idx, off) ->
                            onScrollPositionChanged(uiState.currentFolderId, idx, off)
                        }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = if (showAudioMiniPlayer) 96.dp else 88.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (uiState.viewMode == 2) 6.dp else 10.dp)
                    ) {
                        if (showHero && !isSelectionMode) {
                            item(key = "section_hero") {
                                VaultHeroCard(
                                    storageBytes = uiState.totalStorageBytes,
                                    folderCount = uiState.totalFolderCount,
                                    itemCount = uiState.totalItemCount,
                                    collapsed = uiState.heroCollapsed,
                                    onToggleCollapse = onToggleHeroCollapsed,
                                    onImportFolder = onImportFolder,
                                    onImportFiles = onImportFiles,
                                    onCreateFolder = { showCreateFolderDialog = true }
                                )
                            }
                        }

                        if (uiState.visibleFolders.isNotEmpty()) {
                            item(key = "section_folders") {
                                Text(
                                    text = stringResource(R.string.home_section_folders),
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
                                            totalSizeBytes = uiState.folderSizes[folder.id] ?: 0L,
                                            onClick = { onOpenFolder(folder.id) },
                                            onExport = { folderToExport = folder },
                                            onMove = { folderToMove = folder },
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
                            item(key = "section_files_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (uiState.selectedFilter == MediaFilter.ALL) {
                                            "${stringResource(R.string.home_section_files)} (${uiState.visibleItems.size})"
                                        } else {
                                            "${uiState.selectedFilter.localizedLabel()} (${uiState.visibleItems.size})"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = VaultColors.TextSecondary
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { showSortMenu = true }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.Sort,
                                                    contentDescription = stringResource(R.string.sort_label),
                                                    tint = VaultColors.TextSecondary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = uiState.sortOrder.localizedLabel(),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = VaultColors.TextSecondary
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = showSortMenu,
                                                onDismissRequest = { showSortMenu = false },
                                                containerColor = VaultColors.SurfaceElevated
                                            ) {
                                                VaultSortOrder.entries.forEach { order ->
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = order.localizedLabel(),
                                                                color = if (order == uiState.sortOrder) {
                                                                    VaultColors.Primary
                                                                } else {
                                                                    VaultColors.TextPrimary
                                                                }
                                                            )
                                                        },
                                                        trailingIcon = if (order == uiState.sortOrder) {
                                                            { Icon(Icons.Outlined.Check, null, tint = VaultColors.Primary, modifier = Modifier.size(16.dp)) }
                                                        } else null,
                                                        onClick = {
                                                            showSortMenu = false
                                                            onSelectSortOrder(order)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = onToggleViewMode,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            val viewIcon = when (uiState.viewMode) {
                                                1 -> Icons.Outlined.Apps
                                                2 -> Icons.AutoMirrored.Outlined.ViewList
                                                else -> Icons.Outlined.GridView
                                            }
                                            val viewCd = when (uiState.viewMode) {
                                                1 -> R.string.view_compact_grid
                                                2 -> R.string.view_list
                                                else -> R.string.view_grid
                                            }
                                            Icon(
                                                imageVector = viewIcon,
                                                contentDescription = stringResource(viewCd),
                                                tint = VaultColors.Primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            when (uiState.viewMode) {
                                2 -> {
                                    val itemRows = uiState.visibleItems.chunked(3)
                                    items(itemRows, key = { row -> "cgrid_${row.first().id}" }) { row ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            row.forEach { item ->
                                                val isSelected = item.id in uiState.selectedItemIds
                                                CompactGridItemCard(
                                                    item = item,
                                                    showThumbnails = uiState.showThumbnails,
                                                    isSelectionMode = isSelectionMode,
                                                    isSelected = isSelected,
                                                    onLoadThumbnail = onLoadThumbnail,
                                                    onClick = {
                                                        if (isSelectionMode) onToggleItemSelection(item.id) else onOpenItem(item)
                                                    },
                                                    onLongClick = { toggleSelectWithHaptic(item.id) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(3 - row.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                                1 -> {
                                    val itemRows = uiState.visibleItems.chunked(2)
                                    items(itemRows, key = { row -> "grid_${row.first().id}" }) { row ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            row.forEach { item ->
                                                val isSelected = item.id in uiState.selectedItemIds
                                                FileGridCard(
                                                    item = item,
                                                    relativePath = uiState.relativeFolderPaths[item.id],
                                                    showThumbnails = uiState.showThumbnails,
                                                    isSelectionMode = isSelectionMode,
                                                    isSelected = isSelected,
                                                    isCurrentlyPlaying = playbackState.activeItem?.id == item.id && playbackState.isPlaying,
                                                    onLoadThumbnail = onLoadThumbnail,
                                                    onClick = {
                                                        if (isSelectionMode) onToggleItemSelection(item.id) else onOpenItem(item)
                                                    },
                                                    onLongClick = { toggleSelectWithHaptic(item.id) },
                                                    onSelect = { onToggleItemSelection(item.id) },
                                                    onToggleFavorite = { onToggleFavorite(item.id) },
                                                    onMove = { moveTargetIds = setOf(item.id) },
                                                    onExport = { itemToExport = item },
                                                    onRename = { itemToRename = item },
                                                    onDelete = { itemToDelete = item },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            if (row.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    items(uiState.visibleItems, key = { it.id }) { item ->
                                        val isSelected = item.id in uiState.selectedItemIds
                                        FileRowCard(
                                            item = item,
                                            relativePath = uiState.relativeFolderPaths[item.id],
                                            showThumbnails = uiState.showThumbnails,
                                            isSelectionMode = isSelectionMode,
                                            isSelected = isSelected,
                                            isCurrentlyPlaying = playbackState.activeItem?.id == item.id && playbackState.isPlaying,
                                            onLoadThumbnail = onLoadThumbnail,
                                            onClick = {
                                                if (isSelectionMode) onToggleItemSelection(item.id) else onOpenItem(item)
                                            },
                                            onLongClick = { onToggleItemSelection(item.id) },
                                            onSelect = { onToggleItemSelection(item.id) },
                                            onToggleFavorite = { onToggleFavorite(item.id) },
                                            onMove = { moveTargetIds = setOf(item.id) },
                                            onExport = { itemToExport = item },
                                            onRename = { itemToRename = item },
                                            onDelete = { itemToDelete = item }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    VaultFastScroller(
                        listState = listState,
                        totalItemCount = totalListEntries,
                        onLeft = uiState.fastScrollOnLeft,
                        minItemsToShow = 14,
                        contextLabelProvider = { targetIdx ->
                            val itemIdx = ((targetIdx - headerPrefixCount) * cols)
                                .coerceIn(0, (uiState.visibleItems.size - 1).coerceAtLeast(0))
                            val targetItem = uiState.visibleItems.getOrNull(itemIdx) ?: return@VaultFastScroller null
                            when (uiState.sortOrder) {
                                VaultSortOrder.DATE_DESC -> monthYearFmt.format(Date(targetItem.createdAt))
                                VaultSortOrder.NAME_ASC -> targetItem.name.firstOrNull()?.uppercaseChar()?.toString()
                                VaultSortOrder.SIZE_DESC -> formatFileSize(targetItem.sizeBytes)
                                VaultSortOrder.TYPE -> targetItem.mediaType.name.lowercase().replaceFirstChar { it.uppercase() }
                            }
                        }
                    )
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
            HardenDialogWindow()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_add_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = VaultColors.TextPrimary
                )
                AddActionRow(
                    icon = Icons.Outlined.NoteAdd,
                    title = stringResource(R.string.home_new_note),
                    subtitle = stringResource(R.string.home_new_note_sub),
                    onClick = {
                        showAddSheet = false
                        onNewEncryptedNote()
                    }
                )
                AddActionRow(
                    icon = Icons.Outlined.CreateNewFolder,
                    title = stringResource(R.string.home_new_folder),
                    subtitle = stringResource(R.string.home_new_folder_sub),
                    onClick = {
                        showAddSheet = false
                        showCreateFolderDialog = true
                    }
                )
                AddActionRow(
                    icon = Icons.Outlined.DriveFolderUpload,
                    title = stringResource(R.string.home_import_folder),
                    subtitle = stringResource(R.string.home_import_folder_sub),
                    onClick = {
                        showAddSheet = false
                        onImportFolder()
                    }
                )
                AddActionRow(
                    icon = Icons.Outlined.UploadFile,
                    title = stringResource(R.string.home_import_files),
                    subtitle = stringResource(R.string.home_import_files_sub),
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
            title = stringResource(R.string.home_new_folder),
            initialValue = "",
            confirmLabel = stringResource(R.string.home_btn_create),
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name ->
                showCreateFolderDialog = false
                onCreateFolder(name)
            }
        )
    }

    folderToRename?.let { folder ->
        NameInputDialog(
            title = stringResource(R.string.home_rename_folder),
            initialValue = folder.name,
            confirmLabel = stringResource(R.string.common_save),
            onDismiss = { folderToRename = null },
            onConfirm = { newName ->
                folderToRename = null
                onRenameFolder(folder.id, newName)
            }
        )
    }

    folderToDelete?.let { folder ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.home_delete_folder),
            message = stringResource(R.string.home_delete_folder_msg, folder.name),
            onDismiss = { folderToDelete = null },
            onConfirm = {
                folderToDelete = null
                onDeleteFolder(folder.id)
            }
        )
    }

    itemToRename?.let { item ->
        NameInputDialog(
            title = stringResource(R.string.home_rename_file),
            initialValue = item.name,
            confirmLabel = stringResource(R.string.common_save),
            onDismiss = { itemToRename = null },
            onConfirm = { newName ->
                itemToRename = null
                onRenameItem(item.id, newName)
            }
        )
    }

    itemToDelete?.let { item ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.home_delete_file),
            message = stringResource(R.string.home_delete_file_msg, item.name),
            onDismiss = { itemToDelete = null },
            onConfirm = {
                itemToDelete = null
                onDeleteItem(item.id)
            }
        )
    }

    if (confirmBulkDelete) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.home_delete_selected_title, uiState.selectedItemIds.size),
            message = stringResource(R.string.home_delete_selected_msg, uiState.selectedItemIds.size),
            onDismiss = { confirmBulkDelete = false },
            onConfirm = {
                confirmBulkDelete = false
                onDeleteSelectedItems()
            }
        )
    }

    folderToMove?.let { moving ->
        val blockedIds = remember(moving.id, uiState.allFolders) {
            VaultOrganizer.collectSubtreeFolderIds(uiState.allFolders, moving.id)
        }
        val validTree = remember(uiState.folderTree, blockedIds) {
            uiState.folderTree.filterNot { it.folder.id in blockedIds }
        }
        MoveDestinationDialog(
            itemCount = 1,
            titleOverride = stringResource(R.string.home_move_folder_title, moving.name),
            folderTree = validTree,
            onDismiss = { folderToMove = null },
            onSelectDestination = { destId ->
                folderToMove = null
                onMoveFolder(moving.id, destId)
            }
        )
    }

    if (confirmBatchExport) {
        val selectedItems = uiState.visibleItems.filter { it.id in uiState.selectedItemIds }
        val totalBytes = selectedItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        AlertDialog(
            onDismissRequest = { confirmBatchExport = false },
            containerColor = VaultColors.SurfaceElevated,
            title = {
                HardenDialogWindow()
                Text(stringResource(R.string.home_export_batch_title, selectedItems.size), color = VaultColors.TextPrimary)
            },
            text = {
                Text(stringResource(R.string.home_export_batch_msg, formatFileSize(totalBytes)), color = VaultColors.TextSecondary)
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBatchExport = false
                    onExportSelectedItems()
                }) {
                    Text(stringResource(R.string.common_continue), color = VaultColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchExport = false }) {
                    Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
                }
            }
        )
    }

    itemToInfo?.let { infoItem ->
        FileInfoDialog(
            item = infoItem,
            folderPath = getFolderPathForItem(infoItem),
            onDismiss = { itemToInfo = null }
        )
    }

    if (showFailedLogDialog) {
        FailedUnlockLogDialog(
            events = uiState.failedUnlockLog,
            onClear = {
                onClearFailedUnlockLog()
                showFailedLogDialog = false
            },
            onDismiss = {
                onDismissFailedUnlockBanner()
                showFailedLogDialog = false
            }
        )
    }

    moveTargetIds?.let { ids ->
        MoveDestinationDialog(
            itemCount = ids.size,
            folderTree = uiState.folderTree,
            onDismiss = { moveTargetIds = null },
            onSelectDestination = { destId ->
                moveTargetIds = null
                onMoveItems(ids, destId)
            }
        )
    }

    folderToExport?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderToExport = null },
            containerColor = VaultColors.SurfaceElevated,
            title = {
                HardenDialogWindow()
                Text(stringResource(R.string.home_export_folder_title), color = VaultColors.TextPrimary)
            },
            text = {
                Text(
                    text = stringResource(R.string.home_export_folder_msg, folder.name),
                    color = VaultColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    folderToExport = null
                    onExportFolder(folder)
                }) {
                    Text(stringResource(R.string.common_continue), color = VaultColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { folderToExport = null }) {
                    Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
                }
            }
        )
    }

    itemToExport?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToExport = null },
            containerColor = VaultColors.SurfaceElevated,
            title = {
                HardenDialogWindow()
                Text(stringResource(R.string.home_export_file_title), color = VaultColors.TextPrimary)
            },
            text = {
                Text(
                    text = stringResource(R.string.home_export_file_msg, item.name),
                    color = VaultColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    itemToExport = null
                    onExportItem(item)
                }) {
                    Text(stringResource(R.string.common_continue), color = VaultColors.Primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToExport = null }) {
                    Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
                }
            }
        )
    }

    uiState.pendingSourceDelete?.let { candidate ->
        AlertDialog(
            onDismissRequest = onDismissDeleteOriginals,
            containerColor = VaultColors.SurfaceElevated,
            title = {
                HardenDialogWindow()
                Text(stringResource(R.string.delete_originals_title), color = VaultColors.TextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.delete_originals_msg, candidate.fileUris.size),
                        color = VaultColors.TextPrimary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (candidate.foldersParentFirst.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.delete_originals_folders_note),
                            color = VaultColors.TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (candidate.failedCount > 0) {
                        Text(
                            text = stringResource(R.string.delete_originals_failed_note, candidate.failedCount),
                            color = VaultColors.Danger,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onConfirmDeleteOriginals) {
                    Text(stringResource(R.string.delete_originals_confirm), color = VaultColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDeleteOriginals) {
                    Text(stringResource(R.string.delete_originals_keep), color = VaultColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun VaultThumbnailBox(
    item: VaultItem,
    showThumbnails: Boolean,
    onLoadThumbnail: suspend (VaultItem) -> Bitmap?,
    modifier: Modifier = Modifier,
    iconSizeDp: Int = 24
) {
    val (icon, badgeColor) = itemIconAndColor(item)
    val supportsThumb = showThumbnails &&
        (item.mediaType == VaultMediaType.IMAGE ||
            item.mediaType == VaultMediaType.VIDEO ||
            DocumentParser.supportsPreview(item))
    var thumbBitmap by remember(item.id, supportsThumb) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.id, supportsThumb) {
        if (supportsThumb) {
            thumbBitmap = onLoadThumbnail(item)
        } else {
            thumbBitmap = null
        }
    }

    Box(
        modifier = modifier.background(badgeColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumbBitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.mediaType == VaultMediaType.VIDEO) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(iconSizeDp.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactGridItemCard(
    item: VaultItem,
    showThumbnails: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onLoadThumbnail: suspend (VaultItem) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(VaultColors.Surface)
            .border(
                width = if (isSelected) 2.dp else 0.5.dp,
                color = if (isSelected) VaultColors.Primary else VaultColors.Border,
                shape = RoundedCornerShape(10.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        VaultThumbnailBox(
            item = item,
            showThumbnails = showThumbnails,
            onLoadThumbnail = onLoadThumbnail,
            iconSizeDp = 28,
            modifier = Modifier.fillMaxSize()
        )
        if (item.isFavorite && !isSelectionMode) {
            Icon(
                imageVector = Icons.Outlined.Star,
                contentDescription = null,
                tint = Color(0xFFFBBF24),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(16.dp)
            )
        }
        item.durationMs?.takeIf { it > 0L }?.let { dur ->
            Text(
                text = formatDuration(dur),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) VaultColors.Primary else Color.Black.copy(alpha = 0.55f))
                    .border(1.dp, if (isSelected) VaultColors.Primary else Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(Icons.Outlined.Check, null, tint = VaultColors.OnPrimary, modifier = Modifier.size(12.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    item: VaultItem,
    relativePath: String?,
    showThumbnails: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isCurrentlyPlaying: Boolean,
    onLoadThumbnail: suspend (VaultItem) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val (icon, badgeColor) = itemIconAndColor(item)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(VaultColors.Surface)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = when {
                    isSelected -> VaultColors.Primary
                    isCurrentlyPlaying -> badgeColor.copy(alpha = 0.65f)
                    else -> VaultColors.Border
                },
                shape = RoundedCornerShape(14.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.35f)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
        ) {
            VaultThumbnailBox(
                item = item,
                showThumbnails = showThumbnails,
                onLoadThumbnail = onLoadThumbnail,
                iconSizeDp = 34,
                modifier = Modifier.fillMaxSize()
            )
            if (item.isFavorite && !isSelectionMode) {
                Icon(
                    imageVector = Icons.Outlined.Star,
                    contentDescription = null,
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(18.dp)
                )
            }
            item.durationMs?.takeIf { it > 0L }?.let { dur ->
                Text(
                    text = formatDuration(dur),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) VaultColors.Primary else Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, if (isSelected) VaultColors.Primary else Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(Icons.Outlined.Check, null, tint = VaultColors.OnPrimary, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = VaultColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = if (!relativePath.isNullOrBlank()) {
                    "$relativePath • ${formatFileSize(item.sizeBytes)}"
                } else {
                    formatFileSize(item.sizeBytes)
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.home_file_actions),
                            tint = VaultColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    FileActionsMenu(
                        expanded = menuExpanded,
                        openIcon = icon,
                        badgeColor = badgeColor,
                        isFavorite = item.isFavorite,
                        onDismiss = { menuExpanded = false },
                        onOpen = onClick,
                        onSelect = onSelect,
                        onToggleFavorite = onToggleFavorite,
                        onMove = onMove,
                        onExport = onExport,
                        onRename = onRename,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRowCard(
    item: VaultItem,
    relativePath: String?,
    showThumbnails: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isCurrentlyPlaying: Boolean,
    onLoadThumbnail: suspend (VaultItem) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val (icon, badgeColor) = itemIconAndColor(item)
    val metaParts = buildList {
        if (!relativePath.isNullOrBlank()) add(relativePath)
        add(formatFileSize(item.sizeBytes))
        item.durationMs?.takeIf { it > 0L }?.let { add(formatDuration(it)) }
        if (isCurrentlyPlaying) add(stringResource(R.string.status_playing))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) VaultColors.PrimaryDark.copy(alpha = 0.4f) else VaultColors.Surface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = when {
                    isSelected -> VaultColors.Primary
                    isCurrentlyPlaying -> badgeColor.copy(alpha = 0.6f)
                    else -> VaultColors.Border
                },
                shape = RoundedCornerShape(14.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) VaultColors.Primary else Color.Transparent)
                    .border(1.5.dp, if (isSelected) VaultColors.Primary else VaultColors.TextSecondary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(Icons.Outlined.Check, null, tint = VaultColors.OnPrimary, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        }
        VaultThumbnailBox(
            item = item,
            showThumbnails = showThumbnails,
            onLoadThumbnail = onLoadThumbnail,
            iconSizeDp = 24,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(12.dp))
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = VaultColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isFavorite) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = metaParts.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = if (isCurrentlyPlaying) badgeColor else VaultColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!isSelectionMode && (item.mediaType == VaultMediaType.VIDEO || item.mediaType == VaultMediaType.AUDIO)) {
            Icon(
                imageVector = Icons.Outlined.PlayArrow,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(20.dp)
            )
        }
        if (!isSelectionMode) {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Outlined.MoreVert, stringResource(R.string.home_file_actions), tint = VaultColors.TextSecondary)
                }
                FileActionsMenu(
                    expanded = menuExpanded,
                    openIcon = icon,
                    badgeColor = badgeColor,
                    isFavorite = item.isFavorite,
                    onDismiss = { menuExpanded = false },
                    onOpen = onClick,
                    onSelect = onSelect,
                    onToggleFavorite = onToggleFavorite,
                    onMove = onMove,
                    onExport = onExport,
                    onRename = onRename,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun FileActionsMenu(
    expanded: Boolean,
    openIcon: ImageVector,
    badgeColor: Color,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_open), color = VaultColors.TextPrimary) },
            leadingIcon = { Icon(openIcon, null, tint = badgeColor) },
            onClick = {
                onDismiss()
                onOpen()
            }
        )
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(if (isFavorite) R.string.fav_remove else R.string.fav_add),
                    color = VaultColors.TextPrimary
                )
            },
            leadingIcon = {
                Icon(
                    if (isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                    null,
                    tint = if (isFavorite) Color(0xFFFBBF24) else VaultColors.TextPrimary
                )
            },
            onClick = {
                onDismiss()
                onToggleFavorite()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_select), color = VaultColors.TextPrimary) },
            leadingIcon = { Icon(Icons.Outlined.CheckBoxOutlineBlank, null, tint = VaultColors.TextPrimary) },
            onClick = {
                onDismiss()
                onSelect()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_move_to), color = VaultColors.TextPrimary) },
            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null, tint = VaultColors.Primary) },
            onClick = {
                onDismiss()
                onMove()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_export_plaintext), color = VaultColors.TextPrimary) },
            leadingIcon = { Icon(Icons.Outlined.Download, null, tint = VaultColors.Primary) },
            onClick = {
                onDismiss()
                onExport()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_rename), color = VaultColors.TextPrimary) },
            leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = VaultColors.TextPrimary) },
            onClick = {
                onDismiss()
                onRename()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.common_delete), color = VaultColors.Danger) },
            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = VaultColors.Danger) },
            onClick = {
                onDismiss()
                onDelete()
            }
        )
    }
}

@Composable
private fun DockActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = VaultColors.TextPrimary, maxLines = 1)
    }
}

@Composable
private fun MoveDestinationDialog(
    itemCount: Int,
    folderTree: List<FolderTreeNode>,
    onDismiss: () -> Unit,
    onSelectDestination: (String?) -> Unit,
    titleOverride: String? = null
) {
    var query by remember { mutableStateOf("") }
    val normalized = query.trim().lowercase()
    val filteredTree = remember(folderTree, normalized) {
        if (normalized.isEmpty()) folderTree
        else folderTree.filter { it.fullPath.lowercase().contains(normalized) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultColors.SurfaceElevated,
        title = {
            HardenDialogWindow()
            Text(
                text = titleOverride ?: if (itemCount == 1) stringResource(R.string.home_move_title_one)
                else stringResource(R.string.home_move_title_many, itemCount),
                color = VaultColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (folderTree.size > 6) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.home_search_hint)) },
                        singleLine = true,
                        colors = vaultTextFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (normalized.isEmpty()) {
                        item(key = "dest_root") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(VaultColors.Surface)
                                    .clickable { onSelectDestination(null) }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Home, null, tint = VaultColors.Primary, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(stringResource(R.string.home_home_root), color = VaultColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    items(filteredTree, key = { it.folder.id }) { node ->
                        val indentDp = if (normalized.isEmpty()) (node.depth.coerceAtMost(5) * 14).dp else 0.dp
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = indentDp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VaultColors.Surface)
                                .clickable { onSelectDestination(node.folder.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Folder, null, tint = VaultColors.FolderAccent, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = node.folder.name,
                                    color = VaultColors.TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (node.depth > 0) {
                                    Text(
                                        text = node.fullPath,
                                        color = VaultColors.TextSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun VaultHeroCard(
    storageBytes: Long,
    folderCount: Int,
    itemCount: Int,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onImportFolder: () -> Unit,
    onImportFiles: () -> Unit,
    onCreateFolder: () -> Unit
) {
    val canCollapse = itemCount > 0
    if (canCollapse && collapsed) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(VaultColors.HeroGradient)
                .border(1.dp, VaultColors.Primary.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                .clickable(onClick = onToggleCollapse)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${formatFileSize(storageBytes)} • $itemCount • AES-256",
                style = MaterialTheme.typography.labelMedium,
                color = VaultColors.TextPrimary
            )
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = stringResource(R.string.home_hero_expand),
                tint = VaultColors.Primary,
                modifier = Modifier.size(18.dp)
            )
        }
        return
    }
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
                    text = stringResource(R.string.settings_storage_meta, folderCount, itemCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                if (canCollapse) {
                    IconButton(onClick = onToggleCollapse, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.ExpandLess,
                            contentDescription = stringResource(R.string.home_hero_collapse),
                            tint = VaultColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickActionButton(
                icon = Icons.Outlined.DriveFolderUpload,
                label = stringResource(R.string.home_quick_folder),
                onClick = onImportFolder,
                modifier = Modifier.weight(1f)
            )
            QuickActionButton(
                icon = Icons.Outlined.UploadFile,
                label = stringResource(R.string.home_quick_file),
                onClick = onImportFiles,
                modifier = Modifier.weight(1f)
            )
            QuickActionButton(
                icon = Icons.Outlined.CreateNewFolder,
                label = stringResource(R.string.home_quick_new),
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
        Icon(icon, null, tint = VaultColors.Primary, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = VaultColors.TextPrimary, maxLines = 1)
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
            Icon(Icons.Outlined.ChevronRight, null, tint = VaultColors.TextSecondary, modifier = Modifier.size(16.dp))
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
                        text = if (count > 0) "${filter.localizedLabel()} ($count)" else filter.localizedLabel(),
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
    totalSizeBytes: Long,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val subtitle = if (totalSizeBytes > 0L) {
        "${stringResource(R.string.home_items_count, entryCount)} • ${formatFileSize(totalSizeBytes)}"
    } else {
        stringResource(R.string.home_items_count, entryCount)
    }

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
            Icon(Icons.Outlined.Folder, null, tint = VaultColors.FolderAccent, modifier = Modifier.size(21.dp))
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
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Outlined.MoreVert, stringResource(R.string.home_folder_actions), tint = VaultColors.TextSecondary, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = VaultColors.SurfaceElevated
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_move_folder), color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null, tint = VaultColors.Primary) },
                    onClick = {
                        menuExpanded = false
                        onMove()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.common_export_folder_plaintext), color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Outlined.Download, null, tint = VaultColors.Primary) },
                    onClick = {
                        menuExpanded = false
                        onExport()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.common_rename), color = VaultColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = VaultColors.TextPrimary) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.common_delete), color = VaultColors.Danger) },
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
        val context = LocalContext.current
        val header = buildString {
            append(progress.kind.localizedTitle(context))
            if (progress.totalFiles > 0) append(": ${progress.processedFiles}/${progress.totalFiles}")
            if (progress.extraLabel.isNotEmpty()) append(" (${progress.extraLabel})")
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
                Text(stringResource(R.string.common_cancel), color = VaultColors.Danger, style = MaterialTheme.typography.labelMedium)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        val fraction = when {
            progress.totalBytes > 0L -> (progress.bytesTransferred.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
            progress.totalFiles > 0 -> (progress.processedFiles.toFloat() / progress.totalFiles.toFloat()).coerceIn(0f, 1f)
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
            Icon(Icons.Outlined.FolderOpen, null, tint = VaultColors.Primary, modifier = Modifier.size(34.dp))
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(if (isFiltered) R.string.doc_no_results else R.string.home_empty_title),
            style = MaterialTheme.typography.titleLarge,
            color = VaultColors.TextPrimary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(if (isFiltered) R.string.home_empty_filtered else R.string.home_empty_subtitle),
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
                    Text(stringResource(R.string.home_empty_import_folder), color = VaultColors.Primary)
                }
                TextButton(onClick = onImportFiles) {
                    Icon(Icons.Outlined.UploadFile, null, tint = VaultColors.Primary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.home_empty_import_files), color = VaultColors.Primary)
                }
            }
            TextButton(onClick = onCreateFolder) {
                Icon(Icons.Outlined.CreateNewFolder, null, tint = VaultColors.TextSecondary)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.home_empty_new_folder), color = VaultColors.TextSecondary)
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
            Icon(icon, null, tint = VaultColors.Primary, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = VaultColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VaultColors.TextSecondary)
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
        title = {
            HardenDialogWindow()
            Text(title, color = VaultColors.TextPrimary)
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.common_name)) },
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
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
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
        title = {
            HardenDialogWindow()
            Text(title, color = VaultColors.TextPrimary)
        },
        text = { Text(message, color = VaultColors.TextSecondary) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.common_delete), color = VaultColors.Danger)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel), color = VaultColors.TextSecondary)
            }
        }
    )
}

private fun itemIconAndColor(item: VaultItem): Pair<ImageVector, Color> = when (DocumentParser.detectKind(item)) {
    DocumentKind.PDF -> Icons.AutoMirrored.Outlined.InsertDriveFile to Color(0xFFEF4444)
    DocumentKind.DOCX -> Icons.AutoMirrored.Outlined.InsertDriveFile to Color(0xFF3B82F6)
    DocumentKind.XLSX -> Icons.AutoMirrored.Outlined.InsertDriveFile to Color(0xFF22C55E)
    DocumentKind.TEXT -> Icons.AutoMirrored.Outlined.InsertDriveFile to Color(0xFF14B8A6)
    DocumentKind.UNSUPPORTED -> mediaIconAndColor(item.mediaType)
}

private fun mediaIconAndColor(type: VaultMediaType): Pair<ImageVector, Color> = when (type) {
    VaultMediaType.VIDEO -> Icons.Outlined.VideoFile to VaultColors.VideoBadge
    VaultMediaType.AUDIO -> Icons.Outlined.AudioFile to VaultColors.AudioBadge
    VaultMediaType.IMAGE -> Icons.Outlined.Image to VaultColors.ImageBadge
    VaultMediaType.DOCUMENT, VaultMediaType.OTHER -> Icons.AutoMirrored.Outlined.InsertDriveFile to VaultColors.FileBadge
}
