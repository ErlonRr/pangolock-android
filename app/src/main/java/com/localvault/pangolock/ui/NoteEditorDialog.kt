package com.localvault.pangolock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.localvault.pangolock.R
import com.localvault.pangolock.data.VaultItem
import com.localvault.pangolock.data.VaultRepository

/**
 * Full-screen hardened obsidian editor for private .txt / .md encrypted notes.
 * Never writes temporary drafts to disk; strictly RAM-only under FLAG_SECURE and incognito IME.
 */
@Composable
fun NoteEditorDialog(
    existingItem: VaultItem?,
    initialContent: String,
    isBusy: Boolean,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(existingItem?.id) { mutableStateOf(existingItem?.name.orEmpty()) }
    var body by remember(existingItem?.id, initialContent) { mutableStateOf(initialContent) }
    val byteCount = remember(body) { body.toByteArray(Charsets.UTF_8).size }
    val overLimit = byteCount > VaultRepository.MAX_NOTE_BYTES
    val canSave = !isBusy && title.isNotBlank() && !overLimit

    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        HardenDialogWindow()
        WithIncognitoKeyboard {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VaultColors.Background)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VaultColors.Surface)
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { if (!isBusy) onDismiss() }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.common_cancel),
                            tint = VaultColors.TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(if (existingItem != null) R.string.note_title_edit else R.string.note_title_new),
                            style = MaterialTheme.typography.titleMedium,
                            color = VaultColors.TextPrimary
                        )
                        Text(
                            text = "${formatFileSize(byteCount.toLong())} / ${formatFileSize(VaultRepository.MAX_NOTE_BYTES.toLong())}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overLimit) VaultColors.Danger else VaultColors.TextSecondary
                        )
                    }
                    Button(
                        onClick = { onSave(title.trim(), body) },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VaultColors.Primary,
                            contentColor = VaultColors.OnPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(stringResource(R.string.note_save))
                    }
                }

                HorizontalDivider(color = VaultColors.Border)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.note_field_title)) },
                        singleLine = true,
                        colors = vaultTextFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        placeholder = { Text(stringResource(R.string.note_field_body), color = VaultColors.TextSecondary) },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = if (title.trim().endsWith(".md", ignoreCase = true)) {
                                FontFamily.Monospace
                            } else {
                                FontFamily.SansSerif
                            }
                        ),
                        isError = overLimit,
                        colors = vaultTextFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    if (overLimit) {
                        Text(
                            text = stringResource(R.string.note_too_large),
                            style = MaterialTheme.typography.bodySmall,
                            color = VaultColors.Danger
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                }
            }
        }
    }
}
