package com.localvault.encryptedfiles.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.localvault.encryptedfiles.R
import com.localvault.encryptedfiles.data.MediaFilter
import com.localvault.encryptedfiles.data.TransferKind
import com.localvault.encryptedfiles.data.VaultSortOrder

@Composable
fun MediaFilter.localizedLabel(): String = when (this) {
    MediaFilter.ALL -> stringResource(R.string.filter_all)
    MediaFilter.VIDEO -> stringResource(R.string.filter_video)
    MediaFilter.AUDIO -> stringResource(R.string.filter_audio)
    MediaFilter.IMAGE -> stringResource(R.string.filter_image)
    MediaFilter.FILE -> stringResource(R.string.filter_file)
}

@Composable
fun VaultSortOrder.localizedLabel(): String = when (this) {
    VaultSortOrder.DATE_DESC -> stringResource(R.string.sort_date_desc)
    VaultSortOrder.NAME_ASC -> stringResource(R.string.sort_name_asc)
    VaultSortOrder.SIZE_DESC -> stringResource(R.string.sort_size_desc)
    VaultSortOrder.TYPE -> stringResource(R.string.sort_type)
}

fun TransferKind.localizedTitle(context: Context): String = when (this) {
    TransferKind.IMPORT -> context.getString(R.string.transfer_import)
    TransferKind.BACKUP -> context.getString(R.string.transfer_backup)
    TransferKind.RESTORE -> context.getString(R.string.transfer_restore)
    TransferKind.EXPORT -> context.getString(R.string.transfer_export)
}
