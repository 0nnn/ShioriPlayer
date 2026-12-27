package com.asahi.shiori.lyrics.ruby

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

sealed interface StaticIndexFetchResult {
    data object NotModified : StaticIndexFetchResult
    data class Updated(val rawJson: String, val etag: String?) : StaticIndexFetchResult
    data object Failed : StaticIndexFetchResult
}

/**
 * Dual-mode HTTP client for Shiori Ruby Dictionary:
 * 1. Public GitHub static index (`{repoBaseUrl}/dist/index.min.json` + `{repoBaseUrl}/{entry.path}`) with ETag.
 * 2. Reserved centralized backend API (`POST {apiBaseUrl}/v1/ruby/match`) for future server deployment.
 */
@Singleton
class RubyDictClient @Inject constructor() {

    fun fetchStaticIndex(repoBaseUrl: String, cachedEtag: String?): StaticIndexFetchResult {
        val cleanBase = repoBaseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) return StaticIndexFetchResult.Failed
        val endpoint = "$cleanBase/dist/index.min.json"
        return try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (!cachedEtag.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", cachedEtag)
                }
            }
            try {
                when (conn.responseCode) {
                    HttpURLConnection.HTTP_NOT_MODIFIED -> StaticIndexFetchResult.NotModified
                    in 200..299 -> {
                        val body = conn.inputStream.use { stream ->
                            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                        }
                        StaticIndexFetchResult.Updated(
                            rawJson = body,
                            etag = conn.getHeaderField("ETag")
                        )
                    }
                    else -> StaticIndexFetchResult.Failed
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            StaticIndexFetchResult.Failed
        }
    }

    fun fetchStaticSongRules(repoBaseUrl: String, relativePath: String): String? {
        val cleanBase = repoBaseUrl.trim().trimEnd('/')
        val cleanPath = relativePath.trim().trimStart('/')
        if (cleanBase.isEmpty() || cleanPath.isEmpty()) return null
        val endpoint = "$cleanBase/$cleanPath"
        return try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "text/plain")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { stream ->
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                    }
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Reserved centralized backend query endpoint (`POST {apiBaseUrl}/v1/ruby/match`).
     * Transmits only track metadata + irreversible 32-dim MinHash (zero copyrighted lyrics).
     */
    fun queryBackendApi(apiBaseUrl: String, request: RubyMatchRequest): RubyBackendMatchResponse? {
        val cleanBase = apiBaseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) return null
        val endpoint = "$cleanBase/v1/ruby/match"
        val bodyJson = buildJsonObject {
            put("title", request.title)
            put("artist", request.artist)
            if (request.durationSec != null) put("durationSec", request.durationSec)
            if (request.minhashHex != null) put("minhash", request.minhashHex)
        }.toString()

        return try {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
            }
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(bodyJson)
                    writer.flush()
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.use { stream ->
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                    }
                    RubyDictParser.parseBackendResponse(body)
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 10_000
    }
}
