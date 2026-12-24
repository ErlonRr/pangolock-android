package com.localvault.encryptedfiles.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.localvault.encryptedfiles.R
import com.localvault.encryptedfiles.data.DocumentParser
import com.localvault.encryptedfiles.data.ParsedDocument
import com.localvault.encryptedfiles.data.VaultItem
import com.localvault.encryptedfiles.data.WordBlock

/**
 * 100% offline, RAM-only internal document viewer for TXT/code, DOCX, and XLSX files.
 * Zero third-party libraries, zero disk cache, and screenshot/recording protection enabled.
 */
@Composable
fun DocumentViewerDialog(
    item: VaultItem,
    document: ParsedDocument,
    onClose: () -> Unit
) {
    var fontSizeSp by remember(item.id) { mutableFloatStateOf(15f) }
    var searchVisible by remember(item.id) { mutableStateOf(false) }
    var searchQuery by remember(item.id) { mutableStateOf("") }
    val normalizedQuery = searchQuery.trim().lowercase()

    val supportsFontControls = document is ParsedDocument.TextDoc || document is ParsedDocument.WordDoc
    val subtitle = when (document) {
        is ParsedDocument.TextDoc -> stringResource(R.string.doc_sub_text, document.extensionLabel, document.lines.size)
        is ParsedDocument.WordDoc -> stringResource(R.string.doc_sub_word, document.blocks.size)
        is ParsedDocument.SpreadsheetDoc -> {
            val count = document.sheets.size
            if (count == 1) stringResource(R.string.doc_sub_sheet_one)
            else stringResource(R.string.doc_sub_sheet_many, count)
        }
    }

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
                .background(VaultColors.Background)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VaultColors.Surface)
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 10.dp),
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
                if (supportsFontControls) {
                    Text(
                        text = "A-",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (fontSizeSp > 12f) VaultColors.TextPrimary else VaultColors.TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = fontSizeSp > 12f) {
                                fontSizeSp = (fontSizeSp - 2f).coerceAtLeast(12f)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                    Text(
                        text = "A+",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (fontSizeSp < 24f) VaultColors.TextPrimary else VaultColors.TextSecondary.copy(alpha = 0.4f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = fontSizeSp < 24f) {
                                fontSizeSp = (fontSizeSp + 2f).coerceAtMost(24f)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                IconButton(onClick = {
                    searchVisible = !searchVisible
                    if (!searchVisible) searchQuery = ""
                }) {
                    Icon(
                        imageVector = if (searchVisible) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = stringResource(R.string.doc_search_cd),
                        tint = if (searchVisible) VaultColors.Primary else VaultColors.TextPrimary
                    )
                }
            }

            if (searchVisible) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.doc_search_hint), color = VaultColors.TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VaultColors.Primary,
                        unfocusedBorderColor = VaultColors.Border,
                        focusedTextColor = VaultColors.TextPrimary,
                        unfocusedTextColor = VaultColors.TextPrimary,
                        cursorColor = VaultColors.Primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VaultColors.Surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            HorizontalDivider(color = VaultColors.Border)

            when (document) {
                is ParsedDocument.TextDoc -> TextDocumentBody(
                    doc = document,
                    fontSizeSp = fontSizeSp,
                    query = normalizedQuery,
                    modifier = Modifier.weight(1f)
                )
                is ParsedDocument.WordDoc -> WordDocumentBody(
                    doc = document,
                    fontSizeSp = fontSizeSp,
                    query = normalizedQuery,
                    modifier = Modifier.weight(1f)
                )
                is ParsedDocument.SpreadsheetDoc -> SpreadsheetDocumentBody(
                    doc = document,
                    query = normalizedQuery,
                    modifier = Modifier.weight(1f)
                )
            }
        }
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
            .background(VaultColors.PrimaryDark.copy(alpha = 0.45f))
            .border(1.dp, VaultColors.Primary.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun TextDocumentBody(
    doc: ParsedDocument.TextDoc,
    fontSizeSp: Float,
    query: String,
    modifier: Modifier = Modifier
) {
    val filteredLines = remember(doc, query) {
        if (query.isEmpty()) doc.lines
        else doc.lines.filter { it.lowercase().contains(query) }
    }
    val fontFamily = if (doc.isMonospace) FontFamily.Monospace else FontFamily.SansSerif

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        if (doc.truncated) {
            item(key = "truncated") {
                TruncationBanner(stringResource(R.string.doc_truncated_text))
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
        if (query.isNotEmpty()) {
            item(key = "matches") {
                Text(
                    text = stringResource(R.string.doc_matches_lines, filteredLines.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        if (filteredLines.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = if (query.isEmpty()) stringResource(R.string.doc_empty_text) else stringResource(R.string.doc_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        } else {
            itemsIndexed(filteredLines) { _, line ->
                Text(
                    text = line.ifEmpty { " " },
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.42f).sp,
                    fontFamily = fontFamily,
                    color = VaultColors.TextPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun WordDocumentBody(
    doc: ParsedDocument.WordDoc,
    fontSizeSp: Float,
    query: String,
    modifier: Modifier = Modifier
) {
    val filteredBlocks = remember(doc, query) {
        if (query.isEmpty()) {
            doc.blocks
        } else {
            doc.blocks.filter { block ->
                when (block) {
                    is WordBlock.Paragraph -> block.text.lowercase().contains(query)
                    is WordBlock.Table -> block.rows.any { row ->
                        row.any { cell -> cell.lowercase().contains(query) }
                    }
                }
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        if (doc.truncated) {
            item(key = "truncated") {
                TruncationBanner(stringResource(R.string.doc_truncated_word))
            }
        }
        if (query.isNotEmpty()) {
            item(key = "matches") {
                Text(
                    text = stringResource(R.string.doc_matches_blocks, filteredBlocks.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultColors.TextSecondary
                )
            }
        }
        if (filteredBlocks.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = if (query.isEmpty()) stringResource(R.string.doc_empty_word) else stringResource(R.string.doc_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = VaultColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        } else {
            itemsIndexed(filteredBlocks) { _, block ->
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
                        Text(
                            text = prefix + block.text,
                            fontSize = size,
                            lineHeight = (size.value * 1.38f).sp,
                            fontWeight = weight,
                            color = if (block.headingLevel == 1) VaultColors.Primary else VaultColors.TextPrimary,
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
    modifier: Modifier = Modifier
) {
    var selectedSheetIndex by remember(doc) { mutableIntStateOf(0) }
    val safeIndex = selectedSheetIndex.coerceIn(0, (doc.sheets.size - 1).coerceAtLeast(0))
    val sheet = doc.sheets.getOrNull(safeIndex)
    val horizontalScroll = rememberScrollState()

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
                            .clickable { selectedSheetIndex = index }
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

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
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
    }
}
