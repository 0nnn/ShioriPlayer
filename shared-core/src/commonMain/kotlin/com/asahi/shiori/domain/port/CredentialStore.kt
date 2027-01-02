package com.asahi.shiori.domain.port

enum class CredentialSaveOutcome {
    PERSISTED_VERIFIED,
    SESSION_ONLY
}

/**
 * Platform credential storage abstraction keeping secrets out of plaintext settings files
 * and backups while explicitly distinguishing verified persistence from session-only fallback.
 */
interface CredentialStore {
    val isPersistentAvailable: Boolean

    fun readSecret(key: String): String?

    fun writeSecretVerified(key: String, value: String): CredentialSaveOutcome

    companion object {
        const val KEY_AI_API_KEY = "ai_api_key"
    }
}

/**
 * Process-lifetime in-memory credential store used when OS secure storage is unavailable.
 */
class InMemorySessionCredentialStore : CredentialStore {
    private val lock = Any()
    private val secrets = LinkedHashMap<String, String>()

    override val isPersistentAvailable: Boolean = false

    override fun readSecret(key: String): String? = synchronized(lock) {
        secrets[key]
    }

    override fun writeSecretVerified(key: String, value: String): CredentialSaveOutcome {
        synchronized(lock) {
            if (value.isEmpty()) {
                secrets.remove(key)
            } else {
                secrets[key] = value
            }
        }
        return CredentialSaveOutcome.SESSION_ONLY
    }
}
