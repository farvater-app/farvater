package app.farvater.vpn

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.farvater.vpn.data.SubscriptionRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "ru")
class CatalogAvailabilityTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val valid = "vless://test@node.example.test:443?security=tls#Example"

    @Test fun rkpNoticesAndOfflineUpdatesPreserveCachedNodes() = runBlocking {
        for ((id, file) in mapOf("rkp-wl" to "wl", "rkp-bl" to "bl")) {
            val entry = app.farvater.vpn.core.catalog.BuiltInCatalog.sources.single { it.id == id }
            assertEquals(listOf("https://hub.mos.ru/rkp/subs/-/raw/main/$file"), entry.mirrors)
            var body: String? = valid
            val repo = repository { 200 to (body ?: throw IOException("Offline")) }
            val saved = repo.fetch(id, entry.mirrors, false, isCurrent = { true })
            assertEquals(1, saved.nodes.size)
            body = valid.replace("node.example.test", "notice.example.test").replace("Example", "Подписка не работает")
            val notice = repo.fetch(id, entry.mirrors, false, isCurrent = { true })
            assertNotNull(notice.error)
            assertEquals(saved.nodes, notice.nodes)
            body = null
            val offline = repo.fetch(id, entry.mirrors, false, isCurrent = { true })
            assertTrue(offline.networkUnavailable)
            assertEquals(saved.nodes, offline.nodes)
        }
    }

    @Test fun largeRemoteImportAndRejectedUpdatePreserveTheSavedSnapshot() = runBlocking {
        fun fixture(size: Int) = List(size) { i ->
            "vless://test-$i@node-$i.example.test:443?security=tls#Example-$i"
        }.joinToString("\n\n \t\n")
        var body = fixture(1200)
        val repo = repository { 200 to body }
        val urls = listOf("https://large.example.test/")
        val saved = repo.fetch("catalog-large", urls, false, isCurrent = { true })
        assertEquals(1200, saved.nodes.size)
        assertNull(saved.error)
        assertEquals(saved.nodes, repo.loadCached("catalog-large")?.nodes)
        body = fixture(app.farvater.vpn.core.parser.SubscriptionParser.MAX_REMOTE_NODES + 1)
        val rejected = repo.fetch("catalog-large", urls, false, isCurrent = { true })
        assertNotNull(rejected.error)
        assertTrue(rejected.error!!.contains("4000"))
        assertSame(saved.nodes, rejected.nodes)
        assertEquals(saved.nodes, repo.loadCached("catalog-large")?.nodes)
    }

    @Test fun bulkRefreshKeepsTransferConcurrencyBounded() = runBlocking {
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val repo = repository {
            val count = active.incrementAndGet()
            maxActive.updateAndGet { maxOf(it, count) }
            try {
                Thread.sleep(30)
                200 to valid
            } finally {
                active.decrementAndGet()
            }
        }
        val results = List(8) { i -> async {
            repo.fetch("bulk-$i", listOf("https://bulk-$i.example.test/"), false, isCurrent = { true })
        } }.awaitAll()
        assertEquals(8, results.count { it.nodes.size == 1 && it.error == null })
        assertTrue(maxActive.get() in 1..3)
    }

    @Test fun failedPrimaryTriesMirrorAndClearsError() = runBlocking {
        val calls = mutableListOf<String>()
        val repo = repository { url ->
            calls += url
            if (url.contains("primary")) throw IOException("Unavailable")
            200 to valid
        }
        val result = repo.fetch("catalog-mirrors", listOf("https://primary.example.test/", "https://mirror.example.test/"), false, isCurrent = { true })
        assertEquals(2, calls.size)
        assertEquals(1, result.nodes.size)
        assertNull(result.error)
        assertFalse(result.networkUnavailable)
    }

    @Test fun failedMirrorsKeepCachedNodesAndReportUnavailable() = runBlocking {
        var fail = false
        val repo = repository { if (fail) throw IOException("Unavailable") else 200 to valid }
        val urls = listOf("https://primary.example.test/", "https://mirror.example.test/")
        repo.fetch("catalog-cached", urls, false, isCurrent = { true })
        fail = true
        val result = repo.fetch("catalog-cached", urls, false, isCurrent = { true })
        assertEquals(1, result.nodes.size)
        assertNotNull(result.error)
        assertTrue(result.networkUnavailable)
    }

    @Test fun httpStatusSurvivesAnUnreachableMirror() = runBlocking {
        val repo = repository { url ->
            if ("mirror" in url) throw IOException("offline")
            429 to ""
        }
        val result = repo.fetch("catalog-rate-limit", listOf("https://primary.example.test/", "https://mirror.example.test/"),
            false, isCurrent = { true })
        assertEquals("HTTP 429", result.error)
        assertFalse(result.networkUnavailable)
    }

    @Test fun invalidContentIsNotMisreportedAsNetworkFailure() = runBlocking {
        val repo = repository { 200 to "<html>Not a subscription</html>" }
        val result = repo.fetch("catalog-html", listOf("https://primary.example.test/"), false, isCurrent = { true })
        assertFalse(result.networkUnavailable)
        assertTrue(result.nodes.isEmpty())
        assertNotNull(result.error)
    }

    private fun repository(reply: (String) -> Pair<Int, String>): SubscriptionRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val (status, body) = reply(chain.request().url.toString())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("test")
                .body(body.toResponseBody("text/plain".toMediaType())).build()
        }.build()
        return SubscriptionRepository(application).also { repo ->
            SubscriptionRepository::class.java.getDeclaredField("baseClient").apply { isAccessible = true }.set(repo, client)
        }
    }
}
