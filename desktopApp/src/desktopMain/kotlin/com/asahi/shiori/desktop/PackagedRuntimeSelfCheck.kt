package com.asahi.shiori.desktop

import com.asahi.shiori.lyrics.ai.AiApiConfig
import com.asahi.shiori.lyrics.ai.AiConnectionTestResult
import com.asahi.shiori.lyrics.ai.AiErrorCode
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.parser.TtmlLyricParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.system.exitProcess

/**
 * Headless runtime verification executed inside the stripped `jlink` app image produced by
 * `:desktopApp:createDistributable` via `--verify-packaged-runtime`.
 */
internal object PackagedRuntimeSelfCheck {

    private const val OK_MARKER = "SHIORI_PACKAGED_RUNTIME_OK"
    private const val TEST_SECRET = "sk-selftest-loopback-secret"
    private const val KEYSTORE_PASSWORD = "shiori-selftest"

    // Test-only self-signed EC P-256 (secp256r1) PKCS12 keystore for CN=localhost / SAN=localhost,127.0.0.1.
    private const val EMBEDDED_LOOPBACK_KEYSTORE_B64 =
        "MIIEMgIBAzCCA9wGCSqGSIb3DQEHAaCCA80EggPJMIIDxTCCATwGCSqGSIb3DQEHAaCCAS0EggEpMIIBJTCCASEGCyqGSIb3DQEMCgECoIG9MIG6MGYGCSqGSIb3DQEFDTBZMDgGCSqGSIb3DQEFDDArBBRWNxLVPMzsRbaE0oorvc4anuElPQICJxACASAwDAYIKoZIhvcNAgkFADAdBglghkgBZQMEASoEEBNOW8A9I7GhWKg10hsiBTIEUJu0aqQBp+hJPPwWP4kFwysh0J+zudvYg61hE51M8ayoL2J50g6uN7ZcNyJFtRzMlW8xi+Bchl2y9GBTOExqkWnGv6oeeCxRxqp4kRLeC9uBMVIwLQYJKoZIhvcNAQkUMSAeHgBzAGgAaQBvAHIAaQAtAHMAZQBsAGYAdABlAHMAdDAhBgkqhkiG9w0BCRUxFAQSVGltZSAxNzk4ODU2Mzg4MjM5MIICgQYJKoZIhvcNAQcGoIICcjCCAm4CAQAwggJnBgkqhkiG9w0BBwEwZgYJKoZIhvcNAQUNMFkwOAYJKoZIhvcNAQUMMCsEFDaxevhJc5vmGjsqqpvMbozNmHf6AgInEAIBIDAMBggqhkiG9w0CCQUAMB0GCWCGSAFlAwQBKgQQ8G4hYsgvH0wPw8unAkx8CICCAfAb9c3JRF1Yd3qDTplpDJ6+08fXSdBrNpgWzQKeq28fHOCDXjbhQQs86BKRTvA6y5RaTUDfQSZPkM3FVDc47N4AicJ265a+Dz9FMN2q0djYTUk9RTQTJDTT6HiUijop5MIdPNec62NUbysDwIuu7relCdaLRDCnZaMGkDPexo6rOTdoKp/Xn0J1bBPSXWpbVEeUOTcBf0z9d5TGihvKpBNE+sGAoPOq5NW0nldvs1oitYveex7CZ6+nxAKMClHG6mAklpHq5cbjdgdooCA/OECYE9m7A6G0Ws2dqDqQrlQz9OlDyBpIZenw6uo4GMXMIY7zAYKXk+LL3tBpd+FbdW1C8V3xDCkivt/YvgoX4DzTZ0KZ4efntAvHeFGkeIzdG6XZZRrETMfI5FrV7zOGM/zY/Y1sUqYL+i0xPiaH8+vnleFIoxbb+3Vi4OwASIyDMZ6ACvEqNBvvlpuZBCdneSmbC0IfZky1VCNa7OcpPlwWuCONGXhQYkH1DxLCbWVCL2y55YTOterL4mvEHOw7jJ6N4AKV/RVir0p6tZTRyEndg71iA15mJtfrI+c3uiCyzLTQ5WDju5cKkbdMLYusNHigaj9MtaUppkC5CiIRdcIuN5s/izPogcfZAJmn6zdSpL3PR4ylnRHmXShDOClXiRU6ME0wMTANBglghkgBZQMEAgEFAAQgq0/NPY4AGK7k/WG/INV1MUkdaLpZQwYTEOIKVOf1JKsEFGjAVqIMi1ZMrzB9Ylpp2lG4hURuAgInEA=="

    fun runAndExit(resultFilePath: String? = null) {
        System.setProperty("java.awt.headless", "true")
        val resultFile = resultFilePath?.let { java.io.File(it) }
        try {
            verifyRequiredModules()
            verifyCryptoAndDns()
            verifyTtmlParser()
            verifyLoopbackTlsAndAiClient()
            resultFile?.apply {
                parentFile?.mkdirs()
                writeText(OK_MARKER + "\n", Charsets.UTF_8)
            }
            println(OK_MARKER)
            exitProcess(0)
        } catch (t: Throwable) {
            val detail = "SHIORI_PACKAGED_RUNTIME_FAILED: ${t::class.java.name}: ${t.message}"
            runCatching {
                resultFile?.apply {
                    parentFile?.mkdirs()
                    writeText(detail + "\n" + t.stackTraceToString(), Charsets.UTF_8)
                }
            }
            System.err.println(detail)
            t.printStackTrace(System.err)
            exitProcess(1)
        }
    }

    private fun verifyRequiredModules() {
        val loadedModules = ModuleLayer.boot().modules().mapTo(HashSet()) { it.name }
        val required = listOf(
            "jdk.crypto.ec",
            "jdk.naming.dns",
            "java.naming",
            "java.xml",
            "java.desktop",
            "jdk.charsets"
        )
        val missing = required.filterNot { it in loadedModules }
        check(missing.isEmpty()) { "Missing required jlink modules: $missing" }
    }

    private fun verifyCryptoAndDns() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val keyPair = kpg.generateKeyPair()
        check(keyPair.public != null && keyPair.private != null) { "EC secp256r1 key generation failed" }

        val defaultSsl = SSLContext.getDefault()
        val protocols = defaultSsl.supportedSSLParameters.protocols.toSet()
        check("TLSv1.3" in protocols) { "TLSv1.3 missing from supported protocols: $protocols" }
        val ciphers = defaultSsl.supportedSSLParameters.cipherSuites
        check(ciphers.any { it.contains("ECDHE") }) { "No ECDHE cipher suite available" }

        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(null as KeyStore?)
        val x509Managers = tmf.trustManagers.filterIsInstance<X509TrustManager>()
        check(x509Managers.any { it.acceptedIssuers.isNotEmpty() }) {
            "Default X509TrustManager acceptedIssuers is empty"
        }

        val localhost = InetAddress.getByName("localhost")
        check(localhost.hostAddress.isNotBlank()) { "Failed to resolve localhost" }

        val dnsFactory = Class.forName("com.sun.jndi.dns.DnsContextFactory")
        check(dnsFactory.name == "com.sun.jndi.dns.DnsContextFactory") {
            "DnsContextFactory mismatch: ${dnsFactory.name}"
        }
    }

    private fun verifyTtmlParser() {
        val sample = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xml:lang="ja">
              <body><div>
                <p begin="00:00:01.000" end="00:00:04.000">夜明けの空</p>
              </div></body>
            </tt>
        """.trimIndent()
        val parsed = TtmlLyricParser.parse(sample)
        check(parsed.lines.isNotEmpty()) { "TTML parser returned no lines inside packaged runtime" }
        check(parsed.lines.first().plainText.contains("夜明けの空")) {
            "TTML parser content mismatch: ${parsed.lines.first().plainText}"
        }
    }

    private fun verifyLoopbackTlsAndAiClient() {
        val ksBytes = Base64.getDecoder().decode(EMBEDDED_LOOPBACK_KEYSTORE_B64)
        val passwordChars = KEYSTORE_PASSWORD.toCharArray()
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(ByteArrayInputStream(ksBytes), passwordChars)
        }

        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, passwordChars)
        }
        val serverContext = SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, null)
        }

        val trustStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setCertificateEntry("shiori-selftest-ca", keyStore.getCertificate("shiori-selftest"))
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(trustStore)
        }
        val trustedClientContext = SSLContext.getInstance("TLS").apply {
            init(null, tmf.trustManagers, null)
        }

        val serverSocket = (serverContext.serverSocketFactory.createServerSocket(
            0,
            8,
            InetAddress.getByName("127.0.0.1")
        ) as SSLServerSocket).apply {
            enabledProtocols = supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
        }

        val port = serverSocket.localPort
        val running = AtomicBoolean(true)
        val slowAccepted = CountDownLatch(1)
        val executor = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "shiori-selftest-tls").apply { isDaemon = true }
        }

        val acceptTask = executor.submit {
            while (running.get()) {
                val client = try {
                    serverSocket.accept()
                } catch (_: Exception) {
                    break
                }
                executor.submit {
                    try {
                        client.use { socket ->
                            socket.soTimeout = 6_000
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                            val requestLine = reader.readLine() ?: return@use
                            val path = requestLine.split(' ').getOrNull(1).orEmpty()
                            val headers = LinkedHashMap<String, String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                val colon = line.indexOf(':')
                                if (colon > 0) {
                                    headers[line.substring(0, colon).trim().lowercase()] =
                                        line.substring(colon + 1).trim()
                                }
                            }
                            val authOk = headers["authorization"] == "Bearer $TEST_SECRET"
                            if (!authOk) {
                                writeHttpResponse(socket.getOutputStream(), 401, "Unauthorized", """{"error":"unauthorized"}""")
                                return@use
                            }
                            when (path) {
                                "/ok/v1/models" -> {
                                    val body = """{"data":[{"id":"gpt-4o-mini"},{"id":"echo-$TEST_SECRET"}]}"""
                                    writeHttpResponse(socket.getOutputStream(), 200, "OK", body)
                                }
                                "/slow/v1/models" -> {
                                    slowAccepted.countDown()
                                    try {
                                        Thread.sleep(5_000L)
                                    } catch (_: InterruptedException) {
                                        return@use
                                    }
                                    val body = """{"data":[{"id":"gpt-4o-mini"}]}"""
                                    writeHttpResponse(socket.getOutputStream(), 200, "OK", body)
                                }
                                else -> {
                                    writeHttpResponse(socket.getOutputStream(), 404, "Not Found", """{"error":"not_found"}""")
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Expected on untrusted-cert rejection and cancellation disconnect.
                    }
                }
            }
        }

        try {
            runBlocking {
                val untrustedService = AiTranslationService()
                val untrustedResult = untrustedService.testConnection(
                    AiApiConfig(
                        baseUrl = "https://127.0.0.1:$port/ok/v1",
                        apiKey = TEST_SECRET,
                        model = "gpt-4o-mini"
                    )
                )
                check(untrustedResult is AiConnectionTestResult.Failure && untrustedResult.code == AiErrorCode.REQUEST_FAILED) {
                    "Expected default TLS trust to reject self-signed cert with REQUEST_FAILED, got: $untrustedResult"
                }

                val trustedService = AiTranslationService(sslSocketFactory = trustedClientContext.socketFactory)
                val okResult = trustedService.testConnection(
                    AiApiConfig(
                        baseUrl = "https://127.0.0.1:$port/ok/v1",
                        apiKey = TEST_SECRET,
                        model = "gpt-4o-mini"
                    )
                )
                check(okResult is AiConnectionTestResult.Success) {
                    "Expected trusted loopback TLS testConnection success, got: $okResult"
                }
                check(okResult.sampleModels == listOf("gpt-4o-mini")) {
                    "Expected echoed secret to be filtered from sampleModels, got: ${okResult.sampleModels}"
                }

                val slowJob = async(Dispatchers.IO) {
                    trustedService.testConnection(
                        AiApiConfig(
                            baseUrl = "https://127.0.0.1:$port/slow/v1",
                            apiKey = TEST_SECRET,
                            model = "gpt-4o-mini"
                        )
                    )
                }
                check(slowAccepted.await(4, TimeUnit.SECONDS)) {
                    "Slow TLS endpoint was not reached within timeout"
                }
                withTimeout(2_000L) {
                    try {
                        slowJob.cancelAndJoin()
                    } catch (_: CancellationException) {
                        // Expected on cancel.
                    }
                }
            }
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            acceptTask.cancel(true)
            executor.shutdownNow()
        }
    }

    private fun writeHttpResponse(
        out: java.io.OutputStream,
        status: Int,
        reason: String,
        jsonBody: String
    ) {
        val bodyBytes = jsonBody.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        out.write(header)
        out.write(bodyBytes)
        out.flush()
    }
}
