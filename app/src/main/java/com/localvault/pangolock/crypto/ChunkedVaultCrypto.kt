package com.localvault.pangolock.crypto

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.LinkedHashMap
import java.util.concurrent.CancellationException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure JVM chunked streaming encryption engine (format FCV1).
 *
 * Binary layout:
 * - Header (44 bytes):
 *   [0..3]   Magic "FCV1"
 *   [4..5]   Version (Short BE = 1)
 *   [6..9]   chunkSize (Int BE, default 65536)
 *   [10..17] plaintextLength (Long BE)
 *   [18..33] fileSalt (16 bytes random)
 *   [34..37] noncePrefix (4 bytes random)
 *   [38..43] Reserved (6 zero bytes)
 * - Sequential AES-256-GCM chunks:
 *   Per-file key (FEK) = HMAC-SHA256(key = masterKey, data = fileSalt || "FCV1-FEK")
 *   Per-chunk nonce    = noncePrefix (4B) || chunkIndex (8B BE)
 *   Per-chunk AAD      = "FCV1" (4B) || chunkIndex (8B BE) || isFinal (1B: 1 or 0)
 *
 * Each 0-byte file contains 1 authenticated empty final chunk (16-byte GCM tag).
 * Non-empty files contain ceil(plaintextLength / chunkSize) chunks; only the last
 * chunk may be shorter than chunkSize, giving O(1) random-access chunk seek for Media3.
 */
object ChunkedVaultCrypto {
    private val MAGIC = byteArrayOf('F'.code.toByte(), 'C'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
    private val FEK_DOMAIN = "FCV1-FEK".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Short = 1
    internal const val HEADER_SIZE = 44
    private const val FILE_SALT_SIZE = 16
    private const val NONCE_PREFIX_SIZE = 4
    private const val NONCE_SIZE = 12
    private const val GCM_TAG_BITS = 128
    internal const val GCM_TAG_BYTES = 16
    private const val AAD_SIZE = 13

    const val DEFAULT_CHUNK_SIZE = 65_536
    const val MIN_CHUNK_SIZE = 4_096
    const val MAX_CHUNK_SIZE = 4 * 1024 * 1024

    private val secureRandom = SecureRandom()

    private data class Header(
        val chunkSize: Int,
        val plaintextLength: Long,
        val fileSalt: ByteArray,
        val noncePrefix: ByteArray
    )

    fun estimateEncryptedFileSize(
        plaintextLength: Long,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): Long {
        val safeLen = plaintextLength.coerceAtLeast(0L)
        if (safeLen == 0L) return HEADER_SIZE.toLong() + GCM_TAG_BYTES.toLong()
        val chunkCount = (safeLen + chunkSize.toLong() - 1L) / chunkSize.toLong()
        return HEADER_SIZE.toLong() + safeLen + chunkCount * GCM_TAG_BYTES.toLong()
    }

    fun encryptStream(
        input: InputStream,
        outputFile: File,
        masterKey: ByteArray,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        isCancelled: () -> Boolean = { false },
        onBytesProcessed: ((Long) -> Unit)? = null
    ): Long {
        require(masterKey.size == VaultSession.KEY_SIZE_BYTES) {
            "Master key must be ${VaultSession.KEY_SIZE_BYTES} bytes."
        }
        require(chunkSize in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) {
            "Chunk size must be between $MIN_CHUNK_SIZE and $MAX_CHUNK_SIZE bytes."
        }

        outputFile.parentFile?.mkdirs()

        val fileSalt = ByteArray(FILE_SALT_SIZE).also { secureRandom.nextBytes(it) }
        val noncePrefix = ByteArray(NONCE_PREFIX_SIZE).also { secureRandom.nextBytes(it) }
        val fek = deriveFileKey(masterKey, fileSalt)
        val secretKey = SecretKeySpec(fek, "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val buffer = ByteArray(chunkSize)
        val oneByte = ByteArray(1)

        var plaintextTotal = 0L
        var lastReportedBytes = 0L
        var chunkIndex = 0L

        try {
            FileOutputStream(outputFile).use { fos ->
                // Write placeholder header with plaintextLength = 0; updated at the end.
                fos.write(encodeHeader(chunkSize, 0L, fileSalt, noncePrefix))

                var carryByte: Int = input.read(oneByte).let { if (it == 1) oneByte[0].toInt() and 0xFF else -1 }

                if (carryByte == -1) {
                    if (isCancelled()) throw CancellationException("Operazione annullata.")
                    // 0-byte file: still emit one authenticated empty final chunk.
                    val nonce = buildNonce(noncePrefix, 0L)
                    val aad = buildAad(0L, true)
                    cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
                    cipher.updateAAD(aad)
                    val tag = cipher.doFinal()
                    fos.write(tag)
                } else {
                    while (carryByte != -1) {
                        if (isCancelled()) throw CancellationException("Operazione annullata.")
                        buffer[0] = carryByte.toByte()
                        val readMore = readUpTo(input, buffer, 1, chunkSize - 1)
                        val chunkLen = 1 + readMore

                        // Peek one byte to determine accurately whether this chunk is final.
                        val nextByte = if (chunkLen == chunkSize) {
                            input.read(oneByte).let { if (it == 1) oneByte[0].toInt() and 0xFF else -1 }
                        } else {
                            -1
                        }
                        val isFinal = (nextByte == -1)

                        val nonce = buildNonce(noncePrefix, chunkIndex)
                        val aad = buildAad(chunkIndex, isFinal)
                        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
                        cipher.updateAAD(aad)
                        val encrypted = cipher.doFinal(buffer, 0, chunkLen)
                        fos.write(encrypted)

                        plaintextTotal += chunkLen.toLong()
                        chunkIndex += 1L
                        carryByte = nextByte

                        if (onBytesProcessed != null && plaintextTotal - lastReportedBytes >= 512L * 1024L) {
                            lastReportedBytes = plaintextTotal
                            onBytesProcessed(plaintextTotal)
                        }
                    }
                }
                fos.fd.sync()
            }

            // Patch final plaintextLength into header at byte offset 10.
            RandomAccessFile(outputFile, "rw").use { raf ->
                raf.seek(10L)
                raf.writeLong(plaintextTotal)
                raf.fd.sync()
            }

            onBytesProcessed?.invoke(plaintextTotal)
            return plaintextTotal
        } catch (t: Throwable) {
            outputFile.delete()
            throw t
        } finally {
            Arrays.fill(fek, 0.toByte())
            Arrays.fill(buffer, 0.toByte())
        }
    }

    fun encryptBytes(
        data: ByteArray,
        outputFile: File,
        masterKey: ByteArray,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ) {
        val parent = outputFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent, "${outputFile.name}.tmp")
        try {
            ByteArrayInputStream(data).use { input ->
                encryptStream(input, tmpFile, masterKey, chunkSize)
            }
            if (!tmpFile.renameTo(outputFile)) {
                if (!outputFile.exists()) {
                    throw IllegalStateException("Impossibile creare ${outputFile.name}")
                }
                // Fallback for filesystems where renameTo does not overwrite atomically.
                val backup = File(parent, "${outputFile.name}.bak")
                if (backup.exists()) backup.delete()
                if (!outputFile.renameTo(backup)) {
                    throw IllegalStateException("Impossibile sostituire ${outputFile.name}")
                }
                if (!tmpFile.renameTo(outputFile)) {
                    backup.renameTo(outputFile)
                    throw IllegalStateException("Impossibile finalizzare ${outputFile.name}")
                }
                backup.delete()
            }
        } catch (t: Throwable) {
            tmpFile.delete()
            throw t
        }
    }

    fun decryptToBytes(inputFile: File, masterKey: ByteArray): ByteArray {
        RandomAccessReader(inputFile, masterKey).use { reader ->
            val len = reader.plaintextLength
            require(len <= Int.MAX_VALUE) { "File troppo grande per la decifratura in RAM." }
            val result = ByteArray(len.toInt())
            var offset = 0
            while (offset < result.size) {
                val read = reader.readAt(offset.toLong(), result, offset, result.size - offset)
                if (read <= 0) {
                    throw EOFException("Fine inattesa del file cifrato.")
                }
                offset += read
            }
            if (len == 0L) {
                // Force authentication of the empty final chunk even for 0-byte files.
                reader.verifyEmptyFinalChunkIfNeeded()
            }
            return result
        }
    }

    /**
     * Streams decrypted plaintext to [output] using a reusable 64 KiB buffer so
     * multi-GB files export in O(1) RAM. Throws [CancellationException] if [isCancelled] returns true.
     */
    fun decryptStream(
        inputFile: File,
        output: OutputStream,
        masterKey: ByteArray,
        isCancelled: () -> Boolean = { false },
        onBytesWritten: (Long) -> Unit = {}
    ): Long {
        val buffer = ByteArray(DEFAULT_CHUNK_SIZE)
        var offset = 0L
        var lastCallbackBytes = 0L
        try {
            RandomAccessReader(inputFile, masterKey).use { reader ->
                val totalLength = reader.plaintextLength
                if (totalLength == 0L) {
                    reader.verifyEmptyFinalChunkIfNeeded()
                    return 0L
                }
                while (offset < totalLength) {
                    if (isCancelled()) {
                        throw CancellationException("Esportazione annullata.")
                    }
                    val read = reader.readAt(offset, buffer, 0, buffer.size)
                    if (read <= 0) {
                        throw EOFException("Fine inattesa del file cifrato.")
                    }
                    output.write(buffer, 0, read)
                    offset += read.toLong()
                    if (offset - lastCallbackBytes >= 512L * 1024L || offset == totalLength) {
                        lastCallbackBytes = offset
                        onBytesWritten(offset)
                    }
                }
                output.flush()
                return offset
            }
        } finally {
            Arrays.fill(buffer, 0.toByte())
        }
    }

    /**
     * Authenticates the FCV1 header and every chunk's AES-256-GCM tag in O(1) RAM
     * without writing plaintext to disk. Rethrows [CancellationException].
     */
    fun verifyFileIntegrity(
        file: File,
        masterKey: ByteArray,
        isCancelled: () -> Boolean = { false },
        onBytesVerified: ((Long) -> Unit)? = null
    ): Boolean {
        val buf = ByteArray(DEFAULT_CHUNK_SIZE)
        var verifiedBytes = 0L
        var lastReported = 0L
        return try {
            RandomAccessReader(file, masterKey).use { reader ->
                if (reader.plaintextLength == 0L) {
                    if (isCancelled()) throw CancellationException("Operazione annullata.")
                    reader.verifyEmptyFinalChunkIfNeeded()
                } else {
                    var offset = 0L
                    while (offset < reader.plaintextLength) {
                        if (isCancelled()) throw CancellationException("Operazione annullata.")
                        val read = reader.readAt(offset, buf, 0, buf.size)
                        if (read <= 0) return false
                        offset += read.toLong()
                        verifiedBytes += read.toLong()
                        if (onBytesVerified != null && verifiedBytes - lastReported >= 512L * 1024L) {
                            lastReported = verifiedBytes
                            onBytesVerified(verifiedBytes)
                        }
                    }
                }
            }
            onBytesVerified?.invoke(verifiedBytes)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        } finally {
            Arrays.fill(buf, 0.toByte())
        }
    }

    /**
     * Streaming integrity check for external SAF backup .fcv files in O(1) RAM.
     * Validates header, every chunk's GCM authentication tag, and absence of trailing bytes.
     */
    fun verifyInputStreamIntegrity(
        input: InputStream,
        masterKey: ByteArray,
        isCancelled: () -> Boolean = { false },
        onBytesVerified: ((Long) -> Unit)? = null
    ): Boolean {
        require(masterKey.size == VaultSession.KEY_SIZE_BYTES) {
            "Master key must be ${VaultSession.KEY_SIZE_BYTES} bytes."
        }
        val headerBytes = ByteArray(HEADER_SIZE)
        var fek: ByteArray? = null
        var cipherBuf: ByteArray? = null
        var plainBuf: ByteArray? = null
        return try {
            val headerRead = readUpTo(input, headerBytes, 0, HEADER_SIZE)
            if (headerRead != HEADER_SIZE) return false
            val header = decodeHeader(headerBytes)
            val derivedFek = deriveFileKey(masterKey, header.fileSalt)
            fek = derivedFek
            val secretKey = SecretKeySpec(derivedFek, "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")

            val cBuf = ByteArray(header.chunkSize + GCM_TAG_BYTES)
            cipherBuf = cBuf

            if (header.plaintextLength == 0L) {
                if (isCancelled()) throw CancellationException("Operazione annullata.")
                val tagRead = readUpTo(input, cBuf, 0, GCM_TAG_BYTES)
                if (tagRead != GCM_TAG_BYTES) return false
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, buildNonce(header.noncePrefix, 0L)))
                cipher.updateAAD(buildAad(0L, true))
                cipher.doFinal(cBuf, 0, GCM_TAG_BYTES)
                if (input.read() != -1) return false
                onBytesVerified?.invoke(0L)
                return true
            }

            val chunkCount = (header.plaintextLength + header.chunkSize.toLong() - 1L) / header.chunkSize.toLong()
            var verifiedBytes = 0L
            var lastReported = 0L
            for (chunkIndex in 0L until chunkCount) {
                if (isCancelled()) throw CancellationException("Operazione annullata.")
                val isFinal = (chunkIndex == chunkCount - 1L)
                val expectedPlain = if (isFinal) {
                    (header.plaintextLength - chunkIndex * header.chunkSize).toInt()
                } else {
                    header.chunkSize
                }
                val expectedCipherLen = expectedPlain + GCM_TAG_BYTES
                val read = readUpTo(input, cBuf, 0, expectedCipherLen)
                if (read != expectedCipherLen) return false
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey,
                    GCMParameterSpec(GCM_TAG_BITS, buildNonce(header.noncePrefix, chunkIndex))
                )
                cipher.updateAAD(buildAad(chunkIndex, isFinal))
                val out = cipher.doFinal(cBuf, 0, expectedCipherLen)
                plainBuf = out
                if (out.size != expectedPlain) return false
                Arrays.fill(out, 0.toByte())
                plainBuf = null
                verifiedBytes += expectedPlain.toLong()
                if (onBytesVerified != null && verifiedBytes - lastReported >= 512L * 1024L) {
                    lastReported = verifiedBytes
                    onBytesVerified(verifiedBytes)
                }
            }
            if (input.read() != -1) return false
            onBytesVerified?.invoke(verifiedBytes)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        } finally {
            Arrays.fill(headerBytes, 0.toByte())
            fek?.let { Arrays.fill(it, 0.toByte()) }
            cipherBuf?.let { Arrays.fill(it, 0.toByte()) }
            plainBuf?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    /**
     * Streams decrypted plaintext into SHA-256 strictly in O(1) RAM for duplicate detection.
     */
    fun computePlaintextSha256(
        file: File,
        masterKey: ByteArray,
        isCancelled: () -> Boolean = { false }
    ): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(DEFAULT_CHUNK_SIZE)
        return try {
            RandomAccessReader(file, masterKey).use { reader ->
                if (reader.plaintextLength == 0L) {
                    reader.verifyEmptyFinalChunkIfNeeded()
                } else {
                    var offset = 0L
                    while (offset < reader.plaintextLength) {
                        if (isCancelled()) throw CancellationException("Operazione annullata.")
                        val read = reader.readAt(offset, buf, 0, buf.size)
                        if (read <= 0) break
                        digest.update(buf, 0, read)
                        offset += read.toLong()
                    }
                }
            }
            digest.digest()
        } finally {
            Arrays.fill(buf, 0.toByte())
        }
    }

    class RandomAccessReader(file: File, masterKey: ByteArray) : Closeable {
        private val raf: RandomAccessFile
        private val header: Header
        private val fek: ByteArray
        private val secretKey: SecretKeySpec
        private val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        private val chunkCount: Long
        private val ciphertextChunkStride: Long
        private val expectedFileSize: Long

        // Bounded 8-chunk LRU cache + reusable scratch buffer to reduce re-decryption & GC churn during Media3 seeks.
        private val chunkCache = LinkedHashMap<Long, ByteArray>(16, 0.75f, true)
        private val scratchCipherBuffer: ByteArray
        private var closed = false

        val plaintextLength: Long
            get() = header.plaintextLength

        init {
            require(masterKey.size == VaultSession.KEY_SIZE_BYTES) {
                "Master key must be ${VaultSession.KEY_SIZE_BYTES} bytes."
            }
            raf = RandomAccessFile(file, "r")
            try {
                val fileSize = raf.length()
                if (fileSize < HEADER_SIZE + GCM_TAG_BYTES) {
                    throw EOFException("File cifrato troncato o non valido.")
                }
                val headerBytes = ByteArray(HEADER_SIZE)
                raf.seek(0L)
                raf.readFully(headerBytes)
                header = decodeHeader(headerBytes)

                val maxPlaintextPossible = fileSize - HEADER_SIZE.toLong() - GCM_TAG_BYTES.toLong()
                require(header.plaintextLength <= maxPlaintextPossible) {
                    "Lunghezza file cifrato non coerente con la dimensione su disco."
                }

                ciphertextChunkStride = header.chunkSize.toLong() + GCM_TAG_BYTES.toLong()
                if (header.plaintextLength == 0L) {
                    chunkCount = 1L
                    expectedFileSize = HEADER_SIZE.toLong() + GCM_TAG_BYTES.toLong()
                } else {
                    val padded = Math.addExact(header.plaintextLength, header.chunkSize.toLong() - 1L)
                    chunkCount = padded / header.chunkSize.toLong()
                    val fullChunks = chunkCount - 1L
                    val lastPlainLen = header.plaintextLength - Math.multiplyExact(fullChunks, header.chunkSize.toLong())
                    val fullChunksBytes = Math.multiplyExact(fullChunks, ciphertextChunkStride)
                    expectedFileSize = Math.addExact(
                        Math.addExact(HEADER_SIZE.toLong(), fullChunksBytes),
                        Math.addExact(lastPlainLen, GCM_TAG_BYTES.toLong())
                    )
                }

                if (fileSize != expectedFileSize) {
                    throw IllegalStateException("Dimensione file cifrato incoerente: attesa $expectedFileSize, trovata $fileSize.")
                }

                fek = deriveFileKey(masterKey, header.fileSalt)
                secretKey = SecretKeySpec(fek, "AES")
                scratchCipherBuffer = ByteArray(header.chunkSize + GCM_TAG_BYTES)
            } catch (t: Throwable) {
                raf.close()
                throw t
            }
        }

        internal fun verifyEmptyFinalChunkIfNeeded() {
            if (header.plaintextLength == 0L) {
                decryptChunk(0L)
            }
        }

        fun readAt(plaintextOffset: Long, dest: ByteArray, destOffset: Int, length: Int): Int {
            check(!closed) { "Reader già chiuso." }
            require(plaintextOffset >= 0L) { "Offset negativo: $plaintextOffset" }
            require(length >= 0) { "Lunghezza negativa: $length" }
            require(destOffset >= 0 && destOffset <= dest.size - length) {
                "Intervallo buffer di destinazione non valido."
            }
            if (length == 0) return 0
            if (plaintextOffset >= header.plaintextLength) return -1

            var currentOffset = plaintextOffset
            // Compare using Long first to prevent 32-bit overflow on files > 2.14 GB.
            var remaining = minOf(length.toLong(), header.plaintextLength - plaintextOffset).toInt()
            var totalCopied = 0

            while (remaining > 0) {
                val chunkIndex = currentOffset / header.chunkSize
                val offsetInChunk = (currentOffset % header.chunkSize).toInt()
                val plaintext = getChunkPlaintext(chunkIndex)
                val available = plaintext.size - offsetInChunk
                if (available <= 0) break

                val toCopy = remaining.coerceAtMost(available)
                System.arraycopy(plaintext, offsetInChunk, dest, destOffset + totalCopied, toCopy)
                currentOffset += toCopy
                totalCopied += toCopy
                remaining -= toCopy
            }

            return if (totalCopied == 0) -1 else totalCopied
        }

        private fun getChunkPlaintext(chunkIndex: Long): ByteArray {
            chunkCache[chunkIndex]?.let { return it }
            val decrypted = decryptChunk(chunkIndex)
            chunkCache[chunkIndex] = decrypted
            while (chunkCache.size > MAX_CACHED_CHUNKS) {
                val eldest = chunkCache.entries.iterator()
                if (eldest.hasNext()) {
                    val evicted = eldest.next().value
                    Arrays.fill(evicted, 0.toByte())
                    eldest.remove()
                }
            }
            return decrypted
        }

        private fun decryptChunk(chunkIndex: Long): ByteArray {
            require(chunkIndex in 0 until chunkCount) { "Indice blocco fuori intervallo: $chunkIndex" }
            val isFinal = (chunkIndex == chunkCount - 1L)
            val expectedPlainLen = if (header.plaintextLength == 0L) {
                0
            } else if (isFinal) {
                (header.plaintextLength - chunkIndex * header.chunkSize).toInt()
            } else {
                header.chunkSize
            }
            val cipherLen = expectedPlainLen + GCM_TAG_BYTES
            val filePos = HEADER_SIZE.toLong() + chunkIndex * ciphertextChunkStride

            raf.seek(filePos)
            raf.readFully(scratchCipherBuffer, 0, cipherLen)

            val nonce = buildNonce(header.noncePrefix, chunkIndex)
            val aad = buildAad(chunkIndex, isFinal)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(scratchCipherBuffer, 0, cipherLen)
        }

        override fun close() {
            if (closed) return
            closed = true
            for (cached in chunkCache.values) {
                Arrays.fill(cached, 0.toByte())
            }
            chunkCache.clear()
            Arrays.fill(scratchCipherBuffer, 0.toByte())
            Arrays.fill(fek, 0.toByte())
            raf.close()
        }
    }

    private const val MAX_CACHED_CHUNKS = 8

    private fun deriveFileKey(masterKey: ByteArray, fileSalt: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(masterKey, "HmacSHA256"))
        mac.update(fileSalt)
        mac.update(FEK_DOMAIN)
        return mac.doFinal()
    }

    private fun encodeHeader(
        chunkSize: Int,
        plaintextLength: Long,
        fileSalt: ByteArray,
        noncePrefix: ByteArray
    ): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE)
        buf.put(MAGIC)
        buf.putShort(VERSION)
        buf.putInt(chunkSize)
        buf.putLong(plaintextLength)
        buf.put(fileSalt)
        buf.put(noncePrefix)
        // Remaining 6 bytes stay zero (reserved).
        return buf.array()
    }

    private fun decodeHeader(bytes: ByteArray): Header {
        require(bytes.size == HEADER_SIZE) { "Intestazione non valida." }
        val buf = ByteBuffer.wrap(bytes)
        val magic = ByteArray(4)
        buf.get(magic)
        require(magic.contentEquals(MAGIC)) { "Formato file cifrato non riconosciuto." }

        val version = buf.short
        require(version == VERSION) { "Versione formato non supportata: $version" }

        val chunkSize = buf.int
        require(chunkSize in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) { "Dimensione blocco non valida: $chunkSize" }

        val plaintextLength = buf.long
        require(plaintextLength >= 0L) { "Lunghezza file non valida: $plaintextLength" }

        val fileSalt = ByteArray(FILE_SALT_SIZE)
        buf.get(fileSalt)

        val noncePrefix = ByteArray(NONCE_PREFIX_SIZE)
        buf.get(noncePrefix)

        val reserved = ByteArray(6)
        buf.get(reserved)
        require(reserved.all { it == 0.toByte() }) { "Byte riservati dell'intestazione non validi." }

        return Header(chunkSize, plaintextLength, fileSalt, noncePrefix)
    }

    private fun buildNonce(noncePrefix: ByteArray, chunkIndex: Long): ByteArray {
        val buf = ByteBuffer.allocate(NONCE_SIZE)
        buf.put(noncePrefix)
        buf.putLong(chunkIndex)
        return buf.array()
    }

    private fun buildAad(chunkIndex: Long, isFinal: Boolean): ByteArray {
        val buf = ByteBuffer.allocate(AAD_SIZE)
        buf.put(MAGIC)
        buf.putLong(chunkIndex)
        buf.put(if (isFinal) 1.toByte() else 0.toByte())
        return buf.array()
    }

    private fun readUpTo(input: InputStream, buffer: ByteArray, offset: Int, maxLen: Int): Int {
        var total = 0
        while (total < maxLen) {
            val read = input.read(buffer, offset + total, maxLen - total)
            if (read <= 0) break
            total += read
        }
        return total
    }
}
