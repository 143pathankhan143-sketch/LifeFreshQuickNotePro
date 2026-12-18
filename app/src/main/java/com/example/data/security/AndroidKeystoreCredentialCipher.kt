package com.example.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Versioned envelope: fixed prefix + canonical Base64(12-byte IV || ciphertext || 16-byte GCM tag).
 * Format intentionally unchanged: values encrypted before the Keystore-IV change decrypt with the
 * same envelope (decrypt still reads the IV from the envelope). Never delete protected entries
 * when upgrading; the LFK1 format is the compatibility contract.
 */
internal object CredentialEnvelope {
    const val PREFIX = "LFK1:"
    private const val IV_SIZE = 12
    private const val TAG_SIZE = 16

    data class Value(val iv: ByteArray, val ciphertext: ByteArray)

    fun encode(iv: ByteArray, ciphertext: ByteArray): String {
        require(iv.size == IV_SIZE && ciphertext.size >= TAG_SIZE)
        return PREFIX + Base64.encodeToString(iv + ciphertext, Base64.NO_WRAP)
    }

    fun decode(value: String): Value {
        if (!value.startsWith(PREFIX)) throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        val encoded = value.substring(PREFIX.length)
        val bytes = try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        }
        if (bytes.size <= IV_SIZE + TAG_SIZE || Base64.encodeToString(bytes, Base64.NO_WRAP) != encoded) {
            throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        }
        return Value(bytes.copyOfRange(0, IV_SIZE), bytes.copyOfRange(IV_SIZE, bytes.size))
    }
}

/** API 24 compatible; the generated AES key never leaves Android Keystore. */
internal class AndroidKeystoreCredentialCipher(private val alias: String = ALIAS) : CredentialCipher {
    override fun encrypt(plaintext: String, aad: String, replaceInvalidated: Boolean): String = synchronized(keyLock) {
        try {
            encryptWithKey(plaintext, aad)
        } catch (e: Exception) {
            if (replaceInvalidated && isInvalidated(e)) {
                try {
                    keyStore().deleteEntry(alias)
                    encryptWithKey(plaintext, aad)
                } catch (retry: Exception) {
                    throw cryptoIssue(retry)
                }
            } else {
                throw cryptoIssue(e)
            }
        }
    }

    override fun decrypt(ciphertext: String, aad: String): String = synchronized(keyLock) {
        try {
            val envelope = CredentialEnvelope.decode(ciphertext)
            val key = keyStore().getKey(alias, null) as? SecretKey
                ?: throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, envelope.iv))
            cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(envelope.ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            throw cryptoIssue(e)
        }
    }

    private fun encryptWithKey(plaintext: String, aad: String): String {
        val key = keyStore().let { store ->
            if (store.containsAlias(alias)) {
                store.getKey(alias, null) as? SecretKey
                    ?: throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
            } else {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
                generator.init(
                    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .setUserAuthenticationRequired(false)
                        .build()
                )
                generator.generateKey()
                store.getKey(alias, null) as? SecretKey
                    ?: throw CredentialCipherException(CredentialIssue.STORAGE_UNAVAILABLE)
            }
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // Randomized encryption is mandatory (setRandomizedEncryptionRequired(true)); the
        // Keystore itself generates the GCM IV. Never supply a caller-generated IV.
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv ?: throw CredentialCipherException(CredentialIssue.STORAGE_UNAVAILABLE)
        return CredentialEnvelope.encode(iv, cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)))
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun isInvalidated(e: Exception): Boolean = e is KeyPermanentlyInvalidatedException ||
        e is UnrecoverableKeyException || e is InvalidKeyException ||
        (e is CredentialCipherException && e.issue == CredentialIssue.REENTER_REQUIRED)

    private fun cryptoIssue(e: Exception): Exception = when (e) {
        is CredentialCipherException -> e
        is KeyPermanentlyInvalidatedException, is UnrecoverableKeyException, is InvalidKeyException,
        is AEADBadTagException, is IllegalArgumentException -> CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        is GeneralSecurityException -> CredentialCipherException(CredentialIssue.STORAGE_UNAVAILABLE)
        else -> CredentialCipherException(CredentialIssue.STORAGE_UNAVAILABLE)
    }

    companion object {
        const val ALIAS = "lifefresh_byok_credentials_v1"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private val keyLock = Any()
    }
}
