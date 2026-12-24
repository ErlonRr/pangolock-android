package com.localvault.encryptedfiles.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.localvault.encryptedfiles.crypto.ChunkedVaultCrypto
import com.localvault.encryptedfiles.data.VaultRepository
import java.io.File
import java.io.IOException
import java.util.Arrays

/**
 * Custom Media3 DataSource that streams and decrypts FCV1 encrypted blobs strictly in RAM,
 * supporting O(1) arbitrary seek via [ChunkedVaultCrypto.RandomAccessReader].
 *
 * URI format: vault://<blobFileName>
 */
@UnstableApi
class EncryptedVaultDataSource(
    private val blobsDir: File,
    private val keyProvider: () -> ByteArray?
) : BaseDataSource(/* isNetwork = */ false) {

    private var uri: Uri? = null
    private var reader: ChunkedVaultCrypto.RandomAccessReader? = null
    private var position: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        val targetUri = dataSpec.uri
        if (targetUri.scheme != SCHEME) {
            throw IOException("Schema URI non supportato: ${targetUri.scheme}")
        }
        if (targetUri.query != null || targetUri.fragment != null || targetUri.userInfo != null) {
            throw IOException("Parametri URI non consentiti.")
        }
        val blobFileName = targetUri.host
        if (blobFileName.isNullOrBlank() || !VaultRepository.isValidBlobFileName(blobFileName)) {
            throw IOException("Nome blob cifrato non valido.")
        }

        val canonicalBlobsDir = blobsDir.canonicalFile
        val file = File(canonicalBlobsDir, blobFileName).canonicalFile
        if (file.parentFile != canonicalBlobsDir || !file.isFile) {
            throw IOException("File cifrato non trovato nel caveau.")
        }

        val keyCopy = keyProvider()
            ?: throw IOException("Caveau bloccato: chiave non disponibile.")

        uri = targetUri
        transferInitializing(dataSpec)

        val localReader = try {
            ChunkedVaultCrypto.RandomAccessReader(file, keyCopy)
        } finally {
            Arrays.fill(keyCopy, 0.toByte())
        }

        try {
            val totalLength = localReader.plaintextLength
            if (dataSpec.position !in 0L..totalLength) {
                throw IOException("Offset di seek non valido.")
            }
            position = dataSpec.position
            bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                dataSpec.length.coerceAtMost(totalLength - position)
            } else {
                totalLength - position
            }
            reader = localReader
            opened = true
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (t: Throwable) {
            localReader.close()
            throw if (t is IOException) t else IOException(t.message, t)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val activeReader = reader ?: return C.RESULT_END_OF_INPUT
        val toRead = length.toLong().coerceAtMost(bytesRemaining).toInt()
        val read = try {
            activeReader.readAt(position, buffer, offset, toRead)
        } catch (t: Throwable) {
            throw IOException("Errore di decifratura durante lo streaming: ${t.message}", t)
        }
        if (read == -1) {
            return C.RESULT_END_OF_INPUT
        }
        position += read.toLong()
        bytesRemaining -= read.toLong()
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            reader?.close()
        } finally {
            reader = null
            position = 0L
            bytesRemaining = 0L
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    class Factory(
        private val blobsDir: File,
        private val keyProvider: () -> ByteArray?
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = EncryptedVaultDataSource(blobsDir, keyProvider)
    }

    companion object {
        const val SCHEME = "vault"

        fun buildUri(blobFileName: String): Uri =
            Uri.Builder().scheme(SCHEME).authority(blobFileName).build()
    }
}
