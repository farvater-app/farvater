package app.farvater.vpn.engine

import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.xray.LocalProxyAuth
import app.farvater.vpn.core.xray.XrayConfigBuilder
import app.farvater.vpn.net.await
import app.farvater.vpn.net.orDefault
import app.farvater.vpn.data.ProbeMethod
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@Serializable
enum class TestMethod { REAL, TCP }

@Serializable
@androidx.compose.runtime.Immutable
data class TestResult(
    val nodeId: String,
    val delayMs: Long,
    val method: TestMethod,
    val at: Long = System.currentTimeMillis(),
    val reason: TestFailure = TestFailure.UNKNOWN,
    val endpointOnly: Boolean = false,
) {
    val alive: Boolean get() = delayMs > 0
    val evaluated: Boolean get() = reason != TestFailure.BUSY && reason != TestFailure.STALE && reason != TestFailure.UNSUPPORTED
}

object NodeTester {
    private val workers = Executors.newFixedThreadPool(48) { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "zefy-test").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private const val TCP_CONCURRENCY = 48
    private const val TCP_TIMEOUT_MS = 2500

    private const val PER_HOST = 3
    private const val PER_SNI = 6

    internal fun sniLimit(shared: Int): Int = when {
        shared <= 1 -> PER_SNI
        shared <= 3 -> 4
        else -> 2
    }

    fun testAll(nodes: List<ProxyNode>, url: String, concurrency: Int): Flow<TestResult> =
        testAll(nodes, url, concurrency, emptyMap())

    fun testAll(nodes: List<ProxyNode>, url: String, concurrency: Int, profiles: Map<String, NodeProfile>): Flow<TestResult> =
        measureNodes(nodes, url, concurrency, profiles, ProbeMethod.AUTO)

    fun userCheck(nodes: List<ProxyNode>, url: String, concurrency: Int, profiles: Map<String, NodeProfile>, method: ProbeMethod): Flow<TestResult> =
        if (method == ProbeMethod.AUTO) testAll(nodes, url, concurrency, profiles)
        else measureNodes(nodes, url, concurrency, profiles, method)

    private fun measureNodes(nodes: List<ProxyNode>, url: String, concurrency: Int, profiles: Map<String, NodeProfile>,
        method: ProbeMethod): Flow<TestResult> = channelFlow {
        val real = ProbeClient.isAvailable
        val tcpGate = Semaphore(TCP_CONCURRENCY)
        val limit = if (method == ProbeMethod.HTTPS) ProbeClient.measurementParallelism else 32
        val realGate = Semaphore(concurrency.coerceIn(1, limit))
        val hostGates = ConcurrentHashMap<String, Semaphore>()
        val sniGates = ConcurrentHashMap<String, Semaphore>()
        val cursor = AtomicInteger()
        val shared = nodes.groupingBy { handshakeKey(it) }.eachCount()
        repeat(minOf(nodes.size, TCP_CONCURRENCY)) {
            launch(workers) {
                while (true) {
                    val node = nodes.getOrNull(cursor.getAndIncrement()) ?: break
                    val coreOnly = node.protocol == Protocol.HYSTERIA2 || node.isJson
                    val host = hostGates.getOrPut(node.address.lowercase()) { Semaphore(PER_HOST) }
                    if (method == ProbeMethod.TCP) {
                        val result = if (coreOnly) DelayMeasurement(-1, TestFailure.UNSUPPORTED)
                            else host.withPermit { runInterruptible { tcping(node) } }
                        send(TestResult(node.id, result.delayMs, TestMethod.TCP, reason = result.reason, endpointOnly = true))
                        continue
                    }
                    if (method == ProbeMethod.HTTPS && !real) {
                        send(TestResult(node.id, -1, TestMethod.REAL, reason = TestFailure.UNSUPPORTED))
                        continue
                    }
                    val tcp = if (coreOnly || method == ProbeMethod.HTTPS) DelayMeasurement(0) else host.withPermit { tcpGate.withPermit { tcping(node) } }
                    if (tcp.delayMs < 0 || !real) {
                        send(TestResult(node.id, if (coreOnly) -1L else tcp.delayMs, TestMethod.TCP, reason = tcp.reason))
                        continue
                    }
                    val key = handshakeKey(node)
                    val sni = sniGates.getOrPut(key) { Semaphore(sniLimit(shared[key] ?: 1)) }
                    send(host.withPermit { sni.withPermit { realGate.withPermit {
                        runInterruptible { test(node, url, profiles[node.id]) }
                    } } })
                }
            }
        }
    }

    val tunnelClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", LocalProxyAuth.probePort)))
            .followRedirects(false).followSslRedirects(false)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun throughTunnel(node: ProxyNode, url: String): TestResult? = orDefault(null) {
        val start = System.nanoTime()
        val ok = tunnelClient.newCall(Request.Builder().url(url).build()).await { it.code == 204 || it.code == 200 }
        if (ok) TestResult(node.id, ((System.nanoTime() - start) / 1_000_000).coerceAtLeast(1), TestMethod.REAL) else null
    }

    suspend fun measureLiveLatency(node: ProxyNode, url: String): TestResult =
        LatencyProbe.measure(tunnelClient, url).let { TestResult(node.id, it.delayMs, TestMethod.REAL, reason = it.reason) }

    private fun handshakeKey(node: ProxyNode): String {
        val p = node.params
        return (p["sni"] ?: p["peer"] ?: p["host"])?.takeIf { it.isNotBlank() }?.lowercase() ?: node.address.lowercase()
    }

    fun test(node: ProxyNode, url: String): TestResult = test(node, url, null)

    fun test(node: ProxyNode, url: String, profile: NodeProfile?): TestResult {
        if (!ProbeClient.isAvailable) {
            if (node.protocol == Protocol.HYSTERIA2) return TestResult(node.id, -1, TestMethod.TCP)
            return tcping(node).let { TestResult(node.id, it.delayMs, TestMethod.TCP, reason = it.reason) }
        }
        val config = try {
            XrayConfigBuilder.build(node, directRuServices = false, forTest = true, profile = profile)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            return TestResult(node.id, -1, TestMethod.REAL, reason = TestFailure.UNSUPPORTED)
        }
        return ProbeClient.measureDelayDetailed(config, url).let {
            TestResult(node.id, it.delayMs, TestMethod.REAL, reason = it.reason)
        }
    }

    fun testRecovery(node: ProxyNode, url: String, profile: NodeProfile?): TestResult =
        if (!ProbeClient.isAvailable) test(node, url) else
            ProbeClient.measureRecovery(XrayConfigBuilder.build(node, directRuServices = false, forTest = true, profile = profile), url)
                .let { TestResult(node.id, it.delayMs, TestMethod.REAL, reason = it.reason) }

    private fun tcping(node: ProxyNode): DelayMeasurement = try {
        val start = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(node.address, node.port), TCP_TIMEOUT_MS) }
        DelayMeasurement(((System.nanoTime() - start) / 1_000_000).coerceAtLeast(1))
    } catch (error: Exception) {
        DelayMeasurement(-1, TestFailure.from(error))
    }
}
