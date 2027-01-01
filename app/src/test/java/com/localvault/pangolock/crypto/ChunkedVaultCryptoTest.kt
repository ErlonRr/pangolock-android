package com.localvault.pangolock.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.SecureRandom
import java.util.concurrent.CancellationException
import javax.crypto.AEADBadTagException

class ChunkedVaultCryptoTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val random = SecureRandom()

    private fun randomKey(): ByteArray = ByteArray(VaultSession.KEY_SIZE_BYTES).also { random.nextBytes(it) }

    private fun randomBytes(size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    @Test
    fun roundTrip_zeroBytes_small_exactChunk_multiChunk() {
        val key = randomKey()
        val sizes = listOf(0, 123, ChunkedVaultCrypto.DEFAULT_CHUNK_SIZE, 200_000)

        for (size in sizes) {
            val original = randomBytes(size)
            val encryptedFile = File(tempFolder.root, "sample_$size.fcv")
            val written = ChunkedVaultCrypto.encryptStream(
                input = ByteArrayInputStream(original),
                outputFile = encryptedFile,
                masterKey = key
            )
            assertEquals("Plaintext length mismatch for size=$size", size.toLong(), written)

            val decrypted = ChunkedVaultCrypto.decryptToBytes(encryptedFile, key)
            assertArrayEquals("Round-trip mismatch for size=$size", original, decrypted)
        }
    }

    @Test
    fun randomAccessSeek_acrossChunkBoundaries_matchesPlaintext() {
        val key = randomKey()
        val original = randomBytes(200_000)
        val encryptedFile = File(tempFolder.root, "seek_test.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), encryptedFile, key)

        ChunkedVaultCrypto.RandomAccessReader(encryptedFile, key).use { reader ->
            assertEquals(original.size.toLong(), reader.plaintextLength)

            val probes = listOf(
                0 to 500,
                65_500 to 100,       // Crosses chunk 0 -> chunk 1 boundary
                65_536 to 4096,      // Starts right on chunk 1 boundary
                131_000 to 70_000,   // Spans chunk 1 -> chunk 2 -> chunk 3 -> EOF
                199_990 to 10,       // Tail of final chunk
                12_345 to 3000       // Backward seek to chunk 0
            )

            for ((offset, requestedLen) in probes) {
                val dest = ByteArray(requestedLen)
                val read = reader.readAt(offset.toLong(), dest, 0, requestedLen)
                val expectedLen = minOf(requestedLen, original.size - offset)
                assertEquals("Unexpected read length at offset=$offset", expectedLen, read)
                assertArrayEquals(
                    "Mismatch at offset=$offset len=$expectedLen",
                    original.copyOfRange(offset, offset + expectedLen),
                    dest.copyOfRange(0, expectedLen)
                )
            }

            // EOF probe
            assertEquals(-1, reader.readAt(original.size.toLong(), ByteArray(16), 0, 16))
        }
    }

    @Test
    fun tamperingCiphertextByte_throwsAeadBadTagException() {
        val key = randomKey()
        val original = randomBytes(100_000)
        val encryptedFile = File(tempFolder.root, "tamper.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), encryptedFile, key)

        // Flip 1 byte inside chunk 0 ciphertext (header is 44 bytes).
        RandomAccessFile(encryptedFile, "rw").use { raf ->
            raf.seek(60L)
            val b = raf.readByte()
            raf.seek(60L)
            raf.writeByte((b.toInt() xor 0x01))
        }

        assertThrows(AEADBadTagException::class.java) {
            ChunkedVaultCrypto.decryptToBytes(encryptedFile, key)
        }
    }

    @Test
    fun truncation_throwsException() {
        val key = randomKey()
        val original = randomBytes(100_000)
        val encryptedFile = File(tempFolder.root, "truncated.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), encryptedFile, key)

        // Drop the last 20 bytes.
        RandomAccessFile(encryptedFile, "rw").use { raf ->
            raf.setLength(raf.length() - 20L)
        }

        assertThrows(IllegalArgumentException::class.java) {
            ChunkedVaultCrypto.decryptToBytes(encryptedFile, key)
        }
    }

    @Test
    fun wrongMasterKey_throwsAeadBadTagException() {
        val key = randomKey()
        val wrongKey = randomKey()
        val original = randomBytes(1024)
        val encryptedFile = File(tempFolder.root, "wrong_key.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), encryptedFile, key)

        assertThrows(AEADBadTagException::class.java) {
            ChunkedVaultCrypto.decryptToBytes(encryptedFile, wrongKey)
        }
    }

    @Test
    fun encryptBytes_overwritesExistingFileCleanly() {
        val key = randomKey()
        val target = File(tempFolder.root, "index.enc")
        val first = "prima versione dell'indice".toByteArray(Charsets.UTF_8)
        val second = "seconda versione dell'indice più lunga 1234567890".toByteArray(Charsets.UTF_8)

        ChunkedVaultCrypto.encryptBytes(first, target, key)
        assertArrayEquals(first, ChunkedVaultCrypto.decryptToBytes(target, key))

        ChunkedVaultCrypto.encryptBytes(second, target, key)
        assertArrayEquals(second, ChunkedVaultCrypto.decryptToBytes(target, key))
    }

    @Test
    fun decryptStream_roundTrip_and_cancellation() {
        val key = randomKey()
        val sizes = listOf(0, 123, ChunkedVaultCrypto.DEFAULT_CHUNK_SIZE, 200_000)

        for (size in sizes) {
            val original = randomBytes(size)
            val encryptedFile = File(tempFolder.root, "stream_$size.fcv")
            ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), encryptedFile, key)

            val out = ByteArrayOutputStream()
            val written = ChunkedVaultCrypto.decryptStream(encryptedFile, out, key)
            assertEquals(size.toLong(), written)
            assertArrayEquals(original, out.toByteArray())
        }

        // Verify mid-stream cancellation throws CancellationException promptly.
        val bigFile = File(tempFolder.root, "stream_cancel.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(randomBytes(200_000)), bigFile, key)
        var checks = 0
        assertThrows(CancellationException::class.java) {
            ChunkedVaultCrypto.decryptStream(
                inputFile = bigFile,
                output = ByteArrayOutputStream(),
                masterKey = key,
                isCancelled = {
                    checks += 1
                    checks >= 2
                }
            )
        }
    }

    @Test
    fun headerValidation_rejectsOverflowLength_and_nonzeroReservedBytes() {
        val key = randomKey()
        val encryptedFile = File(tempFolder.root, "bad_header.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(randomBytes(128)), encryptedFile, key)

        // Flip reserved byte at offset 40 -> must be rejected.
        RandomAccessFile(encryptedFile, "rw").use { raf ->
            raf.seek(40L)
            raf.writeByte(0x01)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ChunkedVaultCrypto.decryptToBytes(encryptedFile, key)
        }

        // Restore reserved byte and inject near-Long.MAX_VALUE plaintextLength -> must be rejected before overflow.
        RandomAccessFile(encryptedFile, "rw").use { raf ->
            raf.seek(40L)
            raf.writeByte(0x00)
            raf.seek(10L)
            raf.writeLong(Long.MAX_VALUE - 10L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ChunkedVaultCrypto.decryptToBytes(encryptedFile, key)
        }
    }

    @Test
    fun readAt_rejectsNegativeLength() {
        val key = randomKey()
        val encryptedFile = File(tempFolder.root, "neg_len.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(randomBytes(256)), encryptedFile, key)

        ChunkedVaultCrypto.RandomAccessReader(encryptedFile, key).use { reader ->
            assertThrows(IllegalArgumentException::class.java) {
                reader.readAt(0L, ByteArray(16), 0, -4)
            }
        }
    }

    @Test
    fun verifyFileIntegrity_andStreamIntegrity_detectTamperAndTruncation() {
        val key = randomKey()
        val original = randomBytes(150_000)
        val encryptedFile = File(tempFolder.root, "verify.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), encryptedFile, key)

        assertEquals(true, ChunkedVaultCrypto.verifyFileIntegrity(encryptedFile, key))
        encryptedFile.inputStream().use { ins ->
            assertEquals(true, ChunkedVaultCrypto.verifyInputStreamIntegrity(ins, key))
        }
        assertEquals(
            encryptedFile.length(),
            ChunkedVaultCrypto.estimateEncryptedFileSize(original.size.toLong())
        )

        // Flip 1 byte in chunk 1
        RandomAccessFile(encryptedFile, "rw").use { raf ->
            raf.seek(70_000L)
            val b = raf.readByte()
            raf.seek(70_000L)
            raf.writeByte(b.toInt() xor 0xFF)
        }
        assertEquals(false, ChunkedVaultCrypto.verifyFileIntegrity(encryptedFile, key))
        encryptedFile.inputStream().use { ins ->
            assertEquals(false, ChunkedVaultCrypto.verifyInputStreamIntegrity(ins, key))
        }
    }

    @Test
    fun computePlaintextSha256_matchesIdenticalPayloadsWithDifferentSalts() {
        val key = randomKey()
        val original = randomBytes(140_000)
        val f1 = File(tempFolder.root, "dup1.fcv")
        val f2 = File(tempFolder.root, "dup2.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), f1, key)
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), f2, key)
        val h1 = ChunkedVaultCrypto.computePlaintextSha256(f1, key)
        val h2 = ChunkedVaultCrypto.computePlaintextSha256(f2, key)
        assertArrayEquals(h1, h2)
    }

    @Test
    fun lruCache_randomAccessAcrossMoreThan8Chunks_returnsExactBytes() {
        val key = randomKey()
        val original = randomBytes(ChunkedVaultCrypto.DEFAULT_CHUNK_SIZE * 11 + 500)
        val f = File(tempFolder.root, "lru12.fcv")
        ChunkedVaultCrypto.encryptStream(ByteArrayInputStream(original), f, key)
        ChunkedVaultCrypto.RandomAccessReader(f, key).use { reader ->
            val buf = ByteArray(1024)
            for (chunkIdx in listOf(0, 10, 3, 9, 1, 7, 11, 2, 0, 8, 5)) {
                val offset = chunkIdx * ChunkedVaultCrypto.DEFAULT_CHUNK_SIZE
                val read = reader.readAt(offset.toLong(), buf, 0, buf.size)
                val expectedLen = minOf(buf.size, original.size - offset)
                assertEquals(expectedLen, read)
                assertArrayEquals(
                    original.copyOfRange(offset, offset + expectedLen),
                    buf.copyOfRange(0, expectedLen)
                )
            }
        }
    }
}
