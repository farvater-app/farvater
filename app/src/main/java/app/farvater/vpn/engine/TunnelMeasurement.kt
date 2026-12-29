package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.xray.LocalProxyAuth
import app.farvater.vpn.data.ProbeUrls
import app.farvater.vpn.net.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

@Serializable
data class ProbeStats(
    val queueMs: Long,
    val startupMs: Long,
    val coldMs: Long?,
    val attempts: Int,
    val successes: Int,
    val medianMs: Long? = null,
    val spreadMs: Long? = null,
    val payloadVerified: Boolean? = null,
)

internal data class ProbePolicy(val timeoutMs: Long = 4_000, val repeats: Int = 3, val retryMs: Long = 200) {
    init {
        require(timeoutMs in 1..10_000 && repeats in 3..5 && retryMs in 0..1_000)
    }
}

internal object TunnelMeasurement {
    private const val SIZE = 65536L
    private const val PAYLOAD = "https://raw.githubusercontent.com/farvater-app/farvater/v1.0.35/docs/showcase-light.jpg"
    private const val SHA256 = "245659c8ac4c2b2bee97485f0e7939420c8275e465c6f375b67d2726c35f7341"

    fun standard(url: String) = url == ProbeUrls.GOOGLE || url == ProbeUrls.CLOUDFLARE

    fun accepted(response: Response, url: String): Boolean {
        if (response.request.url.toString() != url || response.priorResponse != null) return false
        if (response.code == 204) return response.body?.contentLength() == 0L
        if (standard(url) || response.code != 200) return false
        val body = response.body ?: return false
        return !body.source().request(ProbeTokens.MAX_BODY_BYTES + 1L)
    }

    internal fun verifyPayload(response: Response): Boolean {
        if (response.code != 206 || response.header("Content-Range") != "bytes 0-65535/167918") return false
        val body = response.body ?: return false
        if (body.contentLength() != SIZE) return false
        return body.source().readByteString(SIZE).sha256().hex() == SHA256
    }

    internal fun summarize(times: List<Long>, attempts: Int, cold: Long?, queue: Long, startup: Long,
        verified: Boolean?): ProbeStats {
        val sorted = times.sorted()
        val median = if (sorted.isEmpty()) null else
            (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
        return ProbeStats(queue, startup, cold, attempts, times.size, median,
            if (sorted.size < 2) null else sorted.last() - sorted.first(), verified)
    }

    internal fun retryBudget(timeoutMs: Long, elapsedMs: Long, bulk: Boolean): Long {
        if (!bulk) return timeoutMs
        val remaining = timeoutMs - elapsedMs.coerceAtLeast(0)
        return if (remaining >= timeoutMs / 2 && remaining > 0) remaining else 0
    }

    private fun elapsed(start: Long) = (System.nanoTime() - start) / 1_000_000

    suspend fun run(node: ProxyNode, profile: NodeProfile?, url: String, deep: Boolean,
        lane: ProbeLane, queuedAt: Long): TestResult = withContext(Dispatchers.IO) {
        fun skipped(reason: TestFailure) = TestResult(node.id, -1, TestMethod.REAL, reason = reason)
        if (!ProbeClient.isAvailable || deep && !standard(url)) return@withContext skipped(TestFailure.UNSUPPORTED)
        val account = LocalProxyAuth.Account()
        val port = try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        } catch (_: IOException) { return@withContext skipped(TestFailure.BUSY) }
        val config = try {
            ServiceProbe.configuration(node, profile, port, account)
        } catch (e: CancellationException) { throw e }
        catch (_: RuntimeException) { return@withContext skipped(TestFailure.UNSUPPORTED) }
        ProbeClient.measureSession(node.id, config, port, account, url, deep, lane, queuedAt)
    }

    suspend fun sample(id: String, transport: OkHttpClient, url: String, deep: Boolean = false,
        queue: Long = 0, startup: Long = 0, policy: ProbePolicy = ProbePolicy(), bulk: Boolean = false): TestResult {
        require(transport.proxy?.type() == Proxy.Type.SOCKS)
        val pool = ConnectionPool(1, 30, TimeUnit.SECONDS)
        val client = transport.newBuilder().connectionPool(pool).cache(null)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(policy.timeoutMs, TimeUnit.MILLISECONDS)
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (response.code == 408 || response.code == 503) {
                    response.newBuilder().header("Retry-After", "1").build()
                } else response
            }.build()
        val request = Request.Builder().url(url).header("Cache-Control", "no-cache").build()
        var failure = TestFailure.UNKNOWN
        suspend fun once(timeoutMs: Long = policy.timeoutMs): Long? = try {
            val start = System.nanoTime()
            val call = client.newCall(request)
            call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
            call.await { response ->
                if (accepted(response, url)) elapsed(start).coerceAtLeast(1)
                else {
                    failure = TestFailure.BUSY
                    null
                }
            }
        } catch (error: IOException) {
            currentCoroutineContext().ensureActive()
            failure = if (error is java.io.InterruptedIOException) TestFailure.TIMEOUT else TestFailure.from(error)
            null
        }
        try {
            val started = System.nanoTime()
            val cold = once()
            var delayMs = cold
            var attempts = 1
            if (!deep && cold == null && failure in setOf(TestFailure.TIMEOUT, TestFailure.CONNECTION)) {
                val jitter = kotlin.random.Random.nextLong(policy.retryMs + 1)
                if (retryBudget(policy.timeoutMs, elapsed(started) + jitter, bulk) > 0) {
                    delay(jitter)
                    val remaining = retryBudget(policy.timeoutMs, elapsed(started), bulk)
                    if (remaining > 0) {
                        attempts++
                        delayMs = once(remaining)
                    }
                }
            }
            val stats = if (deep && cold != null) {
                val times = (1..policy.repeats).mapNotNull { once() }
                val verified = if (times.isEmpty()) false else try {
                    val data = Request.Builder().url(PAYLOAD).header("Range", "bytes=0-65535")
                        .header("Accept-Encoding", "identity").build()
                    client.newCall(data).await(::verifyPayload)
                } catch (_: IOException) { false }
                summarize(times, policy.repeats, cold, queue, startup, verified).also {
                    delayMs = it.medianMs.takeIf { verified }
                    if (!verified) failure = TestFailure.BUSY
                }
            } else ProbeStats(queue, startup, cold, attempts, if (delayMs != null) 1 else 0)
            currentCoroutineContext().ensureActive()
            return TestResult(id, delayMs ?: -1, TestMethod.REAL,
                reason = if (delayMs == null) failure else TestFailure.UNKNOWN, stats = stats,
                control = standard(url))
        } finally {
            pool.evictAll()
        }
    }
}
