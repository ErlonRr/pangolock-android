package com.localvault.pangolock.data

enum class VaultMediaType {
    VIDEO,
    AUDIO,
    IMAGE,
    DOCUMENT,
    OTHER;

    companion object {
        fun fromMimeAndName(mime: String, name: String): VaultMediaType {
            val lowerMime = mime.lowercase()
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                lowerMime.startsWith("video/") || ext in VIDEO_EXTENSIONS -> VIDEO
                lowerMime.startsWith("audio/") || ext in AUDIO_EXTENSIONS -> AUDIO
                lowerMime.startsWith("image/") || ext in IMAGE_EXTENSIONS -> IMAGE
                lowerMime.startsWith("text/") ||
                    lowerMime == "application/pdf" ||
                    ext in DOC_EXTENSIONS -> DOCUMENT
                else -> OTHER
            }
        }

        private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp")
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        private val DOC_EXTENSIONS = setOf("pdf", "txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv")
    }
}

enum class MediaFilter(val label: String) {
    ALL("Tutti"),
    FAVORITES("Preferiti"),
    VIDEO("Video"),
    AUDIO("Audio"),
    IMAGE("Foto"),
    FILE("File");

    fun matches(type: VaultMediaType): Boolean = when (this) {
        ALL -> true
        FAVORITES -> false
        VIDEO -> type == VaultMediaType.VIDEO
        AUDIO -> type == VaultMediaType.AUDIO
        IMAGE -> type == VaultMediaType.IMAGE
        FILE -> type == VaultMediaType.DOCUMENT || type == VaultMediaType.OTHER
    }

    fun matches(item: VaultItem): Boolean = when (this) {
        FAVORITES -> item.isFavorite
        else -> matches(item.mediaType)
    }
}

data class VaultFolder(
    val id: String,
    val parentId: String?,
    val name: String,
    val createdAt: Long
)

data class VaultItem(
    val id: String,
    val folderId: String?,
    val name: String,
    val mimeType: String,
    val mediaType: VaultMediaType,
    val sizeBytes: Long,
    val durationMs: Long?,
    val blobFileName: String,
    val createdAt: Long,
    val isFavorite: Boolean = false
)

data class VaultPerVaultPrefs(
    val viewMode: Int = 0,
    val sortOrderName: String = VaultSortOrder.DATE_DESC.name,
    val showThumbnails: Boolean = true,
    val fastScrollOnLeft: Boolean = false,
    val readingKeepScreenSeconds: Int = 0,
    val panicShakeLock: Boolean = false,
    val deleteAfterImportPolicyName: String = DeleteAfterImportPolicy.ASK.name,
    val heroCollapsed: Boolean = false
)

data class VaultIndex(
    val folders: List<VaultFolder> = emptyList(),
    val items: List<VaultItem> = emptyList(),
    val prefs: VaultPerVaultPrefs? = null
)
