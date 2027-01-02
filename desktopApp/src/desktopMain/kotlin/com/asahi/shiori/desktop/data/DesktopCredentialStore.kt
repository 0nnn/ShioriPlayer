package com.asahi.shiori.desktop.data

import com.asahi.shiori.domain.port.CredentialSaveOutcome
import com.asahi.shiori.domain.port.CredentialStore
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit

internal interface DesktopCredentialBackend {
    val isAvailable: Boolean
    fun read(key: String): String?
    fun writeVerified(key: String, value: String): Boolean
}

/**
 * OS-backed desktop [CredentialStore] with verified read-back and explicit session-only fallback:
 * - Windows: Credential Manager (`Advapi32` `CredWriteW` / `CredReadW` / `CredDeleteW` / `CredFree`).
 * - Linux: Freedesktop Secret Service via `secret-tool` (secret passed exclusively via stdin).
 * - Other / unavailable / failed read-back: in-memory session storage reporting [CredentialSaveOutcome.SESSION_ONLY].
 */
class DesktopCredentialStore internal constructor(
    private val backend: DesktopCredentialBackend
) : CredentialStore {

    constructor() : this(createDefaultBackend())

    private val lock = Any()
    private val sessionOverrides = LinkedHashMap<String, String?>()
    @Volatile
    private var degradedToSessionOnly: Boolean = false

    override val isPersistentAvailable: Boolean
        get() = backend.isAvailable && !degradedToSessionOnly

    override fun readSecret(key: String): String? {
        synchronized(lock) {
            if (sessionOverrides.containsKey(key)) {
                return sessionOverrides[key]?.takeIf { it.isNotEmpty() }
            }
        }
        if (!backend.isAvailable) return null
        return runCatching { backend.read(key) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    override fun writeSecretVerified(key: String, value: String): CredentialSaveOutcome {
        if (backend.isAvailable) {
            val verified = runCatching { backend.writeVerified(key, value) }.getOrDefault(false)
            if (verified) {
                synchronized(lock) {
                    sessionOverrides.remove(key)
                    degradedToSessionOnly = false
                }
                return CredentialSaveOutcome.PERSISTED_VERIFIED
            }
        }
        synchronized(lock) {
            sessionOverrides[key] = value.ifEmpty { null }
            degradedToSessionOnly = true
        }
        return CredentialSaveOutcome.SESSION_ONLY
    }

    companion object {
        private fun createDefaultBackend(): DesktopCredentialBackend = when {
            DesktopAppPaths.isWindows -> Win32CredentialVault()
            DesktopAppPaths.isLinux -> LinuxSecretToolVault()
            else -> UnavailableCredentialVault
        }
    }
}

private object UnavailableCredentialVault : DesktopCredentialBackend {
    override val isAvailable: Boolean = false
    override fun read(key: String): String? = null
    override fun writeVerified(key: String, value: String): Boolean = false
}

internal class Win32CredentialVault : DesktopCredentialBackend {
    private val library: Advapi32CredLib? by lazy {
        runCatching { Advapi32CredLib.INSTANCE }.getOrNull()
    }

    override val isAvailable: Boolean
        get() = library != null

    override fun read(key: String): String? {
        val lib = library ?: return null
        val target = WString(targetNameFor(key))
        val outPtr = PointerByReference()
        val ok = lib.CredReadW(target, CRED_TYPE_GENERIC, 0, outPtr)
        if (!ok) return null
        val credPtr = outPtr.value ?: return null
        return try {
            val cred = Win32Credential(credPtr)
            cred.read()
            val blobSize = cred.credentialBlobSize
            val blobPtr = cred.credentialBlob
            if (blobSize <= 0 || blobSize > MAX_CREDENTIAL_BLOB_BYTES || blobPtr == null) {
                null
            } else {
                val bytes = blobPtr.getByteArray(0L, blobSize)
                try {
                    String(bytes, Charsets.UTF_8)
                } finally {
                    bytes.fill(0)
                }
            }
        } finally {
            lib.CredFree(credPtr)
        }
    }

    override fun writeVerified(key: String, value: String): Boolean {
        val lib = library ?: return false
        val target = targetNameFor(key)
        if (value.isEmpty()) {
            if (read(key) == null) return true
            lib.CredDeleteW(WString(target), CRED_TYPE_GENERIC, 0)
            return read(key) == null
        }

        val blobBytes = value.toByteArray(Charsets.UTF_8)
        if (blobBytes.size > MAX_CREDENTIAL_BLOB_BYTES) {
            blobBytes.fill(0)
            return false
        }
        val blobMemory = Memory(blobBytes.size.toLong())
        try {
            blobMemory.write(0L, blobBytes, 0, blobBytes.size)
            val credential = Win32Credential().apply {
                flags = 0
                type = CRED_TYPE_GENERIC
                targetName = WString(target)
                comment = WString("Shiori Music Player credential")
                credentialBlobSize = blobBytes.size
                credentialBlob = blobMemory
                persist = CRED_PERSIST_LOCAL_MACHINE
                userName = WString("shiori")
            }
            if (!lib.CredWriteW(credential, 0)) {
                return false
            }
        } finally {
            blobMemory.clear(blobBytes.size.toLong())
            blobBytes.fill(0)
        }
        return read(key) == value
    }

    private fun targetNameFor(key: String): String = "ShioriPlayer/$key"

    companion object {
        private const val CRED_TYPE_GENERIC = 1
        private const val CRED_PERSIST_LOCAL_MACHINE = 2
        private const val MAX_CREDENTIAL_BLOB_BYTES = 2560
    }
}

@Structure.FieldOrder(
    "flags",
    "type",
    "targetName",
    "comment",
    "lastWrittenLow",
    "lastWrittenHigh",
    "credentialBlobSize",
    "credentialBlob",
    "persist",
    "attributeCount",
    "attributes",
    "targetAlias",
    "userName"
)
open class Win32Credential() : Structure() {
    @JvmField var flags: Int = 0
    @JvmField var type: Int = 0
    @JvmField var targetName: WString? = null
    @JvmField var comment: WString? = null
    @JvmField var lastWrittenLow: Int = 0
    @JvmField var lastWrittenHigh: Int = 0
    @JvmField var credentialBlobSize: Int = 0
    @JvmField var credentialBlob: Pointer? = null
    @JvmField var persist: Int = 0
    @JvmField var attributeCount: Int = 0
    @JvmField var attributes: Pointer? = null
    @JvmField var targetAlias: WString? = null
    @JvmField var userName: WString? = null

    constructor(pointer: Pointer) : this() {
        useMemory(pointer)
    }
}

internal interface Advapi32CredLib : StdCallLibrary {
    fun CredWriteW(credential: Win32Credential, flags: Int): Boolean
    fun CredReadW(targetName: WString, type: Int, reservedFlag: Int, credential: PointerByReference): Boolean
    fun CredDeleteW(targetName: WString, type: Int, flags: Int): Boolean
    fun CredFree(buffer: Pointer)

    companion object {
        val INSTANCE: Advapi32CredLib by lazy {
            Native.load("Advapi32", Advapi32CredLib::class.java)
        }
    }
}

internal class LinuxSecretToolVault(
    private val timeoutMs: Long = 3_000L
) : DesktopCredentialBackend {

    private val executablePath: String? by lazy { findExecutable("secret-tool") }

    override val isAvailable: Boolean
        get() = executablePath != null && !System.getenv("DBUS_SESSION_BUS_ADDRESS").isNullOrBlank()

    override fun read(key: String): String? {
        val exe = executablePath ?: return null
        val (exitCode, stdout) = runProcess(
            command = listOf(exe, "lookup", "service", SERVICE_NAME, "key", key),
            stdinBytes = null
        ) ?: return null
        if (exitCode != 0) return null
        return stdout.removeSuffix("\n").removeSuffix("\r").takeIf { it.isNotEmpty() }
    }

    override fun writeVerified(key: String, value: String): Boolean {
        val exe = executablePath ?: return false
        if (value.isEmpty()) {
            if (read(key) == null) return true
            val (exitCode, _) = runProcess(
                command = listOf(exe, "clear", "service", SERVICE_NAME, "key", key),
                stdinBytes = null
            ) ?: return false
            if (exitCode != 0) return false
            return read(key) == null
        }

        val secretBytes = value.toByteArray(Charsets.UTF_8)
        val result = try {
            runProcess(
                command = listOf(exe, "store", "--label=Shiori $key", "service", SERVICE_NAME, "key", key),
                stdinBytes = secretBytes
            )
        } finally {
            secretBytes.fill(0)
        } ?: return false

        if (result.first != 0) return false
        return read(key) == value
    }

    private fun runProcess(command: List<String>, stdinBytes: ByteArray?): Pair<Int, String>? {
        val process = runCatching {
            ProcessBuilder(command)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        }.getOrNull() ?: return null

        val outputBuffer = ByteArrayOutputStream()
        val readerThread = Thread {
            runCatching {
                process.inputStream.use { input ->
                    val chunk = ByteArray(1024)
                    var total = 0
                    while (true) {
                        val read = input.read(chunk)
                        if (read <= 0) break
                        val allowed = (MAX_OUTPUT_BYTES - total).coerceAtLeast(0)
                        if (allowed > 0) {
                            outputBuffer.write(chunk, 0, minOf(read, allowed))
                            total += minOf(read, allowed)
                        }
                    }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }

        return try {
            runCatching {
                process.outputStream.use { out ->
                    if (stdinBytes != null && stdinBytes.isNotEmpty()) {
                        out.write(stdinBytes)
                        out.flush()
                    }
                }
            }
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(250L)
                return null
            }
            readerThread.join(500L)
            process.exitValue() to String(outputBuffer.toByteArray(), Charsets.UTF_8)
        } catch (_: Throwable) {
            process.destroyForcibly()
            null
        }
    }

    private fun findExecutable(name: String): String? {
        val pathEnv = System.getenv("PATH").orEmpty()
        for (dir in pathEnv.split(File.pathSeparatorChar)) {
            if (dir.isBlank()) continue
            val candidate = File(dir, name)
            if (candidate.isFile && candidate.canExecute()) {
                return candidate.absolutePath
            }
        }
        return null
    }

    companion object {
        private const val SERVICE_NAME = "com.asahi.shiori"
        private const val MAX_OUTPUT_BYTES = 16 * 1024
    }
}
