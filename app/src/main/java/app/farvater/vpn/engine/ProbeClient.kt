package app.farvater.vpn.engine

import android.app.ActivityManager
import android.content.ContentProviderClient
import android.content.Context
import android.os.Binder
import android.os.Bundle
import app.farvater.vpn.BuildConfig
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import app.farvater.vpn.core.xray.LocalProxyAuth
import java.io.File

internal object ProbeClient {
    private val base by lazy { OkHttpClient() }
    @Volatile private var context: Context? = null
    private val requests = java.util.concurrent.Semaphore(7, true)
    private val recoveryRequests = java.util.concurrent.Semaphore(1, true)
    fun init(application: Context) { context = application.applicationContext }

    private fun installed(name: String) = context?.applicationInfo?.nativeLibraryDir?.let { File(it, name).isFile } == true
    val isAvailable get() = installed("libgojni.so")
    val bridgeInstalled get() = installed("libhev-socks5-tunnel.so")
    val version: String? get() = if (isAvailable) BuildConfig.XRAY_CORE_VERSION else null
    private val capacity = ProbeCapacity()
    val measurementParallelism get() = if (context?.getSystemService(ActivityManager::class.java)?.isLowRamDevice != false)
        1 else capacity.limit

    fun observe(result: TestResult) {
        val memory = context?.getSystemService(ActivityManager::class.java) ?: return
        if (memory.isLowRamDevice) return
        val info = ActivityManager.MemoryInfo()
        memory.getMemoryInfo(info)
        capacity.observe(result, !info.lowMemory && info.availMem > info.threshold * 2)
    }

    private fun acquire(): ContentProviderClient? = context?.let {
        it.contentResolver.acquireUnstableContentProviderClient(it.packageName + ".probes")
    }

    private class Handle(val client: ContentProviderClient, val owner: Binder, val server: android.os.IBinder, val startupMs: Long)

    fun alive(value: Any?): Boolean = (value as? Handle)?.server?.isBinderAlive == true

    fun startProbe(config: String, lane: ProbeLane = ProbeLane.NORMAL): Any? {
        val client = acquire() ?: return null
        val owner = Binder()
        var started = false
        try {
            val answer = CorePayload.send(config) {
                it.putBinder("owner", owner)
                it.putBoolean("recovery", lane == ProbeLane.RECOVERY)
                client.call("start", null, it)
            }
            if (answer?.getBoolean("busy") == true) throw ProbeDeferredException()
            val server = answer?.getBinder("server") ?: return null
            started = answer.getBoolean("started")
            return if (started) Handle(client, owner, server, answer.getLong("startupMs")) else null
        } catch (_: android.os.RemoteException) {
            return null
        } finally {
            if (!started) client.close()
        }
    }

    fun stopProbe(value: Any?) {
        val handle = value as? Handle ?: return
        handle.client.use { client ->
            runCatching { client.call("stop", null, Bundle().apply { putBinder("owner", handle.owner) }) }
        }
    }

    suspend fun measureSession(id: String, config: String, port: Int, account: LocalProxyAuth.Account, url: String,
        deep: Boolean, lane: ProbeLane, queuedAt: Long): TestResult {
        fun skipped(reason: TestFailure) = TestResult(id, -1, TestMethod.REAL, reason = reason)
        val handle = try {
            ProbeLaunch.await({ startProbe(config, lane) }, ::stopProbe,
                deferOnTimeout = true, recovery = lane == ProbeLane.RECOVERY)
        } catch (_: ProbeDeferredException) { null } ?: return skipped(TestFailure.BUSY)
        return try {
            currentCoroutineContext().ensureActive()
            LocalProxyAuth.open(port, account) { alive(handle) }
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
            val startup = (handle as Handle).startupMs
            val client = base.newBuilder().proxy(proxy).build()
            val queue = ((System.nanoTime() - queuedAt) / 1_000_000 - startup).coerceAtLeast(0)
            val result = TunnelMeasurement.sample(id, client, url, deep, queue, startup)
            if (alive(handle)) result else skipped(TestFailure.STALE)
        } finally {
            LocalProxyAuth.close(port, account)
            withContext(NonCancellable) { stopProbe(handle) }
        }
    }

    fun measureDelayDetailed(config: String, url: String) = measure(config, url, false)
    fun measureRecovery(config: String, url: String) = measure(config, url, true)

    private fun measure(config: String, url: String, recovery: Boolean): DelayMeasurement {
        val slots = if (recovery) recoveryRequests else requests
        try {
            if (!slots.tryAcquire(4, java.util.concurrent.TimeUnit.SECONDS)) return DelayMeasurement(-1, TestFailure.BUSY)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return DelayMeasurement(-1, TestFailure.STALE)
        }
        return try {
            acquire()?.use { client ->
                CorePayload.send(config) {
                    it.putBoolean("recovery", recovery)
                    client.call("measure", url, it)
                }?.let { DelayMeasurement(it.getLong("ms", -1), TestFailure.valueOf(it.getString("reason")!!)) }
            } ?: DelayMeasurement(-1, TestFailure.STALE)
        } catch (_: android.os.RemoteException) {
            DelayMeasurement(-1, TestFailure.STALE)
        } catch (_: IllegalStateException) {
            DelayMeasurement(-1, TestFailure.STALE)
        } catch (_: java.io.IOException) {
            DelayMeasurement(-1, TestFailure.BUSY)
        } finally {
            slots.release()
        }
    }
}
