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
}
