package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.model.canFragment
import app.farvater.vpn.core.model.canMux
import app.farvater.vpn.core.model.usesFingerprint
import app.farvater.vpn.core.xray.LocalProxyAuth
import app.farvater.vpn.core.xray.XrayConfigBuilder
import app.farvater.vpn.net.await
import app.farvater.vpn.net.orDefault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

data class PathResult(
    val profile: NodeProfile?,
    val telegramBlocked: Boolean = false,
    val dnsBlocked: Boolean = false,
    val speedBps: Long = 0,
    val partial: NodeProfile? = null,
    val deferred: Boolean = false,
    val delayMs: Long = -1,
    val targetCheck: app.farvater.vpn.data.ServiceCheck? = null,
)

object Pathfinder {
    private enum class Verdict { OK, NO_DATA, NO_TELEGRAM, NO_DNS, DEFERRED }

    private class Check(val verdict: Verdict, val dns: String? = null, val speedBps: Long = 0)

    private const val PAYLOAD = 256 * 1024
    private const val ENOUGH = 200 * 1024
    private const val TELEGRAM = "https://api.telegram.org/"
    private val urls = listOf(
        "https://speed.cloudflare.com/__down?bytes=$PAYLOAD",
        "https://proof.ovh.net/files/1Mb.dat",
        "https://fsn1-speed.hetzner.com/100MB.bin",
    )

    private val base by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun variants(node: ProxyNode, saved: NodeProfile?, ordinaryBlocking: Boolean): List<NodeProfile> = buildList {
        saved?.copy(dns = null)?.let(::add)
        add(NodeProfile())
        if (ordinaryBlocking && node.canFragment) add(NodeProfile(fragment = true))
        if (node.usesFingerprint) {
            add(NodeProfile(fingerprint = "firefox"))
            add(NodeProfile(fingerprint = "edge"))
        }
        if (node.canMux) add(NodeProfile(mux = true))
    }.distinct()

    suspend fun find(
        node: ProxyNode,
        saved: NodeProfile?,
        ordinaryBlocking: Boolean,
        checkDns: Boolean = true,
        limit: Int = 4,
        onTry: (NodeProfile) -> Unit = {},
    ): PathResult {
        val dns = if (checkDns) XrayConfigBuilder.dnsOrder(saved?.dns) else null
        for (profile in variants(node, saved, ordinaryBlocking).take(limit)) {
            onTry(profile)
            val result = check(node, profile, dns)
            when (result.verdict) {
                Verdict.OK -> return PathResult(profile.copy(dns = result.dns), speedBps = result.speedBps)
                Verdict.NO_TELEGRAM -> return PathResult(null, telegramBlocked = true, speedBps = result.speedBps, partial = profile)
                Verdict.NO_DNS -> return PathResult(null, dnsBlocked = true, speedBps = result.speedBps, partial = profile)
                Verdict.NO_DATA -> Unit
                Verdict.DEFERRED -> return PathResult(null, deferred = true)
            }
        }
        return PathResult(null)
    }

    private suspend fun check(node: ProxyNode, profile: NodeProfile, dns: List<String>?): Check = withContext(Dispatchers.IO) {
        val port = freePort() ?: return@withContext Check(Verdict.NO_DATA)
        val account = LocalProxyAuth.Account()
        val config = XrayConfigBuilder.build(node, directRuServices = false, encryptedDns = false, profile = profile, socksPort = port, account = account)
        val probe = try {
            ProbeLaunch.await({ ProbeClient.startProbe(config) }, ProbeClient::stopProbe, deferOnTimeout = true)
        } catch (_: ProbeDeferredException) {
            return@withContext Check(Verdict.DEFERRED)
        } ?: return@withContext Check(Verdict.NO_DATA)
        LocalProxyAuth.open(port, account) { ProbeClient.alive(probe) }
        try {
            val client = base.newBuilder().proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))).build()
            val speed = measureSpeed(client)
            when {
                speed == null -> Check(Verdict.NO_DATA)
                !reachable(client, TELEGRAM) -> Check(Verdict.NO_TELEGRAM, speedBps = speed)
                dns == null -> Check(Verdict.OK, speedBps = speed)
                else -> DohProbe.firstAnswering(client, dns)?.let { Check(Verdict.OK, it, speed) } ?: Check(Verdict.NO_DNS, speedBps = speed)
            }
        } finally {
            LocalProxyAuth.close(port, account)
            ProbeClient.stopProbe(probe)
        }
    }

    internal suspend fun measureSpeed(client: OkHttpClient): Long? {
        for (url in urls) {
            val start = System.nanoTime()
            val bytes = download(client, url)
            if (bytes >= ENOUGH) {
                return bytes * 1_000_000_000L / (System.nanoTime() - start).coerceAtLeast(1)
            }
        }
        return null
    }

    internal suspend fun reachable(client: OkHttpClient, url: String): Boolean = orDefault(false) {
        client.newBuilder().followRedirects(false).build()
            .newCall(Request.Builder().url(url).head().build()).await { response ->
                val redirect = response.header("Location")?.toHttpUrlOrNull()
                response.isSuccessful || (response.code in setOf(301, 302, 303, 307, 308) &&
                    redirect?.scheme == "https" && redirect.host == "core.telegram.org" &&
                    redirect.port == 443 && redirect.username.isEmpty() && redirect.password.isEmpty() &&
                    redirect.encodedPath in setOf("/bots", "/bots/", "/bots/api"))
            }
    }

    private suspend fun download(client: OkHttpClient, url: String): Int = orDefault(0) {
        client.newCall(Request.Builder().url(url).header("Range", "bytes=0-${PAYLOAD - 1}").build()).await { response ->
            if (!response.isSuccessful) return@await 0
            val source = response.body?.byteStream() ?: return@await 0
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (total < PAYLOAD) {
                val n = source.read(buffer, 0, minOf(buffer.size, PAYLOAD - total))
                if (n < 0) break
                total += n
            }
            total
        }
    }

    private fun freePort(): Int? = runCatching {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
    }.getOrNull()
}
