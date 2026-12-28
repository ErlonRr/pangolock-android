package com.localvault.pangolock.crypto

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class ResumeCheckpointPayload(
    val folderId: String?,
    val filterName: String,
    val isGlobalFilterScope: Boolean,
    val homeScrollIndex: Int,
    val viewerKind: String, // "NONE", "VIDEO", "IMAGE", "PDF", "DOC"
    val itemId: String?,
    val videoPositionMs: Long,
    val pdfPageIndex: Int,
    val docScrollIndex: Int,
    val docSheetIndex: Int
)

class SealedResumeCheckpoint(
    val ciphertext: ByteArray,
    val iv: ByteArray,
    val expiresAtElapsedMs: Long
)

/**
 * Ephemeral, RAM-only AES-256-GCM sealer for passive-lock resume checkpoints.
 *
 * Security invariants:
 * - Pure JVM binary encoding (no org.json dependency, zero disk persistence).
 * - Never includes plaintext vaultId, filenames, or search queries in the payload.
 * - Binds ciphertext to the owning vault via GCM AAD ("FCV1_RESUME:<vaultId>"), so unlocking
 *   a different vault (e.g., coerced Primary unlock after Hidden Vault screen-off) silently fails
 *   GCM authentication and discards the checkpoint.
 */
object ResumeCheckpointCrypto {
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val AAD_PREFIX = "FCV1_RESUME:"
    private const val FORMAT_VERSION: Byte = 1

    private val random = SecureRandom()

    fun seal(
        payload: ResumeCheckpointPayload,
        masterKey: ByteArray,
        vaultId: String,
        expiresAtElapsedMs: Long
    ): SealedResumeCheckpoint {
        require(masterKey.size == 32) { "Master key must be 256 bits." }
        val plaintext = encodePayload(payload)
        val iv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(masterKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            cipher.updateAAD((AAD_PREFIX + vaultId).toByteArray(Charsets.UTF_8))
            val ciphertext = cipher.doFinal(plaintext)
            SealedResumeCheckpoint(
                ciphertext = ciphertext,
                iv = iv,
                expiresAtElapsedMs = expiresAtElapsedMs
            )
        } finally {
            Arrays.fill(plaintext, 0.toByte())
        }
    }

    fun unseal(
        sealed: SealedResumeCheckpoint,
        masterKey: ByteArray,
        vaultId: String,
        nowElapsedMs: Long
    ): ResumeCheckpointPayload? {
        if (nowElapsedMs >= sealed.expiresAtElapsedMs) return null
        if (masterKey.size != 32 || sealed.iv.size != GCM_IV_BYTES || sealed.ciphertext.isEmpty()) {
            return null
        }
        var plaintext: ByteArray? = null
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(masterKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, sealed.iv)
            )
            cipher.updateAAD((AAD_PREFIX + vaultId).toByteArray(Charsets.UTF_8))
            plaintext = cipher.doFinal(sealed.ciphertext)
            decodePayload(plaintext)
        } catch (_: Throwable) {
            null
        } finally {
            plaintext?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    fun wipe(sealed: SealedResumeCheckpoint) {
        Arrays.fill(sealed.ciphertext, 0.toByte())
        Arrays.fill(sealed.iv, 0.toByte())
    }

    private fun encodePayload(p: ResumeCheckpointPayload): ByteArray {
        val baos = ByteArrayOutputStream(128)
        DataOutputStream(baos).use { out ->
            out.writeByte(FORMAT_VERSION.toInt())
            out.writeUTF(p.folderId.orEmpty())
            out.writeUTF(p.filterName)
            out.writeBoolean(p.isGlobalFilterScope)
            out.writeInt(p.homeScrollIndex.coerceAtLeast(0))
            out.writeUTF(p.viewerKind)
            out.writeUTF(p.itemId.orEmpty())
            out.writeLong(p.videoPositionMs.coerceAtLeast(0L))
            out.writeInt(p.pdfPageIndex.coerceAtLeast(0))
            out.writeInt(p.docScrollIndex.coerceAtLeast(0))
            out.writeInt(p.docSheetIndex.coerceAtLeast(0))
        }
        return baos.toByteArray()
    }

    private fun decodePayload(bytes: ByteArray): ResumeCheckpointPayload {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val version = input.readByte()
            require(version == FORMAT_VERSION) { "Unsupported checkpoint version." }
            val folderId = input.readUTF().takeIf { it.isNotEmpty() }
            val filterName = input.readUTF()
            val isGlobalFilterScope = input.readBoolean()
            val homeScrollIndex = input.readInt().coerceAtLeast(0)
            val viewerKind = input.readUTF()
            val itemId = input.readUTF().takeIf { it.isNotEmpty() }
            val videoPositionMs = input.readLong().coerceAtLeast(0L)
            val pdfPageIndex = input.readInt().coerceAtLeast(0)
            val docScrollIndex = input.readInt().coerceAtLeast(0)
            val docSheetIndex = input.readInt().coerceAtLeast(0)
            return ResumeCheckpointPayload(
                folderId = folderId,
                filterName = filterName,
                isGlobalFilterScope = isGlobalFilterScope,
                homeScrollIndex = homeScrollIndex,
                viewerKind = viewerKind,
                itemId = itemId,
                videoPositionMs = videoPositionMs,
                pdfPageIndex = pdfPageIndex,
                docScrollIndex = docScrollIndex,
                docSheetIndex = docSheetIndex
            )
        }
    }
}
