package app.farvater.vpn

import app.farvater.vpn.net.ImportLink
import app.farvater.vpn.net.SafeHttp
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SecurityTest {
    @Test
    fun privateHeadersAreLimitedToTheOriginalHttpsOrigin() {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().followRedirects(false).addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val destination = when (request.url.encodedPath) {
                "/start" -> "/next"
                "/next" -> "https://mirror.example.test/result"
                else -> null
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (destination == null) 200 else 302).message("Fixture")
                .apply { if (destination != null) header("Location", destination) }
                .body("".toResponseBody()).build()
        }.build()
        for (scheme in listOf("https", "http")) {
            requests.clear()
            SafeHttp.execute(client, "$scheme://provider.example.test/start".toHttpUrl(),
                mapOf("User-Agent" to "Fixture"), mapOf("X-Device-Id" to "fixture-private")).close()
            assertEquals(3, requests.size)
            assertTrue(requests.all { it.header("User-Agent") == "Fixture" })
            assertEquals(if (scheme == "https") listOf("fixture-private", "fixture-private", null) else listOf(null, null, null),
                requests.map { it.header("X-Device-Id") })
        }
    }

    @Test
    fun localHostsAreRejected() {
        listOf("localhost", "LOCALHOST.", "api.localhost", "127.0.0.1", "127.1.2.3", "0.0.0.0", "::1", "[::1]", "::", "169.254.169.254", "fe80::1", "224.0.0.1")
            .forEach { assertTrue(it, SafeHttp.isLocalHost(it)) }
        listOf("example.com", "1.1.1.1", "192.168.1.10", "2606:4700:4700::1111", "hub.mos.ru")
            .forEach { assertFalse(it, SafeHttp.isLocalHost(it)) }
    }

    @Test
    fun parseRejectsLocalAndOddUrls() {
        assertNull(SafeHttp.parse("http://127.0.0.1:10808/"))
        assertNull(SafeHttp.parse("http://[::1]/sub"))
        assertNull(SafeHttp.parse("file:///sdcard/sub.txt"))
        assertNull(SafeHttp.parse("content://app/sub"))
        assertNull(SafeHttp.parse("https://example.com/" + "a".repeat(5000)))
        assertEquals("example.com", SafeHttp.parse("https://example.com/sub")?.host)
    }

    @Test
    fun redirectsCannotDowngradeOrGoLocal() {
        val from = "https://example.com/sub".toHttpUrl()
        assertThrows(IOException::class.java) { SafeHttp.redirectTarget(from, "http://example.com/sub") }
        assertThrows(IOException::class.java) { SafeHttp.redirectTarget(from, "https://127.0.0.1/sub") }
        assertThrows(IOException::class.java) { SafeHttp.redirectTarget(from, "https://localhost/sub") }
        assertThrows(IOException::class.java) { SafeHttp.redirectTarget(from, null) }
        assertEquals("cdn.example.org", SafeHttp.redirectTarget(from, "https://cdn.example.org/x").host)
        assertEquals("/other", SafeHttp.redirectTarget(from, "/other").encodedPath)
    }

    @Test
    fun importLinksAreFiltered() {
        assertEquals("https://example.com/sub", ImportLink.sanitize(" https://example.com/sub "))
        assertEquals("vless://id@host:443", ImportLink.sanitize("vless://id@host:443"))
        assertNull(ImportLink.sanitize(null))
        assertNull(ImportLink.sanitize(""))
        assertNull(ImportLink.sanitize("file:///data/data/app.farvater.vpn/shared_prefs/prefs.xml"))
        assertNull(ImportLink.sanitize("content://com.example/sub"))
        assertNull(ImportLink.sanitize("javascript:alert(1)"))
        assertNull(ImportLink.sanitize("http://localhost:10808/"))
        assertNull(ImportLink.sanitize("vless://a@b:1\nvless://c@d:2"))
        assertNull(ImportLink.sanitize("vless://" + "a".repeat(5000)))
    }
}
