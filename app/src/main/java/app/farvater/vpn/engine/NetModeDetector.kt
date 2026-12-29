package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NetMode
import android.net.ConnectivityManager
import app.farvater.vpn.App
import app.farvater.vpn.net.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.Proxy
import java.util.concurrent.TimeUnit

object NetModeDetector {
    private const val SAMPLE = ProbeTokens.SAMPLE_BYTES
    private const val ENOUGH = ProbeTokens.ENOUGH_BYTES

    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .build()

    private val foreign = listOf(
        "https://dl.google.com/chrome/install/latest/chrome_installer.exe",
        "https://speed.cloudflare.com/__down?bytes=$SAMPLE",
        "https://raw.githubusercontent.com/farvater-app/farvater/v1.0.35/docs/showcase-light.jpg",
    )
    private val domestic = listOf(
        "https://ya.ru/",
        "https://vk.com/",
        "https://www.gosuslugi.ru/",
    )

    suspend fun detect(): NetMode? = measure()?.mode

    internal suspend fun measure(): BlockingVerdict? = withContext(Dispatchers.IO) {
        val cm = App.instance.getSystemService(ConnectivityManager::class.java)
        val epoch = ProbeNetwork(App.instance)
        val route = NetworkContext.route.value
        val mode = App.prefs.settings.netMode
        val network = runCatching { NetworkContext.physical(cm) }.getOrNull() ?: return@withContext null
        fun current() = route == NetworkContext.route.value && epoch.current() &&
            mode == App.prefs.settings.netMode && runCatching { NetworkContext.physical(cm) == network }.getOrDefault(false)
        val bound = client.newBuilder().socketFactory(network.socketFactory)
            .dns(object : okhttp3.Dns {
                override fun lookup(hostname: String) = network.getAllByName(hostname).toList()
            })
            .connectionPool(okhttp3.ConnectionPool()).build()
        try {
            val first = round(bound, ::current)
            delay(300)
            if (!current()) return@withContext null
            val second = round(bound, ::current)
            if (current()) first.confirm(second) else null
        } finally {
            bound.connectionPool.evictAll()
        }
    }

    private suspend fun round(bound: OkHttpClient, current: () -> Boolean) = coroutineScope {
        val signals = (foreign + domestic).map { url -> async {
            if (!current()) return@async BlockSignal.UNKNOWN
            val download = url in foreign
            val request = Request.Builder().url(url).apply {
                if (download) header("Range", "bytes=0-${SAMPLE - 1}") else head()
            }.build()
            try {
                bound.newCall(request).await { response ->
                    when {
                        !response.isSuccessful -> BlockSignal.HTTP_UNAVAILABLE
                        !download -> BlockSignal.PASS
                        downloadResult(response) == BlockSignal.PASS -> BlockSignal.PASS
                        else -> BlockSignal.INCOMPLETE
                    }
                }
            } catch (error: IOException) {
                BlockingDetector.signalOf(error)
            }
        } }.awaitAll()
        ProbeRound(signals.take(foreign.size), signals.drop(foreign.size))
    }

    internal fun downloadResult(response: Response): BlockSignal {
        if (!response.isSuccessful) return BlockSignal.UNKNOWN
        val body = response.body ?: return BlockSignal.UNKNOWN
        if (body.contentLength() in 0L until ENOUGH.toLong()) return BlockSignal.UNKNOWN
        return if (body.source().request(ENOUGH.toLong())) BlockSignal.PASS else BlockSignal.UNKNOWN
    }
}
