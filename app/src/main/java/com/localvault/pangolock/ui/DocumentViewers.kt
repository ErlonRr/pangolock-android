package com.localvault.pangolock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.localvault.pangolock.R
import com.localvault.pangolock.data.DocumentParser
import com.localvault.pangolock.data.ParsedDocument
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.WordBlock
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Fully internal, RAM-only read-only viewer for TXT/code, DOCX, and XLSX vault files.
 * Zero third-party libraries and zero plaintext written to disk.
 */
@Composable
fun DocumentViewerDialog(
    item: VaultItem,
    document: ParsedDocument,
    initialScrollIndex: Int = 0,
    initialSheetIndex: Int = 0,
    fastScrollOnLeft: Boolean = false,
    readingKeepScreenSeconds: Int = 0,
    folderPath: String = "Home",
    onPositionChanged: (Int, Int) -> Unit = { _, _ -> },
    onToggleFavorite: () -> Unit = {},
    onDelete: () -> Unit = {},
    onEditNote: (() -> Unit)? = null,
    onClose: () -> Unit
) {
    var fontSizeSp by remember(item.id) { mutableFloatStateOf(15f) }
    var searchVisible by remember(item.id) { mutableStateOf(false) }
    var searchQuery by remember(item.id) { mutableStateOf("") }
    var sepiaMode by remember { mutableStateOf(false) }
    var chromeVisible by remember(item.id) { mutableStateOf(true) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var matchCursor by remember(searchQuery, item.id) { mutableIntStateOf(0) }
    var jumpTick by remember { mutableIntStateOf(0) }

    val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase() }
    val supportsFontControls = document is ParsedDocument.TextDoc || document is ParsedDocument.WordDoc
    val pageBg = if (sepiaMode && supportsFontControls) Color(0xFFF3E8D2) else VaultColors.Background
    val bodyTextColor = if (sepiaMode && supportsFontControls) Color(0xFF3B2F20) else VaultColors.TextPrimary
    val highlightBg = if (sepiaMode && supportsFontControls) Color(0x66D97706) else VaultColors.Primary.copy(alpha = 0.36f)
    val activeHighlightBg = if (sepiaMode && supportsFontControls) Color(0xFFD97706) else VaultColors.Primary

    val matchIndices = remember(document, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            emptyList()
        } else {
            when (document) {
                is ParsedDocument.TextDoc -> document.lines.mapIndexedNotNull { idx, line ->
                    if (line.lowercase().contains(normalizedQuery)) idx else null
                }
                is ParsedDocument.WordDoc -> document.blocks.mapIndexedNotNull { idx, block ->
                    val hit = when (block) {
                        is WordBlock.Paragraph -> block.text.lowercase().contains(normalizedQuery)
                        is WordBlock.Table -> block.rows.any { row -> row.any { it.lowercase().contains(normalizedQuery) } }
                    }
                    if (hit) idx else null
                }
                is ParsedDocument.SpreadsheetDoc -> emptyList()
            }
        }
    }

    val subtitle = when (document) {
        is ParsedDocument.TextDoc -> stringResource(R.string.doc_sub_text, document.extensionLabel, document.lines.size)
        is ParsedDocument.WordDoc -> stringResource(R.string.doc_sub_word, document.blocks.size)
        is ParsedDocument.SpreadsheetDoc -> {
            val count = document.sheets.size
            if (count == 1) stringResource(R.string.doc_sub_sheet_one)
            else stringResource(R.string.doc_sub_sheet_many, count)
        }
    }

    InactivityKeepScreenOn(
        timeoutSeconds = readingKeepScreenSeconds,
        interactionTick = interactionTick
    )

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        HardenDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(pageBg)
        ) {
            AnimatedVisibility(visible = chromeVisible || searchVisible) {
            Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VaultColors.Surface)
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.player_close_doc),
                        tint = VaultColors.TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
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
                IconButton(
                    onClick = {
                        interactionTick += 1
                        searchVisible = !searchVisible
                        if (!searchVisible) searchQuery = ""
                    }
                ) {
                    Icon(
                        imageVector = if (searchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = stringResource(R.string.doc_search_cd),
                        tint = if (searchVisible) VaultColors.Primary else VaultColors.TextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                if (supportsFontControls) {
                    Box {
                        Text(
                            text = "Aa",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sepiaMode) VaultColors.Primary else VaultColors.TextPrimary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    interactionTick += 1
                                    showStyleMenu = true
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                        DropdownMenu(
                            expanded = showStyleMenu,
                            onDismissRequest = { showStyleMenu = false },
                            containerColor = VaultColors.SurfaceElevated
                        ) {
                            Text(
                                text = stringResource(R.string.doc_text_style),
                                style = MaterialTheme.typography.labelSmall,
                                color = VaultColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "A−",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (fontSizeSp > 12f) VaultColors.TextPrimary else VaultColors.TextSecondary.copy(alpha = 0.4f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(VaultColors.Surface)
                                        .clickable(enabled = fontSizeSp > 12f) {
                                            interactionTick += 1
                                            fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(12f)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                                Text(
                                    text = "${fontSizeSp.toInt()}sp",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = VaultColors.TextSecondary
                                )
                                Text(
                                    text = "A+",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (fontSizeSp < 24f) VaultColors.TextPrimary else VaultColors.TextSecondary.copy(alpha = 0.4f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(VaultColors.Surface)
                                        .clickable(enabled = fontSizeSp < 24f) {
                                            interactionTick += 1
                                            fontSizeSp = (fontSizeSp + 2f).coerceAtMost(24f)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.doc_sepia_mode), color = VaultColors.TextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Palette,
                                        contentDescription = null,
                                        tint = if (sepiaMode) VaultColors.Primary else VaultColors.TextSecondary
                                    )
                                },
                                onClick = {
                                    interactionTick += 1
                                    sepiaMode = !sepiaMode
                                    showStyleMenu = false
                                }
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = {
                        interactionTick += 1
                        showOverflowMenu = true
                    }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = null,
                            tint = VaultColors.TextPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = VaultColors.SurfaceElevated
                    ) {
                        if (onEditNote != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.note_edit_menu), color = VaultColors.TextPrimary) },
                                leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = VaultColors.Primary) },
                                onClick = {
                                    showOverflowMenu = false
                                    onEditNote()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(if (item.isFavorite) R.string.fav_remove else R.string.fav_add),
                                    color = VaultColors.TextPrimary
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (item.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                    contentDescription = null,
                                    tint = if (item.isFavorite) Color(0xFFFBBF24) else VaultColors.TextSecondary
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                onToggleFavorite()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.info_dialog_title), color = VaultColors.TextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Info, null, tint = VaultColors.TextSecondary) },
                            onClick = {
                                showOverflowMenu = false
                                showInfoDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.common_delete), color = VaultColors.Danger) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = VaultColors.Danger) },
                            onClick = {
                                showOverflowMenu = false
                                showDeleteDialog = true
                            }
                        )
                    }
                }
            }

            if (searchVisible) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VaultColors.Surface)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            interactionTick += 1
                        },
                        placeholder = { Text(stringResource(R.string.doc_search_hint), color = VaultColors.TextSecondary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VaultColors.Primary,
                            unfocusedBorderColor = VaultColors.Border,
                            focusedTextColor = VaultColors.TextPrimary,
                            unfocusedTextColor = VaultColors.TextPrimary,
                            cursorColor = VaultColors.Primary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    if (supportsFontControls && normalizedQuery.isNotEmpty()) {
                        Text(
                            text = if (matchIndices.isEmpty()) "0/0" else "${(matchCursor % matchIndices.size) + 1}/${matchIndices.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = VaultColors.TextSecondary
                        )
                        IconButton(
                            enabled = matchIndices.isNotEmpty(),
                            onClick = {
                                if (matchIndices.isNotEmpty()) {
                                    matchCursor = (matchCursor - 1 + matchIndices.size) % matchIndices.size
                                    jumpTick += 1
                                    interactionTick += 1
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowUp, null, tint = VaultColors.TextPrimary)
                        }
                        IconButton(
                            enabled = matchIndices.isNotEmpty(),
                            onClick = {
                                if (matchIndices.isNotEmpty()) {
                                    matchCursor = (matchCursor + 1) % matchIndices.size
                                    jumpTick += 1
                                    interactionTick += 1
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = VaultColors.TextPrimary)
                        }
                    }
                }
            }

            HorizontalDivider(color = VaultColors.Border)
            }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(item.id) {
                        detectTapGestures(
                            onTap = {
                                chromeVisible = !chromeVisible
                                if (chromeVisible) interactionTick += 1
                            }
                        )
                    }
            ) {
            when (document) {
                is ParsedDocument.TextDoc -> {
                    val activeLineIdx = matchIndices.getOrNull(
                        if (matchIndices.isEmpty()) 0 else matchCursor % matchIndices.size
                    )
                    TextDocumentBody(
                        doc = document,
                        fontSizeSp = fontSizeSp,
                        query = normalizedQuery,
                        activeMatchIndex = activeLineIdx,
                        jumpTick = jumpTick,
                        initialScrollIndex = initialScrollIndex,
                        fastScrollOnLeft = fastScrollOnLeft,
                        textColor = bodyTextColor,
                        highlightBg = highlightBg,
                        activeHighlightBg = activeHighlightBg,
                        onScrollChanged = { idx ->
                            interactionTick += 1
                            onPositionChanged(idx, 0)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                is ParsedDocument.WordDoc -> {
                    val activeBlockIdx = matchIndices.getOrNull(
                        if (matchIndices.isEmpty()) 0 else matchCursor % matchIndices.size
                    )
                    WordDocumentBody(
                        doc = document,
                        fontSizeSp = fontSizeSp,
                        query = normalizedQuery,
                        activeMatchIndex = activeBlockIdx,
                        jumpTick = jumpTick,
                        initialScrollIndex = initialScrollIndex,
                        fastScrollOnLeft = fastScrollOnLeft,
                        textColor = bodyTextColor,
                        highlightBg = highlightBg,
                        activeHighlightBg = activeHighlightBg,
                        sepiaMode = sepiaMode,
                        onScrollChanged = { idx ->
                            interactionTick += 1
                            onPositionChanged(idx, 0)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                is ParsedDocument.SpreadsheetDoc -> SpreadsheetDocumentBody(
                    doc = document,
                    query = normalizedQuery,
                    initialScrollIndex = initialScrollIndex,
                    initialSheetIndex = initialSheetIndex,
                    fastScrollOnLeft = fastScrollOnLeft,
                    onPositionChanged = { scrollIdx, sheetIdx ->
                        interactionTick += 1
                        onPositionChanged(scrollIdx, sheetIdx)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            }
        }
    }

    if (showInfoDialog) {
        FileInfoDialog(
            item = item,
            folderPath = folderPath,
            resolution = subtitle,
            onDismiss = { showInfoDialog = false }
        )
    }
    if (showDeleteDialog) {
        ConfirmViewerDeleteDialog(
            itemName = item.name,
            onDismiss = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            }
        )
    }
}

private fun highlightQuery(
    text: String,
    query: String,
    baseHighlight: Color,
    isActiveMatch: Boolean,
    activeHighlight: Color
): AnnotatedString {
    if (query.isEmpty() || text.isEmpty()) return AnnotatedString(text)
    val lower = text.lowercase()
    val first = lower.indexOf(query)
    if (first < 0) return AnnotatedString(text)
    return buildAnnotatedString {
        var cursor = 0
        var idx = first
        while (idx >= 0) {
            if (idx > cursor) append(text.substring(cursor, idx))
            withStyle(
                SpanStyle(
                    background = if (isActiveMatch) activeHighlight else baseHighlight,
                    color = if (isActiveMatch) VaultColors.OnPrimary else Color.Unspecified,
                    fontWeight = if (isActiveMatch) FontWeight.SemiBold else null
                )
            ) {
                append(text.substring(idx, idx + query.length))
            }
            cursor = idx + query.length
            idx = lower.indexOf(query, cursor)
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}

@Composable
private fun TruncationBanner(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = VaultColors.Primary,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(VaultColors.PrimaryDark.copy(alpha = 0.65f))
            .border(1.dp, VaultColors.Primary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun TextDocumentBody(
    doc: ParsedDocument.TextDoc,
    fontSizeSp: Float,
    query: String,
    activeMatchIndex: Int?,
    jumpTick: Int,
    initialScrollIndex: Int,
    fastScrollOnLeft: Boolean,
    textColor: Color,
    highlightBg: Color,
    activeHighlightBg: Color,
    onScrollChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val fontFamily = if (doc.isMonospace) FontFamily.Monospace else FontFamily.SansSerif
    val prefixItems = if (doc.truncated) 1 else 0

    LaunchedEffect(doc) {
        if (initialScrollIndex > 0 && doc.lines.isNotEmpty()) {
            listState.scrollToItem(initialScrollIndex.coerceIn(0, doc.lines.lastIndex))
        }
    }

    LaunchedEffect(activeMatchIndex, jumpTick) {
        if (activeMatchIndex != null && query.isNotEmpty()) {
            listState.scrollToItem((activeMatchIndex + prefixItems).coerceAtLeast(0))
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { onScrollChanged(it) }
    }

    Box(modifier = modifier.fillMaxWidth().navigationBarsPadding()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (doc.truncated) {
                item(key = "truncated") {
                    TruncationBanner(stringResource(R.string.doc_truncated_text))
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
            if (doc.lines.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.doc_empty_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else {
                itemsIndexed(doc.lines) { idx, line ->
                    val annotated = remember(line, query, activeMatchIndex == idx, highlightBg, activeHighlightBg) {
                        highlightQuery(
                            text = line.ifEmpty { " " },
                            query = query,
                            baseHighlight = highlightBg,
                            isActiveMatch = activeMatchIndex == idx,
                            activeHighlight = activeHighlightBg
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.42f).sp,
                        fontFamily = fontFamily,
                        color = textColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        VaultFastScroller(
            listState = listState,
            totalItemCount = doc.lines.size + prefixItems,
            onLeft = fastScrollOnLeft,
            minItemsToShow = 25,
            contextLabelProvider = { idx -> "#${(idx + 1).coerceAtMost(doc.lines.size.coerceAtLeast(1))}" }
        )
    }
}

@Composable
private fun WordDocumentBody(
    doc: ParsedDocument.WordDoc,
    fontSizeSp: Float,
    query: String,
    activeMatchIndex: Int?,
    jumpTick: Int,
    initialScrollIndex: Int,
    fastScrollOnLeft: Boolean,
    textColor: Color,
    highlightBg: Color,
    activeHighlightBg: Color,
    sepiaMode: Boolean,
    onScrollChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val prefixItems = if (doc.truncated) 1 else 0

    LaunchedEffect(doc) {
        if (initialScrollIndex > 0 && doc.blocks.isNotEmpty()) {
            listState.scrollToItem(initialScrollIndex.coerceIn(0, doc.blocks.lastIndex))
        }
    }

    LaunchedEffect(activeMatchIndex, jumpTick) {
        if (activeMatchIndex != null && query.isNotEmpty()) {
            listState.scrollToItem((activeMatchIndex + prefixItems).coerceAtLeast(0))
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { onScrollChanged(it) }
    }

    Box(modifier = modifier.fillMaxWidth().navigationBarsPadding()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (doc.truncated) {
                item(key = "truncated") {
                    TruncationBanner(stringResource(R.string.doc_truncated_word))
                }
            }
            if (doc.blocks.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.doc_empty_word),
                        style = MaterialTheme.typography.bodyMedium,
                        color = VaultColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else {
                itemsIndexed(doc.blocks) { idx, block ->
                    when (block) {
                        is WordBlock.Paragraph -> {
                            val size = when (block.headingLevel) {
                                1 -> (fontSizeSp + 7f).sp
                                2 -> (fontSizeSp + 4f).sp
                                3 -> (fontSizeSp + 2f).sp
                                else -> fontSizeSp.sp
                            }
                            val weight = when {
                                block.headingLevel > 0 || block.isBold -> FontWeight.SemiBold
                                else -> FontWeight.Normal
                            }
                            val prefix = if (block.isBullet) "• " else ""
                            val annotated = remember(block.text, prefix, query, activeMatchIndex == idx, highlightBg, activeHighlightBg) {
                                highlightQuery(
                                    text = prefix + block.text,
                                    query = query,
                                    baseHighlight = highlightBg,
                                    isActiveMatch = activeMatchIndex == idx,
                                    activeHighlight = activeHighlightBg
                                )
                            }
                            Text(
                                text = annotated,
                                fontSize = size,
                                lineHeight = (size.value * 1.38f).sp,
                                fontWeight = weight,
                                color = if (block.headingLevel == 1) {
                                    if (sepiaMode) Color(0xFF7C3F00) else VaultColors.Primary
                                } else textColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (block.isBullet) 8.dp else 0.dp,
                                        top = if (block.headingLevel > 0) 6.dp else 0.dp
                                    )
                            )
                        }

                        is WordBlock.Table -> {
                            WordTableCard(rows = block.rows, fontSizeSp = (fontSizeSp - 1f).coerceAtLeast(12f))
                        }
                    }
                }
            }
        }
        VaultFastScroller(
            listState = listState,
            totalItemCount = doc.blocks.size + prefixItems,
            onLeft = fastScrollOnLeft,
            minItemsToShow = 20,
            contextLabelProvider = { idx -> "#${(idx + 1).coerceAtMost(doc.blocks.size.coerceAtLeast(1))}" }
        )
    }
}

@Composable
private fun WordTableCard(
    rows: List<List<String>>,
    fontSizeSp: Float
) {
    val colCount = rows.maxOfOrNull { it.size } ?: 0
    if (colCount == 0) return
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(VaultColors.Surface)
            .border(1.dp, VaultColors.Border, RoundedCornerShape(10.dp))
            .horizontalScroll(scrollState)
    ) {
        Column {
            rows.forEachIndexed { rowIdx, row ->
                Row(
                    modifier = Modifier.background(
                        if (rowIdx == 0) VaultColors.SurfaceElevated
                        else if (rowIdx % 2 == 0) VaultColors.Surface
                        else VaultColors.Background.copy(alpha = 0.35f)
                    )
                ) {
                    for (c in 0 until colCount) {
                        Text(
                            text = row.getOrNull(c).orEmpty(),
                            fontSize = fontSizeSp.sp,
                            fontWeight = if (rowIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = VaultColors.TextPrimary,
                            modifier = Modifier
                                .width(140.dp)
                                .border(0.5.dp, VaultColors.Border.copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpreadsheetDocumentBody(
    doc: ParsedDocument.SpreadsheetDoc,
    query: String,
    initialScrollIndex: Int,
    initialSheetIndex: Int,
    fastScrollOnLeft: Boolean,
    onPositionChanged: (Int, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSheetIndex by remember(doc) {
        mutableIntStateOf(initialSheetIndex.coerceIn(0, (doc.sheets.size - 1).coerceAtLeast(0)))
    }
    val safeIndex = selectedSheetIndex.coerceIn(0, (doc.sheets.size - 1).coerceAtLeast(0))
    val sheet = doc.sheets.getOrNull(safeIndex)
    val horizontalScroll = rememberScrollState()
    val listState = rememberLazyListState()

    LaunchedEffect(doc, safeIndex) {
        if (safeIndex == initialSheetIndex && initialScrollIndex > 0 && (sheet?.rows?.isNotEmpty() == true)) {
            listState.scrollToItem(initialScrollIndex.coerceIn(0, sheet.rows.lastIndex))
        }
    }

    LaunchedEffect(listState, safeIndex) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { idx -> onPositionChanged(idx, safeIndex) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        if (doc.sheets.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VaultColors.Surface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                doc.sheets.forEachIndexed { index, s ->
                    val selected = index == safeIndex
                    Text(
                        text = s.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) VaultColors.OnPrimary else VaultColors.TextPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) VaultColors.Primary else VaultColors.SurfaceElevated)
                            .border(
                                width = 1.dp,
                                color = if (selected) VaultColors.Primary else VaultColors.Border,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                selectedSheetIndex = index
                                onPositionChanged(0, index)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            HorizontalDivider(color = VaultColors.Border)
        }

        if (sheet == null || sheet.columnCount == 0 || sheet.rows.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.doc_empty_sheet),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary
                )
            }
            return
        }

        val indexedRows = remember(sheet, query) {
            sheet.rows.mapIndexed { idx, row -> (idx + 1) to row }.let { all ->
                if (query.isEmpty()) all
                else all.filter { (_, row) -> row.any { it.lowercase().contains(query) } }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(VaultColors.Surface.copy(alpha = 0.7f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = sheet.name,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextPrimary,
                fontWeight = FontWeight.Medium
            )
            val meta = if (query.isEmpty()) {
                stringResource(R.string.doc_sheet_meta, sheet.rows.size, sheet.columnCount)
            } else {
                stringResource(R.string.doc_matches_rows, indexedRows.size, sheet.rows.size)
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = VaultColors.TextSecondary
            )
        }

        if (sheet.truncatedRows) {
            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                TruncationBanner(stringResource(R.string.doc_truncated_sheet))
            }
        }

        // Sticky column header row sharing horizontal scroll with the table body.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(VaultColors.SurfaceElevated)
                .horizontalScroll(horizontalScroll)
        ) {
            Text(
                text = "#",
                style = MaterialTheme.typography.labelMedium,
                color = VaultColors.TextSecondary,
                modifier = Modifier
                    .width(44.dp)
                    .border(0.5.dp, VaultColors.Border)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            )
            for (c in 0 until sheet.columnCount) {
                Text(
                    text = DocumentParser.columnLetter(c),
                    style = MaterialTheme.typography.labelMedium,
                    color = VaultColors.Primary,
                    modifier = Modifier
                        .width(120.dp)
                        .border(0.5.dp, VaultColors.Border)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(horizontalScroll)
            ) {
                itemsIndexed(indexedRows, key = { _, pair -> pair.first }) { visualIndex, (rowNum, row) ->
                    val bg = if (visualIndex % 2 == 0) VaultColors.Background else VaultColors.Surface.copy(alpha = 0.55f)
                    Row(modifier = Modifier.background(bg)) {
                        Text(
                            text = rowNum.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.TextSecondary,
                            modifier = Modifier
                                .width(44.dp)
                                .border(0.5.dp, VaultColors.Border.copy(alpha = 0.55f))
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        )
                        for (c in 0 until sheet.columnCount) {
                            Text(
                                text = row.getOrNull(c).orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = VaultColors.TextPrimary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .width(120.dp)
                                    .border(0.5.dp, VaultColors.Border.copy(alpha = 0.55f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
            VaultFastScroller(
                listState = listState,
                totalItemCount = indexedRows.size,
                onLeft = fastScrollOnLeft,
                minItemsToShow = 25,
                contextLabelProvider = { idx ->
                    val rNum = indexedRows.getOrNull(idx)?.first ?: (idx + 1)
                    "#$rNum"
                }
            )
        }
    }
}
