package com.asahi.shiori.lyrics

import com.asahi.shiori.domain.model.AiTargetLanguage
import com.asahi.shiori.lyrics.ai.*
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.file.Files

class LyricServicesTest {
    @Test
    fun cachesCountEntriesIndependentlyAndKeepUnrelatedFiles() = runBlocking {
        val dir = Files.createTempDirectory("shiori-cache").toFile()
        try {
            val dictionary = RubyDictRepository(dir.resolve("ruby"))
            val songs = dir.resolve("ruby/songs").apply { mkdirs() }
            songs.resolve("sample.txt").writeText("sample")
            songs.resolve("sample.etag").writeText("tag")
            dictionary.loadLocalStats()
            val translations = AiTranslationCache(dir.resolve("translations"))
            fun put(lang: AiTargetLanguage) = translations.put("file:///sample", lang, "hash", mapOf(1 to "test"))
            put(AiTargetLanguage.EN)
            put(AiTargetLanguage.EN)
            put(AiTargetLanguage.JA)
            val unrelated = dir.resolve("translations/other.json").apply { writeText("{}") }
            assertEquals(2, translations.entryCount.value)
            val reopened = AiTranslationCache(dir.resolve("translations"))
            reopened.loadLocalStats()
            assertEquals(2, reopened.entryCount.value)
            assertEquals(2, reopened.clearAll())
            assertEquals(0, reopened.entryCount.value)
            assertTrue(unrelated.isFile)
            dictionary.loadLocalStats()
            assertEquals(1, dictionary.cacheInfo.value.cachedSongCount)
            reopened.put("file:///sample", AiTargetLanguage.EN, "hash", mapOf(1 to "test"))
            dictionary.clearCache()
            assertEquals(0, dictionary.cacheInfo.value.cachedSongCount)
            assertEquals("test", reopened.get("file:///sample", AiTargetLanguage.EN, "hash")?.get(1))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun connectionChecksOnlyModelsAndDiscardsServerSecrets() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val service = AiTranslationService()
        val key = "test-credential"
        fun config(path: String) = AiApiConfig("http://127.0.0.1:${server.address.port}/$path/v1", key, "")
        fun respond(path: String, code: Int, body: String) {
            server.createContext("/$path/v1/models") { exchange ->
                exchange.use {
                    val bytes = body.toByteArray()
                    val authorized = it.requestMethod == "GET" &&
                        it.requestHeaders.getFirst("Authorization") == "Bearer $key"
                    it.sendResponseHeaders(if (authorized) code else 400, bytes.size.toLong())
                    it.responseBody.write(bytes)
                }
            }
        }
        respond("ok", 200, """{"data":[{"id":"model-a"},{"id":"$key"}]}""")
        respond("bad", 200, """{"error":"$key"}""")
        respond("denied", 401, """{"error":{"message":"$key"}}""")
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        server.createContext("/slow/v1/models") { exchange ->
            exchange.use {
                started.complete(Unit)
                release.await(10, TimeUnit.SECONDS)
            }
        }
        server.start()
        try {
            assertEquals(AiConnectionTestResult.Success(2, listOf("model-a")), service.testConnection(config("ok")))
            assertEquals(AiConnectionTestResult.Failure(AiErrorCode.INVALID_RESPONSE),
                service.testConnection(config("bad")))
            assertEquals(AiConnectionTestResult.Failure(AiErrorCode.HTTP_ERROR, httpCode = 401),
                service.testConnection(config("denied")))
            assertEquals(AiConnectionTestResult.Failure(AiErrorCode.API_KEY_MISSING),
                service.testConnection(config("ok").copy(apiKey = " ")))
            val request = launch { service.testConnection(config("slow")) }
            withTimeout(5000) {
                started.await()
                request.cancelAndJoin()
            }
            assertTrue(request.isCancelled)
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    @Test
    fun secretsAreRedactedInModelsErrorDetailsAndRedirects() = runBlocking {
        val secret = "sk-super-secret-token-987654"
        val encodedSecret = java.net.URLEncoder.encode(secret, "UTF-8")
        val cfg = AiApiConfig("https://example.invalid/v1", secret, "gpt-4o-mini")
        assertFalse(cfg.toString().contains(secret))
        assertTrue(cfg.toString().contains("<redacted>"))

        val appSettings = com.asahi.shiori.domain.model.AppSettings(aiApiKey = secret)
        assertFalse(appSettings.toString().contains(secret))
        assertTrue(appSettings.toString().contains("<redacted>"))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val redirectReceivedAuth = java.util.concurrent.atomic.AtomicBoolean(false)
        val service = AiTranslationService()
        val sampleLyrics = com.asahi.shiori.lyrics.model.ParsedLyrics.fromLines(
            listOf(
                com.asahi.shiori.lyrics.model.LyricLine(
                    startMs = 1_000L,
                    endMs = 4_000L,
                    plainText = "夜明けの空を見上げて"
                )
            )
        )

        fun respondChat(path: String, code: Int, body: String) {
            server.createContext("/$path/v1/chat/completions") { exchange ->
                exchange.use {
                    val bytes = body.toByteArray()
                    it.sendResponseHeaders(code, bytes.size.toLong())
                    it.responseBody.write(bytes)
                }
            }
        }

        respondChat("e400", 400, """{"error":{"message":"bad key $secret Bearer $secret sk-othersecret123456"}}""")
        respondChat("e401", 401, """{"error":{"message":"rejected $encodedSecret"}}""")
        respondChat("e500", 500, """{"error":{"message":"upstream https://u:$secret@host/path failed"}}""")
        server.createContext("/redirect/v1/chat/completions") { exchange ->
            exchange.use {
                it.responseHeaders.add("Location", "http://127.0.0.1:${server.address.port}/redirected-target")
                it.sendResponseHeaders(302, -1)
            }
        }
        server.createContext("/redirect/v1/models") { exchange ->
            exchange.use {
                it.responseHeaders.add("Location", "http://127.0.0.1:${server.address.port}/redirected-target")
                it.sendResponseHeaders(302, -1)
            }
        }
        server.createContext("/redirected-target") { exchange ->
            exchange.use {
                if (it.requestHeaders.getFirst("Authorization") != null) {
                    redirectReceivedAuth.set(true)
                }
                val bytes = """{"data":[{"id":"should-not-follow"}]}""".toByteArray()
                it.sendResponseHeaders(200, bytes.size.toLong())
                it.responseBody.write(bytes)
            }
        }
        server.start()
        try {
            for (path in listOf("e400", "e401", "e500")) {
                val res = service.translateParsedLyrics(
                    parsedLyrics = sampleLyrics,
                    trackTitle = "T",
                    trackArtist = "A",
                    config = AiApiConfig("http://127.0.0.1:${server.address.port}/$path/v1", secret, "m"),
                    targetLanguage = AiTargetLanguage.ZH_CN
                )
                assertTrue(res is AiParsedTranslateResult.Failure)
                val failure = res as AiParsedTranslateResult.Failure
                assertFalse("Secret leaked in detail for $path: ${failure.detail}", failure.detail.orEmpty().contains(secret))
                assertFalse("Encoded secret leaked in detail for $path: ${failure.detail}", failure.detail.orEmpty().contains(encodedSecret))
                assertFalse("Secret leaked in toString for $path: $failure", failure.toString().contains(secret))
                assertFalse("Other sk token leaked in detail for $path: ${failure.detail}", failure.detail.orEmpty().contains("sk-othersecret123456"))
            }

            val connRedirect = service.testConnection(
                AiApiConfig("http://127.0.0.1:${server.address.port}/redirect/v1", secret, "m")
            )
            assertEquals(AiConnectionTestResult.Failure(AiErrorCode.HTTP_ERROR, httpCode = 302), connRedirect)

            val chatRedirect = service.translateParsedLyrics(
                parsedLyrics = sampleLyrics,
                trackTitle = "T",
                trackArtist = "A",
                config = AiApiConfig("http://127.0.0.1:${server.address.port}/redirect/v1", secret, "m"),
                targetLanguage = AiTargetLanguage.ZH_CN
            )
            assertTrue(chatRedirect is AiParsedTranslateResult.Failure)
            assertEquals(302, (chatRedirect as AiParsedTranslateResult.Failure).httpCode)
            assertFalse("Authorization header must never follow HTTP redirects", redirectReceivedAuth.get())
        } finally {
            server.stop(0)
        }
    }
}
