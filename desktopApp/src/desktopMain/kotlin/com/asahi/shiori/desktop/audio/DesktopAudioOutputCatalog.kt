package com.asahi.shiori.desktop.audio

import com.asahi.shiori.playback.AudioOutputDevice
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Line
import javax.sound.sampled.Mixer
import javax.sound.sampled.SourceDataLine

/**
 * Raw output descriptor returned by a desktop audio backend query without opening any audio line.
 */
internal data class RawAudioOutputDescriptor(
    val name: String,
    val vendor: String = "",
    val description: String = "",
    val version: String = "",
    val supportsPlayback: Boolean = true,
    /**
     * Optional backend-native unique handle/key when available.
     * When absent, identity falls back to the canonical metadata tuple `(name, vendor, description, version)`
     * only if that tuple is non-empty and unique within the current query snapshot.
     */
    val backendKey: String? = null,
    val mixerInfo: Mixer.Info? = null
)

internal fun interface DesktopAudioOutputProvider {
    fun queryOutputs(): List<RawAudioOutputDescriptor>
}

/**
 * Java Sound output enumerator that inspects [Mixer] playback capabilities strictly through
 * non-intrusive metadata / `isLineSupported` queries without opening or claiming any audio line.
 */
internal object JavaSoundAudioOutputProvider : DesktopAudioOutputProvider {
    private val SOURCE_LINE_INFO = Line.Info(SourceDataLine::class.java)

    override fun queryOutputs(): List<RawAudioOutputDescriptor> {
        val mixerInfos = AudioSystem.getMixerInfo() ?: return emptyList()
        val result = ArrayList<RawAudioOutputDescriptor>(mixerInfos.size)
        for (info in mixerInfos) {
            val supportsPlayback = runCatching {
                val mixer = AudioSystem.getMixer(info)
                mixer.isLineSupported(SOURCE_LINE_INFO) ||
                    mixer.sourceLineInfo.any { SourceDataLine::class.java.isAssignableFrom(it.lineClass) }
            }.getOrDefault(false)
            result.add(
                RawAudioOutputDescriptor(
                    name = info.name.orEmpty(),
                    vendor = info.vendor.orEmpty(),
                    description = info.description.orEmpty(),
                    version = info.version.orEmpty(),
                    supportsPlayback = supportsPlayback,
                    backendKey = null,
                    mixerInfo = info
                )
            )
        }
        return result
    }
}

/**
 * Resolved desktop audio output entry pairing an opaque runtime-stable ID with its backend descriptor.
 */
internal data class ResolvedDesktopOutput(
    val device: AudioOutputDevice,
    val descriptor: RawAudioOutputDescriptor
)

internal data class DesktopAudioOutputCatalogSnapshot(
    val devices: List<AudioOutputDevice> = emptyList(),
    val resolvedById: Map<String, ResolvedDesktopOutput> = emptyMap(),
    val unidentifiableCount: Int = 0,
    val queryError: String? = null
)

/**
 * Thread-safe desktop audio output catalog backed by an injectable [DesktopAudioOutputProvider].
 *
 * Guarantees:
 * - Filters out input-only / non-playback mixers (`!supportsPlayback`).
 * - Assigns opaque runtime-stable IDs (`desktop-out-<N>`) independent of display name or list index,
 *   preserving the same ID across repeated refreshes, reorders, and remove/re-add cycles within one process.
 * - Distinguishes same-name devices whenever `backendKey` or `(vendor, description, version)` differs.
 * - Never guesses identity by list position: descriptors with empty identity or colliding identical
 *   metadata without a distinguishing `backendKey` are counted in `unidentifiableCount` and excluded
 *   from addressable `devices`.
 * - Handles missing sound cards and provider exceptions gracefully without crashing or opening audio lines.
 */
class DesktopAudioOutputCatalog internal constructor(
    private val provider: DesktopAudioOutputProvider = JavaSoundAudioOutputProvider
) {
    constructor() : this(JavaSoundAudioOutputProvider)

    private sealed interface IdentityKey {
        data class Backend(val key: String) : IdentityKey
        data class Metadata(
            val name: String,
            val vendor: String,
            val description: String,
            val version: String
        ) : IdentityKey
    }

    private val lock = Any()
    private val identityToId = LinkedHashMap<IdentityKey, String>()
    private var nextDeviceId: Long = 1L

    @Volatile
    private var lastSnapshot: DesktopAudioOutputCatalogSnapshot = DesktopAudioOutputCatalogSnapshot()

    internal val snapshot: DesktopAudioOutputCatalogSnapshot
        get() = lastSnapshot

    internal fun resolveById(id: String): ResolvedDesktopOutput? = lastSnapshot.resolvedById[id]

    internal fun refresh(): DesktopAudioOutputCatalogSnapshot {
        val rawDescriptors = try {
            provider.queryOutputs()
        } catch (t: Throwable) {
            val failed = DesktopAudioOutputCatalogSnapshot(
                devices = emptyList(),
                resolvedById = emptyMap(),
                unidentifiableCount = 0,
                queryError = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
            )
            lastSnapshot = failed
            return failed
        }

        val playable = rawDescriptors.filter { it.supportsPlayback }
        val candidateKeys = ArrayList<IdentityKey?>(playable.size)
        val keyCounts = HashMap<IdentityKey, Int>(playable.size * 2)

        for (raw in playable) {
            val key = buildIdentityKey(raw)
            candidateKeys.add(key)
            if (key != null) {
                keyCounts[key] = (keyCounts[key] ?: 0) + 1
            }
        }

        val devices = ArrayList<AudioOutputDevice>(playable.size)
        val resolvedById = LinkedHashMap<String, ResolvedDesktopOutput>(playable.size)
        var unidentifiable = 0

        synchronized(lock) {
            for (i in playable.indices) {
                val raw = playable[i]
                val key = candidateKeys[i]
                if (key == null || (keyCounts[key] ?: 0) > 1) {
                    // Cannot establish a stable identity without guessing by list position.
                    unidentifiable++
                    continue
                }
                val id = identityToId.getOrPut(key) {
                    val assigned = "desktop-out-$nextDeviceId"
                    nextDeviceId += 1L
                    assigned
                }
                val displayName = raw.name.trim().ifEmpty {
                    raw.description.trim().ifEmpty { id }
                }
                val device = AudioOutputDevice(id = id, name = displayName)
                devices.add(device)
                resolvedById[id] = ResolvedDesktopOutput(device = device, descriptor = raw)
            }
        }

        val updated = DesktopAudioOutputCatalogSnapshot(
            devices = devices,
            resolvedById = resolvedById,
            unidentifiableCount = unidentifiable,
            queryError = null
        )
        lastSnapshot = updated
        return updated
    }

    private fun buildIdentityKey(raw: RawAudioOutputDescriptor): IdentityKey? {
        val explicitKey = raw.backendKey?.trim()?.takeIf { it.isNotEmpty() }
        if (explicitKey != null) {
            return IdentityKey.Backend(explicitKey)
        }
        val normName = raw.name.trim()
        val normVendor = raw.vendor.trim()
        val normDesc = raw.description.trim()
        val normVersion = raw.version.trim()
        if (normName.isEmpty() && normVendor.isEmpty() && normDesc.isEmpty() && normVersion.isEmpty()) {
            return null
        }
        return IdentityKey.Metadata(
            name = normName,
            vendor = normVendor,
            description = normDesc,
            version = normVersion
        )
    }
}
