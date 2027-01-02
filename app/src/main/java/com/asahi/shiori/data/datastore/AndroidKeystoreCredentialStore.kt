package com.asahi.shiori.data.datastore

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.asahi.shiori.domain.port.CredentialSaveOutcome
import com.asahi.shiori.domain.port.CredentialStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android KeyStore-backed [CredentialStore] storing AES-256-GCM encrypted secrets inside
 * `context.noBackupFilesDir`, with verified decrypt read-back and explicit session-only fallback.
 */
@Singleton
class AndroidKeystoreCredentialStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) : CredentialStore {

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private val storeFile: File
        get() = File(context.noBackupFilesDir, STORE_FILE_NAME)

    private val sessionOverrides = LinkedHashMap<String, String?>()
    @Volatile
    private var degradedToSessionOnly: Boolean = false

    override val isPersistentAvailable: Boolean
        get() = !degradedToSessionOnly && runCatching { getOrCreateSecretKey() }.isSuccess

    override fun readSecret(key: String): String? {
        synchronized(lock) {
            if (sessionOverrides.containsKey(key)) {
                return sessionOverrides[key]?.takeIf { it.isNotEmpty() }
            }
            return readPersistentLocked(key)
        }
    }

    override fun writeSecretVerified(key: String, value: String): CredentialSaveOutcome {
        synchronized(lock) {
            val persisted = runCatching { writePersistentAndVerifyLocked(key, value) }.getOrDefault(false)
            if (persisted) {
                sessionOverrides.remove(key)
                degradedToSessionOnly = false
                return CredentialSaveOutcome.PERSISTED_VERIFIED
            }
            sessionOverrides[key] = value.ifEmpty { null }
            degradedToSessionOnly = true
            return CredentialSaveOutcome.SESSION_ONLY
        }
    }

    private fun readPersistentLocked(key: String): String? {
        val entries = readEncryptedMapLocked() ?: return null
        val encoded = entries[key] ?: return null
        return runCatching { decrypt(encoded) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun writePersistentAndVerifyLocked(key: String, value: String): Boolean {
        val current = readEncryptedMapLocked()?.toMutableMap() ?: LinkedHashMap()
        if (value.isEmpty()) {
            current.remove(key)
            if (current.isEmpty()) {
                val target = storeFile
                if (target.exists() && !target.delete()) {
                    return false
                }
            } else {
                writeEncryptedMapLocked(current)
            }
            return readPersistentLocked(key) == null
        }

        current[key] = encrypt(value)
        writeEncryptedMapLocked(current)
        return readPersistentLocked(key) == value
    }

    private fun readEncryptedMapLocked(): Map<String, String>? {
        val target = storeFile
        if (!target.isFile) return null
        val raw = runCatching { target.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrNull()
    }

    private fun writeEncryptedMapLocked(entries: Map<String, String>) {
        val targetPath = storeFile.toPath().toAbsolutePath()
        val parent = targetPath.parent ?: return
        Files.createDirectories(parent)
        val tmp = Files.createTempFile(parent, "shiori_credentials", ".tmp")
        try {
            val payload = json.encodeToString(entries)
            Files.write(tmp, payload.toByteArray(Charsets.UTF_8))
            try {
                Files.move(tmp, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, targetPath, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    private fun encrypt(plaintext: String): String {
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val plainBytes = plaintext.toByteArray(Charsets.UTF_8)
        val cipherBytes = try {
            cipher.doFinal(plainBytes)
        } finally {
            plainBytes.fill(0)
        }
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > GCM_IV_LENGTH_BYTES) { "Invalid encrypted credential payload" }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return try {
            String(plainBytes, Charsets.UTF_8)
        } finally {
            plainBytes.fill(0)
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        const val STORE_FILE_NAME = "shiori_credentials.json"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "shiori_credential_master_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}
