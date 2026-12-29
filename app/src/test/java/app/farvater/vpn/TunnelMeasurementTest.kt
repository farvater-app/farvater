package app.farvater.vpn

import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.data.ProbeUrls
import app.farvater.vpn.engine.*
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol as HttpProtocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException

class TunnelMeasurementTest {
    private val url = ProbeUrls.GOOGLE
    private fun client(reply: (Request) -> Response) = OkHttpClient.Builder()
        .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 1)))
        .addInterceptor { reply(it.request()) }.build()

    private fun response(request: Request, code: Int, data: ByteArray = ByteArray(0)) =
        Response.Builder().request(request).protocol(HttpProtocol.HTTP_1_1).code(code)
            .header("Content-Range", "bytes 0-65535/167918").message("test").body(data.toResponseBody()).build()

    @Test fun compareControlWithThePreviousLatencyProbe() = runBlocking {
        for (code in listOf(204, 200, 429, 503)) {
            var calls = 0
            val simulated = client { calls++; response(it, code) }
            val baseline = LatencyProbe.measure(simulated, url)
            assertEquals(2, calls)
            assertEquals(code == 200 || code == 204, baseline.delayMs > 0)
            calls = 0
            val quick = TunnelMeasurement.sample("id", simulated, url)
            assertEquals(1, calls)
            assertEquals(code == 204, quick.confirmed)
        }
    }

    @Test fun quickRejectsDirectTransport() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { TunnelMeasurement.sample("a", OkHttpClient(), url) }
        }
    }

    @Test fun controlCannotBeSatisfiedByAnErrorOrCaptivePage() = runBlocking {
        for (code in listOf(200, 206, 302, 408, 429, 500, 503)) {
            var calls = 0
            val result = TunnelMeasurement.sample("a", client { calls++; response(it, code) }, url)
            assertEquals(1, calls)
            assertFalse(result.confirmed)
            assertFalse(result.evaluated)
        }
        val custom = TunnelMeasurement.sample("a", client { response(it, 200) }, "https://example.test/")
        assertTrue(custom.alive)
        assertFalse(custom.confirmed)
        assertFalse(TestResult("tcp", 1, TestMethod.TCP).confirmed)
    }

    @Test fun onlyOneExplicitRetryAndNoInventedColdTime() = runBlocking {
        var calls = 0
        val result = TunnelMeasurement.sample("a", client {
            if (++calls == 1) throw SocketTimeoutException()
            response(it, 204)
        }, url, policy = ProbePolicy(retryMs = 0))
        assertEquals(2, calls)
        assertTrue(result.confirmed)
        assertNull(result.stats!!.coldMs)
        assertEquals(1, result.stats!!.successes)
    }

    @Test fun deepRequiresExactRangeAndDigest() = runBlocking {
        val bytes = File("../docs/showcase-light.jpg").inputStream().use { it.readNBytes(65536) }
        for (data in listOf(bytes, bytes.copyOf(32768), ByteArray(65536))) {
            var calls = 0
            val result = TunnelMeasurement.sample("a", client {
                calls++
                if (it.url.toString() == url) response(it, 204) else {
                    assertEquals("bytes=0-65535", it.header("Range"))
                    response(it, 206, data)
                }
            }, url, deep = true)
            assertEquals(5, calls)
            assertEquals(bytes === data, result.confirmed)
            assertEquals(3, result.stats!!.successes)
        }
    }

    @Test fun timeoutsAreNotZeroLatencySamples() {
        val stats = TunnelMeasurement.summarize(listOf(101, 10, 30), 5, 180, 400, 250, true)
        assertEquals(30L, stats.medianMs)
        assertEquals(91L, stats.spreadMs)
        assertEquals(3, stats.successes)
        assertNull(TunnelMeasurement.summarize(emptyList(), 3, null, 0, 0, false).medianMs)
    }

    @Test fun socketChecksShareEndpointsWithoutSharingTunnelResults() {
        val nodes = List(1000) { i ->
            ProxyNode("$i", Protocol.VLESS, "n", "host${i % 10}.example.test", 443, "$i", raw = "")
        }
        val first = nodes.first()
        val extra = listOf(first.copy(id = "alt", port = 80), first.copy(id = "json", raw = "{}"),
            first.copy(id = "udp", protocol = Protocol.HYSTERIA2))
        val groups = NodeTester.tcpBatches(nodes + extra)
        assertEquals(12, groups.size)
        assertEquals(100, groups.first().size)
        assertEquals(1003, groups.flatten().map { it.id }.toSet().size)
        assertEquals(1000, NodeTester.batches(nodes, emptyMap()).size)
    }

    @Test fun independentHostsGetATurnBeforeRepeats() {
        val groups = listOf("a", "a", "A", "b", "b", "c").mapIndexed { i, host ->
            listOf(ProxyNode("$i", Protocol.VLESS, "n", host, 443, "s", raw = ""))
        }
        assertEquals(listOf("0", "3", "5", "1", "4", "2"),
            NodeTester.interleaveHosts(groups).map { it.first().id })
        assertTrue(NodeTester.interleaveHosts(emptyList()).isEmpty())
    }

    @Test fun equivalentConfigurationsShareOneCheck() {
        val nodes = List(1000) { i ->
            ProxyNode("$i", Protocol.VLESS, "name $i", "host.example.test", 443, "test",
                params = mapOf("sni" to "s${i % 10}.example.test"), raw = "")
        }
        val profiles = nodes.filter { it.id.toInt() % 20 >= 10 }.associate { it.id to NodeProfile(mux = true) }
        val groups = NodeTester.batches(nodes, profiles)
        assertEquals(20, groups.size)
        assertTrue(groups.all { it.size == 50 })
        val original = nodes.first()
        val different = listOf(original, original.copy(secret = "other"), original.copy(raw = "{}"))
        assertEquals(3, NodeTester.batches(different, emptyMap()).size)
    }

    @Test fun storedSpeedSettingsKeepTheirMeaningWithinDeviceLimits() {
        val settings = listOf(8, 16, 32)
        assertEquals(listOf(1, 1, 1), settings.map { NodeTester.budget(it, 1) })
        assertEquals(listOf(2, 4, 4), settings.map { NodeTester.budget(it, 4) })
        assertEquals(listOf(2, 4, 7), settings.map { NodeTester.budget(it, 7) })
    }

    @Test fun additionalSlotsRequireSustainedHeadroomAndAreReclaimedOnPressure() {
        val budget = ProbeCapacity()
        val sample = TestResult("a", 1, TestMethod.REAL, stats = ProbeStats(0, 100, 1, 1, 1))
        repeat(15) { budget.observe(sample, true) }
        assertEquals(4, budget.limit)
        repeat(1000) { budget.observe(sample, true) }
        assertEquals(7, budget.limit)
        budget.observe(sample, false)
        assertEquals(4, budget.limit)
    }

    @Test fun recoveryIgnoresUpgradeCooldownButRejectsFlapping() {
        val policy = RecoveryPolicy()
        assertFalse(policy.improves(100, 80))
        assertFalse(policy.improves(200, 170))
        assertTrue(policy.improves(200, 160))
        assertFalse(policy.prefer("a", true))
        assertFalse(policy.prefer("b", true))
        assertFalse(policy.prefer("b", false))
        assertFalse(policy.prefer("b", true))
        assertTrue(policy.prefer("b", true))
        policy.switched(100)
        assertEquals(RecoveryPolicy.State.COOLDOWN, policy.observe(true, 110))
        assertEquals(RecoveryPolicy.State.SUSPECT, policy.observe(false, 120))
        assertEquals(RecoveryPolicy.State.RECOVERING, policy.observe(false, 130))
        assertEquals(RecoveryPolicy.State.HEALTHY, policy.observe(true, 120100))
    }
}
