package com.localvault.filescrypted.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import com.localvault.filescrypted.crypto.ChunkedVaultCrypto
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Arrays
import java.util.Collections
import java.util.concurrent.Semaphore

/**
 * Generates and stores tiny AES-256-GCM encrypted WebP thumbnails (<= 256px, ~15-25 KB)
 * in filesDir/vault/thumbs/<itemId>.fct with a bounded 16 MiB RAM LRU cache wiped on lock.
 *
 * Also supports lazy on-demand generation for legacy vault items imported before v1.2.0
 * without ever writing plaintext temporary files to disk (videos use an in-RAM MediaDataSource).
 */
class ThumbnailStore(context: Context) {
    private val thumbsDir = File(context.filesDir, "vault/thumbs")
    private val generationSemaphore = Semaphore(2)
    private val failedIds = Collections.synchronizedSet(mutableSetOf<String>())

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    init {
        thumbsDir.mkdirs()
    }

    fun generateAndEncryptForUri(
        context: Context,
        uri: Uri,
        mediaType: VaultMediaType,
        itemId: String,
        masterKey: ByteArray
    ) {
        if (mediaType != VaultMediaType.IMAGE && mediaType != VaultMediaType.VIDEO) return
        if (!isValidThumbId(itemId)) return

        runCatching {
            val rawBitmap = when (mediaType) {
                VaultMediaType.IMAGE -> decodeSampledImageBitmap(context, uri)
                VaultMediaType.VIDEO -> decodeVideoFrameBitmapFromUri(context, uri)
                else -> null
            } ?: return

            compressEncryptAndStore(rawBitmap, itemId, masterKey, cacheInMemory = false)
        }
    }

    /**
     * Loads the thumbnail from RAM LRU cache or encrypted disk file; if missing (e.g. legacy items),
     * generates it lazily from the encrypted blob strictly in RAM, encrypts it to thumbs/<id>.fct,
     * and caches it.
     */
    fun loadOrGenerateBitmap(
        item: VaultItem,
        blobFile: File,
        masterKey: ByteArray
    ): Bitmap? {
        if (item.mediaType != VaultMediaType.IMAGE && item.mediaType != VaultMediaType.VIDEO) return null
        if (!isValidThumbId(item.id)) return null

        // Fast path: RAM cache or existing encrypted thumbnail.
        getCachedOrDiskBitmap(item.id, masterKey)?.let { return it }

        if (item.id in failedIds || !blobFile.isFile) return null

        generationSemaphore.acquire()
        return try {
            // Double-check after acquiring slot.
            getCachedOrDiskBitmap(item.id, masterKey)?.let { return it }
            if (item.id in failedIds) return null

            val rawBitmap = when (item.mediaType) {
                VaultMediaType.IMAGE -> {
                    if (item.sizeBytes > MAX_LAZY_IMAGE_BYTES) return null
                    decodeSampledImageFromEncryptedBlob(blobFile, masterKey)
                }
                VaultMediaType.VIDEO -> decodeVideoFrameFromEncryptedBlob(blobFile, masterKey)
                else -> null
            }

            if (rawBitmap == null) {
                failedIds += item.id
                return null
            }

            compressEncryptAndStore(rawBitmap, item.id, masterKey, cacheInMemory = true)
        } catch (_: Exception) {
            failedIds += item.id
            null
        } finally {
            generationSemaphore.release()
        }
    }

    private fun getCachedOrDiskBitmap(itemId: String, masterKey: ByteArray): Bitmap? {
        memoryCache.get(itemId)?.let { cached ->
            if (!cached.isRecycled) return cached
            memoryCache.remove(itemId)
        }
        val file = thumbFile(itemId)
        if (!file.isFile) return null
        return runCatching {
            val bytes = ChunkedVaultCrypto.decryptToBytes(file, masterKey)
            try {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { bmp ->
                    memoryCache.put(itemId, bmp)
                }
            } finally {
                Arrays.fill(bytes, 0.toByte())
            }
        }.getOrNull()
    }

    private fun compressEncryptAndStore(
        rawBitmap: Bitmap,
        itemId: String,
        masterKey: ByteArray,
        cacheInMemory: Boolean
    ): Bitmap? {
        val scaled = scaleDownMax(rawBitmap, THUMB_SIZE_PX)
        val compressed = try {
            val out = ByteArrayOutputStream()
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            scaled.compress(format, WEBP_QUALITY, out)
            out.toByteArray()
        } finally {
            if (scaled !== rawBitmap) scaled.recycle()
            rawBitmap.recycle()
        }

        if (compressed.isEmpty()) return null
        return try {
            thumbsDir.mkdirs()
            ChunkedVaultCrypto.encryptBytes(compressed, thumbFile(itemId), masterKey)
            if (cacheInMemory) {
                BitmapFactory.decodeByteArray(compressed, 0, compressed.size)?.also { bmp ->
                    memoryCache.put(itemId, bmp)
                }
            } else {
                null
            }
        } finally {
            Arrays.fill(compressed, 0.toByte())
        }
    }

    fun deleteThumbnail(itemId: String) {
        if (!isValidThumbId(itemId)) return
        failedIds.remove(itemId)
        memoryCache.remove(itemId)
        thumbFile(itemId).delete()
    }

    fun clearMemoryCache() {
        failedIds.clear()
        memoryCache.evictAll()
    }

    private fun thumbFile(itemId: String): File = File(thumbsDir, "$itemId.fct")

    private fun isValidThumbId(itemId: String): Boolean = THUMB_ID_REGEX.matches(itemId)

    private fun decodeSampledImageBitmap(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }

    private fun decodeSampledImageFromEncryptedBlob(blobFile: File, masterKey: ByteArray): Bitmap? {
        val plaintext = ChunkedVaultCrypto.decryptToBytes(blobFile, masterKey)
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeByteArray(plaintext, 0, plaintext.size, decodeOpts)
        } finally {
            Arrays.fill(plaintext, 0.toByte())
        }
    }

    private fun decodeVideoFrameBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            extractBestVideoFrame(retriever)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeVideoFrameFromEncryptedBlob(blobFile: File, masterKey: ByteArray): Bitmap? {
        val keyCopy = masterKey.copyOf()
        val reader = try {
            ChunkedVaultCrypto.RandomAccessReader(blobFile, keyCopy)
        } finally {
            Arrays.fill(keyCopy, 0.toByte())
        }
        val dataSource = object : MediaDataSource() {
            override fun getSize(): Long = reader.plaintextLength

            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (size == 0) return 0
                return try {
                    reader.readAt(position, buffer, offset, size)
                } catch (_: Exception) {
                    -1
                }
            }

            override fun close() {
                runCatching { reader.close() }
            }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(dataSource)
            extractBestVideoFrame(retriever)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
            runCatching { dataSource.close() }
        }
    }

    private fun extractBestVideoFrame(retriever: MediaMetadataRetriever): Bitmap? {
        val candidateTimesUs = longArrayOf(1_000_000L, 0L)
        for (timeUs in candidateTimesUs) {
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                runCatching {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        THUMB_SIZE_PX,
                        THUMB_SIZE_PX
                    )
                }.getOrNull()
            } else {
                runCatching { retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
            }
            if (frame != null) return frame
        }
        return runCatching { retriever.frameAtTime }.getOrNull()
    }

    private fun computeSampleSize(width: Int, height: Int): Int {
        var sampleSize = 1
        while (width / (sampleSize * 2) >= THUMB_SIZE_PX &&
            height / (sampleSize * 2) >= THUMB_SIZE_PX
        ) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun scaleDownMax(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDim && h <= maxDim) return source
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    companion object {
        private const val THUMB_SIZE_PX = 256
        private const val WEBP_QUALITY = 75
        private const val MAX_MEMORY_CACHE_BYTES = 16 * 1024 * 1024 // 16 MiB RAM cap
        private const val MAX_LAZY_IMAGE_BYTES = 32L * 1024L * 1024L
        private val THUMB_ID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}
