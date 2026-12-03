package app.farvater.vpn

import app.farvater.vpn.core.parser.LinkParser
import app.farvater.vpn.core.xray.XrayConfigBuilder
import app.farvater.vpn.data.AppSettings
import app.farvater.vpn.data.ServiceCheck
import app.farvater.vpn.data.ServiceChecks
import app.farvater.vpn.data.ServiceKind
import app.farvater.vpn.data.ServiceReason
import app.farvater.vpn.data.ServiceTarget
import app.farvater.vpn.data.ServiceVerdict
import app.farvater.vpn.engine.ServiceProbe
import app.farvater.vpn.engine.ProbeDeferredException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import org.junit.Assert.*
import org.junit.Test

class ServiceProbeTest {
    @Test
    fun requestDoesNotInheritAutomaticRedirectsFromTheCaller() = runBlocking {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        val followed = java.util.concurrent.atomic.AtomicInteger()
        server.createContext("/target") { response ->
            response.responseHeaders.add("Location", "http://127.0.0.1:${server.address.port}/followed")
            response.sendResponseHeaders(302, -1)
            response.close()
        }
        server.createContext("/followed") { response ->
            followed.incrementAndGet()
            response.sendResponseHeaders(204, -1)
            response.close()
        }
        server.start()
        val client = OkHttpClient()
        try {
            val checked = ServiceProbe.request(client,
                ServiceTarget(ServiceKind.CUSTOM, "http://127.0.0.1:${server.address.port}/target", 204))
            assertEquals(ServiceVerdict.REJECTED, checked.verdict)
            assertEquals(0, followed.get())
        } finally {
            server.stop(0)
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdownNow()
        }
    }

    @Test
    fun localContentionReportsIncompleteAndBecomesRetryableAfterOneMinute() = runBlocking {
        val node = LinkParser.parse("vless://test@probe.example.test:443?security=tls")!!
        val results = mutableMapOf<ServiceTarget, ServiceCheck>()
        ServiceProbe.checkWithEngine(node, null, ServiceChecks.builtIn, { target, result -> results[target] = result },
            { throw ProbeDeferredException() }, {})
        assertEquals(ServiceChecks.builtIn.toSet(), results.keys)
        for (result in results.values) {
            assertEquals(ServiceVerdict.UNKNOWN, result.verdict)
            assertEquals(ServiceReason.BUSY, result.reason)
            assertFalse(ServiceChecks.due(result, result.at + 59_999))
            assertTrue(ServiceChecks.due(result, result.at + 60_000))
        }
    }

    @Test
    fun unavailableEngineReportsLaunchFailureForEveryTarget() = runBlocking {
        val node = LinkParser.parse("vless://test@probe.example.test:443?security=tls")!!
        val results = mutableMapOf<ServiceTarget, ServiceCheck>()
        var launches = 0
        ServiceProbe.checkWithEngine(node, null, ServiceChecks.builtIn, { target, result -> results[target] = result },
            { launches++; null }, {})
        assertEquals(1, launches)
        assertEquals(ServiceChecks.builtIn.toSet(), results.keys)
        assertTrue(results.values.all { it.verdict == ServiceVerdict.UNKNOWN && it.reason == ServiceReason.CORE })
        assertTrue(results.values.none { ServiceChecks.due(it) })
    }

    @Test
    fun networkFailuresKeepTheirCauseAndNeverClaimARegionRestriction() = runBlocking {
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.GEMINI }
        for ((failure, reason) in listOf(
            java.net.SocketTimeoutException("timeout") to ServiceReason.TIMEOUT,
            java.io.InterruptedIOException("timeout") to ServiceReason.TIMEOUT,
            javax.net.ssl.SSLHandshakeException("untrusted") to ServiceReason.TLS,
            java.net.ConnectException("refused") to ServiceReason.NETWORK,
        )) {
            val http = OkHttpClient.Builder().addInterceptor { throw failure }.build()
            val checked = ServiceProbe.request(http, target)
            assertEquals(ServiceVerdict.UNKNOWN, checked.verdict)
            assertEquals(reason, checked.reason)
        }
    }

    @Test
    fun everyBuiltInServiceRecognizesItsPageIncludingLateGeminiTitle() = runBlocking {
        for (target in ServiceChecks.builtIn) {
            val heading = when (target.kind) {
                ServiceKind.GEMINI -> "\u200eGoogle Gemini"
                ServiceKind.CHATGPT -> "ChatGPT"
                ServiceKind.CLAUDE -> "Claude / Login"
                ServiceKind.YOUTUBE -> "YouTube"
                ServiceKind.TELEGRAM -> "Telegram Web"
                ServiceKind.TIKTOK -> "TikTok - Make Your Day"
                else -> error("Not built in")
            }
            val prefix = if (target.kind == ServiceKind.GEMINI) " ".repeat(780_000) else ""
            assertEquals(target.kind.name, ServiceVerdict.RESPONDED,
                ServiceProbe.request(client(200, "$prefix<title>\n$heading\n</title>"), target).verdict)
        }
    }

    @Test
    fun youtubeDoesNotWaitForTheRestOfThePageAfterItsTitle() = runBlocking {
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.YOUTUBE }
        val header = "<title>YouTube</title>"
        val buffer = okio.Buffer().writeUtf8(header + " ".repeat(200_000))
        var consumed = 0L
        val source = object : okio.ForwardingSource(buffer) {
            override fun read(sink: okio.Buffer, byteCount: Long): Long {
                if (consumed >= header.length) throw java.net.SocketTimeoutException("Slow page tail")
                return super.read(sink, minOf(byteCount, header.length - consumed)).also { if (it > 0) consumed += it }
            }
        }
        val body = object : okhttp3.ResponseBody() {
            private val buffered = source.buffer()
            override fun contentType() = "text/html".toMediaType()
            override fun contentLength() = -1L
            override fun source() = buffered
        }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("test").body(body).build()
        }.build()
        assertEquals(ServiceVerdict.RESPONDED, ServiceProbe.request(http, target).verdict)
        assertEquals(header.length.toLong(), consumed)
    }

    @Test
    fun titleSearchRemainsBoundedAndDoesNotAcceptBlockPages() = runBlocking {
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.YOUTUBE }
        assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(client(200,
            " ".repeat(1024 * 1024) + "<title>YouTube</title>"), target).verdict)
        assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(client(200,
            "<title>Before you continue to YouTube</title>"), target).verdict)
    }

    @Test
    fun titleAndUtf8CharactersCanCrossEveryReadBoundary() = runBlocking {
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.GEMINI }
        for (padding in 8170..8200) {
            val html = " ".repeat(padding) + "<TiTlE data-test='yes'>\u200eGoogle Gemini\u200f</TiTlE>"
            assertEquals("padding=$padding", ServiceVerdict.RESPONDED, ServiceProbe.request(client(200, html), target).verdict)
        }
    }

    @Test
    fun malformedTitlesDoNotHideALaterValidTitleOrReadBeyondTheLimit() = runBlocking {
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.GEMINI }
        for (prefix in listOf("<title></title>", "<title>" + "x".repeat(301) + "</title>",
            "<title>unfinished", "<title".repeat(100_000))) {
            assertEquals(ServiceVerdict.RESPONDED,
                ServiceProbe.request(client(200, "$prefix<title>Google Gemini</title>"), target).verdict)
        }
        val bytes = okio.Buffer().writeUtf8("<title".repeat(200_000) + ">Google Gemini</title>")
        var consumed = 0L
        val source = object : okio.ForwardingSource(bytes) {
            override fun read(sink: okio.Buffer, byteCount: Long): Long =
                super.read(sink, byteCount).also { if (it > 0) consumed += it }
        }.buffer()
        val body = object : okhttp3.ResponseBody() {
            override fun contentType() = "text/html".toMediaType()
            override fun contentLength() = -1L
            override fun source() = source
        }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("test").body(body).build()
        }.build()
        assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(http, target).verdict)
        assertEquals(1024 * 1024L, consumed)
    }

    @Test
    fun disabledByDefaultAndInvalidCustomAddressesNeverBecomeTargets() {
        assertTrue(ServiceChecks.targets(AppSettings()).isEmpty())
        for (url in listOf("http://example.test/", "https://localhost/", "https://127.0.0.1/", "https://10.0.0.1/",
            "https://[::1]/", "https://[fc00::1]/", "https://router.lan/", "https://user:secret@example.test/", "https://example.test/#secret")) {
            assertNull(url, ServiceChecks.customUrl(url))
            assertTrue(ServiceChecks.targets(AppSettings(serviceChecksEnabled = true, checkedServices = setOf(ServiceKind.CUSTOM), serviceCustomUrl = url)).isEmpty())
        }
        assertNotNull(ServiceChecks.customUrl("https://service.example.test/status"))
    }

    @Test
    fun captchaErrorsAndUnknownHtmlAreNotSuccesses() = runBlocking {
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.CHATGPT }
        assertEquals(ServiceVerdict.RESPONDED, ServiceProbe.request(client(200, "<title>ChatGPT</title>"), target).verdict)
        assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(client(200, "<title>ChatGPT</title>", challenge = true), target).verdict)
        assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(client(200, "<title>Access denied | ChatGPT</title>"), target).verdict)
        assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(client(429, ""), target).verdict)
        assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(client(503, ""), target).verdict)
        val forbidden = ServiceProbe.request(client(403, ""), target)
        assertEquals(ServiceVerdict.REJECTED, forbidden.verdict)
        assertEquals(ServiceReason.HTTP_ERROR, forbidden.reason)
    }

    @Test
    fun onlyExplicitOfficialClaudeRedirectMeansRegionRejection() = runBlocking {
        val target = ServiceChecks.builtIn.first { it.kind == ServiceKind.CLAUDE }
        val official = ServiceProbe.request(client(302, "", location = "https://claude.com/app-unavailable-in-region"), target)
        assertEquals(ServiceReason.REGION, official.reason)
        assertEquals(ServiceVerdict.REJECTED, official.verdict)
        for (location in listOf("https://evil.example.test/app-unavailable-in-region", "http://claude.com/app-unavailable-in-region")) {
            assertEquals(ServiceVerdict.UNKNOWN, ServiceProbe.request(client(302, "", location), target).verdict)
        }
        assertEquals(ServiceVerdict.RESPONDED, ServiceProbe.request(client(200, "<title>Claude</title><script>unavailable-in-region</script>"), target).verdict)
    }

    @Test
    fun customTestMatchesExactStatusAndDoesNotFollowRedirect() = runBlocking {
        var calls = 0
        val client = client(302, "", "https://other.example.test/") { calls++ }
        val target = ServiceTarget(ServiceKind.CUSTOM, "https://example.test/", 302)
        assertEquals(ServiceVerdict.RESPONDED, ServiceProbe.request(client, target).verdict)
        assertEquals(1, calls)
        assertEquals(ServiceVerdict.REJECTED, ServiceProbe.request(client, target.copy(expectedCode = 200)).verdict)
    }

    @Test
    fun cacheExpiresAndChangingUrlOrCodeInvalidatesItsKey() {
        val target = ServiceTarget(ServiceKind.CUSTOM, "https://example.test/", 200)
        val checked = ServiceCheck(ServiceVerdict.RESPONDED, ServiceReason.STATUS, 10_000)
        assertFalse(ServiceChecks.fresh(checked, 10_000 + ServiceChecks.TTL_MS))
        assertFalse(ServiceChecks.fresh(checked, 9_999))
        assertFalse(ServiceChecks.due(checked, 10_000 + ServiceChecks.RETRY_MS - 1))
        assertTrue(ServiceChecks.due(checked, 10_000 + ServiceChecks.RETRY_MS))
        assertNotEquals(target.key, target.copy(expectedCode = 204).key)
        assertNotEquals(target.key, target.copy(url = "https://example.test/other").key)
        assertNotEquals(ServiceChecks.key("WHITE", "node", target), ServiceChecks.key("BLACK", "node", target))
    }

    @Test
    fun probeConfigDoesNotBypassPrivateDestinationsOrLogUrls() {
        val node = LinkParser.parse("vless://00000000-0000-0000-0000-000000000000@node.example.test:443?security=tls")!!
        val config = ServiceProbe.configuration(node, null, XrayConfigBuilder.SOCKS_PORT)
        assertFalse(config.contains("\"outboundTag\":\"direct\""))
        assertTrue(config.contains("\"loglevel\":\"none\""))
        assertTrue(config.contains("\"auth\":\"password\""))
    }

    @Test
    fun completedResponseSurvivesTimeoutOfFollowingService() = runBlocking {
        val targets = ServiceChecks.builtIn.take(2)
        val saved = mutableMapOf<String, ServiceCheck>()
        kotlinx.coroutines.withTimeoutOrNull(100) {
            ServiceProbe.checkTargets(targets, { target ->
                if (target == targets.last()) kotlinx.coroutines.awaitCancellation()
                ServiceCheck(ServiceVerdict.RESPONDED, ServiceReason.PAGE, System.currentTimeMillis())
            }, { target, result -> saved[target.key] = result })
        }
        assertEquals(ServiceVerdict.RESPONDED, saved[targets.first().key]?.verdict)
        assertFalse(saved.containsKey(targets.last().key))
    }

    private fun client(code: Int, html: String, location: String = "", challenge: Boolean = false, onCall: () -> Unit = {}) =
        OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            onCall()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("test")
                .header("Location", location).header("cf-mitigated", if (challenge) "challenge" else "")
                .body(html.toResponseBody("text/html".toMediaType())).build()
        }.build()
}
