package app.farvater.vpn.engine

import app.farvater.vpn.core.model.NetMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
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
        "https://raw.githubusercontent.com/farvater-app/farvater/main/README.md",
    )
    private val domestic = listOf(
        "https://ya.ru/",
        "https://vk.com/",
        "https://www.gosuslugi.ru/",
    )

    suspend fun detect(): NetMode? = detectVerdict().mode

    internal suspend fun detectVerdict(): BlockingVerdict {
        val foreignSignals = probeAll(foreign, ::downloadSignal)
        val domesticSignals = probeAll(domestic, ::reachableSignal)
        return BlockingDetector.resolve(foreignSignals, domesticSignals)
    }

    private suspend fun probeAll(urls: List<String>, check: (String) -> BlockSignal): List<BlockSignal> = channelFlow {
        urls.forEach { url -> launch { send(runInterruptible(Dispatchers.IO) { check(url) }) } }
    }.toList()

    private fun reachableSignal(url: String): BlockSignal = runCatching {
        client.newCall(Request.Builder().url(url).head().build()).execute().use { BlockSignal.PASS }
    }.getOrElse { BlockingDetector.signalOf(it) }

    private fun downloadSignal(url: String): BlockSignal = runCatching {
        val request = Request.Builder().url(url).header("Range", "bytes=0-${SAMPLE - 1}").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use BlockSignal.REJECTED
            val source = response.body?.byteStream() ?: return@use BlockSignal.REJECTED
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (total < ENOUGH) {
                val n = source.read(buffer)
                if (n < 0) break
                total += n
            }
            if (total >= ENOUGH) BlockSignal.PASS else BlockSignal.REJECTED
        }
    }.getOrElse { BlockingDetector.signalOf(it) }
}
