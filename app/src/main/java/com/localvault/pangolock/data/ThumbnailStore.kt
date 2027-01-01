package com.localvault.pangolock.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.LruCache
import com.localvault.pangolock.crypto.ChunkedVaultCrypto
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Arrays
import java.util.Collections
import java.util.concurrent.CancellationException
import java.util.concurrent.Semaphore

/**
 * Generates and stores tiny AES-256-GCM encrypted WebP thumbnails (<= 256px, ~15-25 KB)
 * in filesDir/vault/thumbs/<itemId>.fct with a bounded 16 MiB RAM LRU cache wiped on lock.
 *
 * Also supports lazy on-demand generation for legacy vault items imported before v1.2.0
 * without ever writing plaintext temporary files to disk (videos use an in-RAM MediaDataSource).
 */
class ThumbnailStore(context: Context) {
    private val appContext = context.applicationContext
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
        masterKey: ByteArray,
        fileName: String = "",
        mimeType: String = ""
    ) {
        val docKind = if (fileName.isNotEmpty() || mimeType.isNotEmpty()) {
            DocumentParser.detectKind(mimeType, fileName)
        } else {
            DocumentKind.UNSUPPORTED
        }
        val isMedia = mediaType == VaultMediaType.IMAGE || mediaType == VaultMediaType.VIDEO
        if (!isMedia && docKind == DocumentKind.UNSUPPORTED) return
        if (!isValidThumbId(itemId)) return

        runCatching {
            val rawBitmap = when {
                mediaType == VaultMediaType.IMAGE -> decodeSampledImageBitmap(context, uri)
                mediaType == VaultMediaType.VIDEO -> decodeVideoFrameBitmapFromUri(context, uri)
                docKind == DocumentKind.PDF -> renderPdfThumbnailFromUri(context, uri)
                docKind == DocumentKind.DOCX || docKind == DocumentKind.XLSX || docKind == DocumentKind.TEXT -> {
                    val bytes = readUriBytesBounded(context, uri, MAX_DOC_THUMB_BYTES) ?: return
                    try {
                        renderDocumentThumbnailFromBytes(bytes, mimeType, fileName)
                    } finally {
                        Arrays.fill(bytes, 0.toByte())
                    }
                }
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
        val docKind = DocumentParser.detectKind(item)
        val isMedia = item.mediaType == VaultMediaType.IMAGE || item.mediaType == VaultMediaType.VIDEO
        if (!isMedia && docKind == DocumentKind.UNSUPPORTED) return null
        if (!isValidThumbId(item.id)) return null

        // Fast path: RAM cache or existing encrypted thumbnail.
        getCachedOrDiskBitmap(item.id, masterKey)?.let { return it }

        if (item.id in failedIds || !blobFile.isFile) return null

        generationSemaphore.acquire()
        return try {
            // Double-check after acquiring slot.
            getCachedOrDiskBitmap(item.id, masterKey)?.let { return it }
            if (item.id in failedIds) return null

            val rawBitmap = when {
                item.mediaType == VaultMediaType.IMAGE -> {
                    if (item.sizeBytes > MAX_LAZY_IMAGE_BYTES) return null
                    decodeSampledImageFromEncryptedBlob(blobFile, masterKey)
                }
                item.mediaType == VaultMediaType.VIDEO -> decodeVideoFrameFromEncryptedBlob(blobFile, masterKey)
                docKind == DocumentKind.PDF -> renderPdfThumbnailFromEncryptedBlob(item, blobFile, masterKey)
                docKind == DocumentKind.DOCX || docKind == DocumentKind.XLSX || docKind == DocumentKind.TEXT -> {
                    if (item.sizeBytes > MAX_DOC_THUMB_BYTES) return null
                    val bytes = ChunkedVaultCrypto.decryptToBytes(blobFile, masterKey)
                    try {
                        renderDocumentThumbnailFromBytes(bytes, item.mimeType, item.name)
                    } finally {
                        Arrays.fill(bytes, 0.toByte())
                    }
                }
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

    fun hasThumbnail(itemId: String): Boolean =
        isValidThumbId(itemId) && thumbFile(itemId).isFile

    fun clearFailedIds() {
        failedIds.clear()
    }

    fun calculateThumbnailsBytesForItems(itemIds: Set<String>): Long {
        var total = 0L
        for (id in itemIds) {
            if (!isValidThumbId(id)) continue
            val f = thumbFile(id)
            if (f.isFile) total += f.length()
        }
        return total
    }

    /**
     * Deletes encrypted thumbnails strictly for the given active vault item IDs.
     * Never scans thumbs/ globally so hidden vaults are never affected or leaked.
     */
    fun clearDiskThumbnailsForItems(itemIds: Set<String>): Int {
        var deleted = 0
        for (id in itemIds) {
            if (!isValidThumbId(id)) continue
            failedIds.remove(id)
            memoryCache.remove(id)
            val f = thumbFile(id)
            if (f.isFile && f.delete()) deleted += 1
        }
        return deleted
    }

    fun storePreDecodedThumbnail(rawBitmap: Bitmap, itemId: String, masterKey: ByteArray) {
        if (!isValidThumbId(itemId)) {
            rawBitmap.recycle()
            return
        }
        runCatching {
            compressEncryptAndStore(rawBitmap, itemId, masterKey, cacheInMemory = false)
        }
    }

    fun generateMissingThumbnails(
        items: List<VaultItem>,
        blobProvider: (VaultItem) -> File,
        masterKey: ByteArray,
        onProgress: (Int, Int, String) -> Unit,
        isCancelled: () -> Boolean
    ): Int {
        failedIds.clear()
        val eligible = items.filter { item ->
            val docKind = DocumentParser.detectKind(item)
            val isSupported = item.mediaType == VaultMediaType.IMAGE ||
                item.mediaType == VaultMediaType.VIDEO ||
                docKind != DocumentKind.UNSUPPORTED
            isSupported && isValidThumbId(item.id) && !thumbFile(item.id).isFile
        }
        var generated = 0
        eligible.forEachIndexed { idx, item ->
            if (isCancelled()) throw CancellationException("Operazione annullata.")
            onProgress(idx, eligible.size, item.name)
            val bmp = loadOrGenerateBitmap(item, blobProvider(item), masterKey)
            if (bmp != null) generated += 1
        }
        return generated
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
        // Stream via RandomAccessReader to remove the old 32 MiB full-file RAM ceiling.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val fromDecoder = runCatching {
                ChunkedVaultCrypto.RandomAccessReader(blobFile, masterKey).use { reader ->
                    if (reader.plaintextLength <= 0L || reader.plaintextLength > 128L * 1024L * 1024L) {
                        return@use null
                    }
                    val bytes = ByteArray(reader.plaintextLength.toInt())
                    try {
                        var off = 0L
                        while (off < reader.plaintextLength) {
                            val read = reader.readAt(off, bytes, off.toInt(), (reader.plaintextLength - off).toInt())
                            if (read <= 0) break
                            off += read.toLong()
                        }
                        val source = ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes))
                        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            val w = info.size.width
                            val h = info.size.height
                            val maxDim = maxOf(w, h)
                            if (maxDim > THUMB_SIZE_PX) {
                                val ratio = THUMB_SIZE_PX.toFloat() / maxDim.toFloat()
                                decoder.setTargetSize(
                                    (w * ratio).toInt().coerceAtLeast(1),
                                    (h * ratio).toInt().coerceAtLeast(1)
                                )
                            }
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    } finally {
                        Arrays.fill(bytes, 0.toByte())
                    }
                }
            }.getOrNull()
            if (fromDecoder != null) return fromDecoder
        }

        // Fallback API 26-27: streaming InputStream over RandomAccessReader.
        fun openReaderStream(): InputStream {
            val reader = ChunkedVaultCrypto.RandomAccessReader(blobFile, masterKey)
            return object : InputStream() {
                private var pos = 0L
                override fun read(): Int {
                    val b = ByteArray(1)
                    val r = read(b, 0, 1)
                    return if (r <= 0) -1 else b[0].toInt() and 0xFF
                }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val r = reader.readAt(pos, b, off, len)
                    if (r > 0) pos += r.toLong()
                    return r
                }
                override fun close() {
                    runCatching { reader.close() }
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openReaderStream().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight) }
        return openReaderStream().use { BitmapFactory.decodeStream(it, null, decodeOpts) }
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

    internal fun extractVideoMetadataAndFrame(context: Context, uri: Uri): Pair<Long?, Bitmap?> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val frame = extractBestVideoFrame(retriever)
            dur to frame
        } catch (_: Exception) {
            null to null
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

    private fun readUriBytesBounded(context: Context, uri: Uri, maxBytes: Long): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }

    private fun renderPdfThumbnailFromUri(context: Context, uri: Uri): Bitmap? {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderFirstPdfPage(renderer) }
            }
        }.getOrNull()
    }

    private fun renderPdfThumbnailFromEncryptedBlob(
        item: VaultItem,
        blobFile: File,
        masterKey: ByteArray
    ): Bitmap? {
        // Prefer kernel RAM-only memfd on API 30+ for PDFs <= 32 MiB.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && item.sizeBytes <= MAX_MEMFD_PDF_THUMB_BYTES) {
            val memfdBmp = runCatching {
                val rawFd = Os.memfd_create("vault_pdf_thumb", 0)
                val dupFd = try {
                    ParcelFileDescriptor.dup(rawFd).also {
                        FileOutputStream(rawFd).use { out ->
                            ChunkedVaultCrypto.decryptStream(blobFile, out, masterKey)
                        }
                    }
                } finally {
                    runCatching { Os.close(rawFd) }
                }
                dupFd.use { pfd ->
                    Os.lseek(pfd.fileDescriptor, 0L, OsConstants.SEEK_SET)
                    PdfRenderer(pfd).use { renderer -> renderFirstPdfPage(renderer) }
                }
            }.getOrNull()
            if (memfdBmp != null) return memfdBmp
        }

        // Fallback: StorageManager proxy FD streaming directly from RandomAccessReader.
        val keyCopy = masterKey.copyOf()
        val reader = try {
            ChunkedVaultCrypto.RandomAccessReader(blobFile, keyCopy)
        } finally {
            Arrays.fill(keyCopy, 0.toByte())
        }
        val thread = HandlerThread("VaultPdfThumbProxy").apply { start() }
        var pfd: ParcelFileDescriptor? = null
        return try {
            val storageManager = appContext.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            val callback = object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = reader.plaintextLength
                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    if (size == 0) return 0
                    return try {
                        val read = reader.readAt(offset, data, 0, size)
                        if (read < 0) 0 else read
                    } catch (_: Exception) {
                        throw ErrnoException("onRead", OsConstants.EIO)
                    }
                }
                override fun onRelease() {
                    runCatching { reader.close() }
                }
            }
            pfd = storageManager.openProxyFileDescriptor(
                ParcelFileDescriptor.MODE_READ_ONLY,
                callback,
                Handler(thread.looper)
            )
            PdfRenderer(pfd).use { renderer -> renderFirstPdfPage(renderer) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { pfd?.close() }
            runCatching { reader.close() }
            runCatching { thread.quitSafely() }
        }
    }

    private fun renderFirstPdfPage(renderer: PdfRenderer): Bitmap? {
        if (renderer.pageCount <= 0) return null
        return renderer.openPage(0).use { page ->
            val maxDim = THUMB_SIZE_PX
            val ratio = minOf(maxDim.toFloat() / page.width.coerceAtLeast(1), maxDim.toFloat() / page.height.coerceAtLeast(1))
            val w = (page.width * ratio).toInt().coerceIn(64, maxDim)
            val h = (page.height * ratio).toInt().coerceIn(64, maxDim)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(AndroidColor.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            drawCornerBadge(Canvas(bmp), w.toFloat(), h.toFloat(), "PDF", AndroidColor.parseColor("#DC2626"))
            bmp
        }
    }

    private fun renderDocumentThumbnailFromBytes(
        bytes: ByteArray,
        mimeType: String,
        fileName: String
    ): Bitmap? {
        return runCatching {
            when (val parsed = DocumentParser.parse(bytes, mimeType, fileName)) {
                is ParsedDocument.WordDoc -> renderWordThumb(parsed)
                is ParsedDocument.SpreadsheetDoc -> renderSpreadsheetThumb(parsed)
                is ParsedDocument.TextDoc -> renderTextThumb(parsed)
            }
        }.getOrNull()
    }

    private fun renderWordThumb(doc: ParsedDocument.WordDoc): Bitmap {
        val size = THUMB_SIZE_PX.toFloat()
        val bmp = Bitmap.createBitmap(THUMB_SIZE_PX, THUMB_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(AndroidColor.parseColor("#F4F6FA"))

        // Top accent bar
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#2563EB")
        }
        canvas.drawRect(0f, 0f, size, 12f, accentPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#1E293B")
            textSize = 16f
        }
        val boldPaint = Paint(linePaint).apply {
            typeface = Typeface.DEFAULT_BOLD
            color = AndroidColor.parseColor("#0F172A")
            textSize = 18f
        }

        val lines = doc.blocks.mapNotNull { block ->
            when (block) {
                is WordBlock.Paragraph -> if (block.text.isNotBlank()) (block.text to (block.headingLevel > 0 || block.isBold)) else null
                is WordBlock.Table -> block.rows.firstOrNull()?.joinToString(" | ")?.let { it to true }
            }
        }.take(7)

        var y = 40f
        for ((text, isStrong) in lines) {
            val paint = if (isStrong) boldPaint else linePaint
            val clipped = if (text.length > 26) text.take(25) + "…" else text
            canvas.drawText(clipped, 16f, y, paint)
            y += 24f
            if (y > size - 48f) break
        }
        drawCornerBadge(canvas, size, size, "DOCX", AndroidColor.parseColor("#2563EB"))
        return bmp
    }

    private fun renderSpreadsheetThumb(doc: ParsedDocument.SpreadsheetDoc): Bitmap {
        val size = THUMB_SIZE_PX.toFloat()
        val bmp = Bitmap.createBitmap(THUMB_SIZE_PX, THUMB_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(AndroidColor.parseColor("#F3F7F5"))

        val headerBg = Paint().apply { color = AndroidColor.parseColor("#16A34A") }
        canvas.drawRect(0f, 0f, size, 38f, headerBg)

        val sheet = doc.sheets.firstOrNull()
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textSize = 16f
        }
        val sheetTitle = (sheet?.name ?: "Foglio").take(20)
        canvas.drawText(sheetTitle, 14f, 25f, headerTextPaint)

        val cols = 3
        val rows = 5
        val gridLeft = 10f
        val gridTop = 48f
        val gridWidth = size - 20f
        val cellW = gridWidth / cols
        val cellH = 30f

        val borderPaint = Paint().apply {
            color = AndroidColor.parseColor("#CBD5E1")
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#1E293B")
            textSize = 12.5f
        }
        val altFill = Paint().apply { color = AndroidColor.parseColor("#E6F2EC") }

        for (r in 0 until rows) {
            val top = gridTop + r * cellH
            if (r == 0) {
                canvas.drawRect(gridLeft, top, gridLeft + gridWidth, top + cellH, altFill)
            }
            for (c in 0 until cols) {
                val left = gridLeft + c * cellW
                canvas.drawRect(left, top, left + cellW, top + cellH, borderPaint)
                val value = sheet?.rows?.getOrNull(r)?.getOrNull(c).orEmpty()
                if (value.isNotEmpty()) {
                    val clipped = if (value.length > 9) value.take(8) + "…" else value
                    canvas.drawText(clipped, left + 5f, top + 20f, cellPaint)
                }
            }
        }
        drawCornerBadge(canvas, size, size, "XLSX", AndroidColor.parseColor("#16A34A"))
        return bmp
    }

    private fun renderTextThumb(doc: ParsedDocument.TextDoc): Bitmap {
        val size = THUMB_SIZE_PX.toFloat()
        val bmp = Bitmap.createBitmap(THUMB_SIZE_PX, THUMB_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(AndroidColor.parseColor("#18202C"))

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.parseColor("#CBD5E1")
            typeface = if (doc.isMonospace) Typeface.MONOSPACE else Typeface.DEFAULT
            textSize = 14f
        }
        var y = 32f
        for (line in doc.lines.take(8)) {
            val clipped = if (line.length > 26) line.take(25) + "…" else line
            canvas.drawText(clipped, 14f, y, linePaint)
            y += 22f
            if (y > size - 48f) break
        }
        val badge = doc.extensionLabel.take(5).ifBlank { "TXT" }
        drawCornerBadge(canvas, size, size, badge, AndroidColor.parseColor("#0D9488"))
        return bmp
    }

    private fun drawCornerBadge(
        canvas: Canvas,
        width: Float,
        height: Float,
        label: String,
        bgColor: Int
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textSize = 20f
        }
        val textWidth = textPaint.measureText(label)
        val padH = 12f
        val badgeW = textWidth + padH * 2f
        val badgeH = 30f
        val rect = RectF(width - badgeW - 10f, height - badgeH - 10f, width - 10f, height - 10f)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
        canvas.drawText(label, rect.left + padH, rect.bottom - 8f, textPaint)
    }

    companion object {
        private const val THUMB_SIZE_PX = 256
        private const val WEBP_QUALITY = 75
        private const val MAX_MEMORY_CACHE_BYTES = 16 * 1024 * 1024 // 16 MiB RAM cap
        private const val MAX_LAZY_IMAGE_BYTES = 32L * 1024L * 1024L
        private const val MAX_DOC_THUMB_BYTES = 16L * 1024L * 1024L
        private const val MAX_MEMFD_PDF_THUMB_BYTES = 32L * 1024L * 1024L
        private val THUMB_ID_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}
