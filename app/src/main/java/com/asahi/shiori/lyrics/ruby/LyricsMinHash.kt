package com.asahi.shiori.lyrics.ruby

/**
 * 32-dim 3-gram FNV-1a MinHash for Japanese lyric lines.
 *
 * Bit-identical with `scripts/minhash.py` in `0nnn/shiori-ruby-dict`.
 * Computes an irreversible 128-byte fingerprint solely from folded Japanese lines so copyrighted
 * lyric text never needs to be stored or transmitted.
 */
object LyricsMinHash {

    const val NUM_HASHES = 32
    const val MIN_SHINGLES = 6

    private const val FNV_OFFSET_32: UInt = 0x811C9DC5u
    private const val FNV_PRIME_32: UInt = 0x01000193u

    private val PERM_A = uintArrayOf(
        0x27D4EB2Du, 0x85EBCA6Bu, 0xC2B2AE35u, 0x165667B1u,
        0x9E3779B1u, 0x7FEB352Du, 0x846CA68Bu, 0x45D9F3B1u,
        0x119DE1F3u, 0x5BD1E995u, 0xCC9E2D51u, 0x1B873593u,
        0xB5297A4Du, 0x68E31DA5u, 0x1B56C4E9u, 0x2C1B3C6Du,
        0x297A2D39u, 0x75A3D4C5u, 0xA511E9B3u, 0x63D83595u,
        0xD8163841u, 0x94D049BBu, 0xBF58476Du, 0x369DEA0Fu,
        0xF1C5A3B7u, 0x4CF5AD43u, 0xE7037ED1u, 0x8A5CD789u,
        0x3C6EF373u, 0xA54FF53Bu, 0x510E527Fu, 0x9B05688Du
    )

    private val PERM_B = uintArrayOf(
        0x1B873593u, 0x9E3779B9u, 0x243F6A88u, 0x85A308D3u,
        0x13198A2Eu, 0x03707344u, 0xA4093822u, 0x299F31D0u,
        0x082EFA98u, 0xEC4E6C89u, 0x452821E6u, 0x38D01377u,
        0xBE5466CFu, 0x34E90C6Cu, 0xC0AC29B7u, 0xC97C50DDu,
        0x3F84D5B5u, 0xB5470917u, 0x9216D5D9u, 0x8979FB1Bu,
        0xD1310BA6u, 0x98DFB5ACu, 0x2FFD72DBu, 0xD01ADFB7u,
        0xB8E1AFEDu, 0x6A267E96u, 0xBA7C9045u, 0xF12C7F99u,
        0x24A19947u, 0xB3916CF7u, 0x0801F2E2u, 0x858EFC16u
    )

    fun fnv1a32(text: String): UInt {
        val bytes = text.toByteArray(Charsets.UTF_8)
        var h = FNV_OFFSET_32
        for (b in bytes) {
            h = h xor (b.toInt() and 0xFF).toUInt()
            h *= FNV_PRIME_32
        }
        return h
    }

    fun compute(lines: List<String>): IntArray? {
        val shingles = HashSet<String>(128)
        for (line in lines) {
            var hasKana = false
            for (i in line.indices) {
                if (CjkVariantFolder.isKana(line[i])) {
                    hasKana = true
                    break
                }
            }
            if (!hasKana) continue
            val folded = CjkVariantFolder.foldForFingerprint(line)
            if (folded.length < 3) continue
            for (i in 0..folded.length - 3) {
                shingles.add(folded.substring(i, i + 3))
            }
        }
        if (shingles.size < MIN_SHINGLES) return null

        val sig = UIntArray(NUM_HASHES) { UInt.MAX_VALUE }
        for (sh in shingles) {
            val h = fnv1a32(sh)
            for (k in 0 until NUM_HASHES) {
                val v = PERM_A[k] * h + PERM_B[k]
                if (v < sig[k]) {
                    sig[k] = v
                }
            }
        }
        return IntArray(NUM_HASHES) { sig[it].toInt() }
    }

    fun encodeHex(sig: IntArray): String {
        val sb = StringBuilder(NUM_HASHES * 8)
        for (v in sig) {
            val hex = v.toUInt().toString(16)
            for (pad in hex.length until 8) sb.append('0')
            sb.append(hex)
        }
        return sb.toString()
    }

    fun decodeHex(hex: String?): IntArray? {
        val s = hex?.trim()?.lowercase() ?: return null
        if (s.length != NUM_HASHES * 8) return null
        val out = IntArray(NUM_HASHES)
        for (k in 0 until NUM_HASHES) {
            val chunk = s.substring(k * 8, k * 8 + 8)
            val parsed = chunk.toUIntOrNull(16) ?: return null
            out[k] = parsed.toInt()
        }
        return out
    }

    fun jaccardSimilarity(a: IntArray, b: IntArray): Float {
        if (a.size != NUM_HASHES || b.size != NUM_HASHES) return 0f
        var matches = 0
        for (k in 0 until NUM_HASHES) {
            if (a[k] == b[k]) matches++
        }
        return matches.toFloat() / NUM_HASHES.toFloat()
    }
}
