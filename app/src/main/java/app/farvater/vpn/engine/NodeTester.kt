package app.farvater.vpn.engine

import android.os.Process
import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.xray.LocalProxyAuth
import app.farvater.vpn.data.ProbeMethod
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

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
    val stats: ProbeStats? = null,
    val control: Boolean = true,
) {
    val alive: Boolean get() = delayMs > 0
    val confirmed: Boolean get() = alive && evaluated && method == TestMethod.REAL && control && !endpointOnly
    val evaluated: Boolean get() = reason != TestFailure.BUSY && reason != TestFailure.STALE && reason != TestFailure.UNSUPPORTED
}

object NodeTester {
    private const val TCP_CONCURRENCY = 48
    private val workers = workerPool(60_000L).asCoroutineDispatcher()

    internal fun workerPool(idleMs: Long) = ThreadPoolExecutor(
        TCP_CONCURRENCY, TCP_CONCURRENCY, idleMs, TimeUnit.MILLISECONDS, LinkedBlockingQueue<Runnable>(),
    ) { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "zefy-test").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    private const val TCP_TIMEOUT_MS = 2500

    private const val PER_HOST = 3
    private const val PER_SNI = 6

    fun testAll(nodes: List<ProxyNode>, url: String, concurrency: Int): Flow<TestResult> =
        testAll(nodes, url, concurrency, emptyMap())

    fun testAll(nodes: List<ProxyNode>, url: String, concurrency: Int, profiles: Map<String, NodeProfile>): Flow<TestResult> =
        measureNodes(nodes, url, concurrency, profiles, ProbeMethod.AUTO)

    fun userCheck(nodes: List<ProxyNode>, url: String, concurrency: Int, profiles: Map<String, NodeProfile>, method: ProbeMethod): Flow<TestResult> =
        if (method == ProbeMethod.AUTO) testAll(nodes, url, concurrency, profiles)
        else measureNodes(nodes, url, concurrency, profiles, method)

    internal fun batches(nodes: List<ProxyNode>, profiles: Map<String, NodeProfile>): Collection<List<ProxyNode>> =
        nodes.groupBy { node ->
            node.copy(id = "", name = "", sourceId = "", raw = if (node.isJson) node.raw else "") to profiles[node.id]
        }.values

    private val active = MutableStateFlow(0)

    internal fun budget(setting: Int, capacity: Int): Int = when (setting) {
        8 -> 2
        16 -> 4
        else -> setting
    }.coerceIn(1, capacity)

    private suspend fun withSlot(block: suspend () -> TestResult): TestResult {
        while (true) {
            val used = active.first { it < ProbeClient.measurementParallelism }
            if (active.compareAndSet(used, used + 1)) break
        }
        return try { block() } finally { active.update { it - 1 } }
    }

    private fun measureNodes(nodes: List<ProxyNode>, url: String, concurrency: Int, profiles: Map<String, NodeProfile>,
        method: ProbeMethod): Flow<TestResult> = channelFlow {
        val queuedAt = System.nanoTime()
        val batches = withContext(Dispatchers.Default) { NodeTester.batches(nodes, profiles).toList() }
        val tcpOnly = method == ProbeMethod.TCP
        val limit = if (tcpOnly) TCP_CONCURRENCY else budget(concurrency, ProbeClient.measurementParallelism)
        val hostGates = ConcurrentHashMap<String, Semaphore>()
        val sniGates = ConcurrentHashMap<String, Semaphore>()
        val cursor = AtomicInteger()
        repeat(minOf(batches.size, concurrency.coerceIn(1, limit))) {
            launch(workers) {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val batch = batches.getOrNull(cursor.getAndIncrement()) ?: break
                    val node = batch.first()
                    val host = hostGates.getOrPut(node.address.lowercase()) { Semaphore(PER_HOST) }
                    val sni = sniGates.getOrPut(handshakeKey(node)) { Semaphore(PER_SNI) }
                    val result = host.withPermit { sni.withPermit {
                        if (tcpOnly) {
                            val tcp = if (node.protocol == Protocol.HYSTERIA2 || node.isJson)
                                DelayMeasurement(-1, TestFailure.UNSUPPORTED)
                            else runInterruptible { tcping(node) }
                            TestResult(node.id, tcp.delayMs, TestMethod.TCP, reason = tcp.reason, endpointOnly = true)
                        } else withSlot {
                            TunnelMeasurement.run(node, profiles[node.id], url, method == ProbeMethod.DEEP,
                                ProbeLane.NORMAL, queuedAt)
                        }
                    } }
                    if (!tcpOnly) ProbeClient.observe(result)
                    for (alias in batch) send(result.copy(nodeId = alias.id))
                }
            }
        }
    }

    val tunnelClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", LocalProxyAuth.probePort)))
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun measureLiveLatency(node: ProxyNode, url: String): TestResult =
        TunnelMeasurement.sample(node.id, tunnelClient, url)

    private fun handshakeKey(node: ProxyNode): String {
        val p = node.params
        return (p["sni"] ?: p["peer"] ?: p["host"])?.takeIf { it.isNotBlank() }?.lowercase() ?: node.address.lowercase()
    }

    fun testRecovery(node: ProxyNode, url: String, profile: NodeProfile?): TestResult = runBlocking {
        TunnelMeasurement.run(node, profile, url, false, ProbeLane.RECOVERY, System.nanoTime())
    }

    private fun tcping(node: ProxyNode): DelayMeasurement = try {
        val start = System.nanoTime()
        Socket().use { it.connect(InetSocketAddress(node.address, node.port), TCP_TIMEOUT_MS) }
        DelayMeasurement(((System.nanoTime() - start) / 1_000_000).coerceAtLeast(1))
    } catch (error: Exception) {
        DelayMeasurement(-1, TestFailure.from(error))
    }
}
