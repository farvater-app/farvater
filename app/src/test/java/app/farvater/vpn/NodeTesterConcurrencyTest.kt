package app.farvater.vpn

import android.app.Application
import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.parser.LinkParser
import app.farvater.vpn.engine.NodeTester
import app.farvater.vpn.engine.ProbeClient
import app.farvater.vpn.engine.ProbeLane
import app.farvater.vpn.engine.TestResult
import app.farvater.vpn.engine.TestMethod
import app.farvater.vpn.core.xray.LocalProxyAuth
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [NodeTesterConcurrencyTest.Core::class],
    instrumentedPackages = ["app.farvater.vpn.engine.ProbeClient"] , qualifiers = "ru")
class NodeTesterConcurrencyTest {
    @Test fun idleWorkersRetireAndCanBeRecreated() {
        val pool = NodeTester.workerPool(25)
        try {
            assertEquals(48, pool.maximumPoolSize)
            val first = pool.submit<Thread> { Thread.currentThread() }.get(3, TimeUnit.SECONDS)
            first.join(3000)
            assertFalse(first.isAlive)
            assertEquals(0, pool.poolSize)
            val second = pool.submit<Thread> { Thread.currentThread() }.get(3, TimeUnit.SECONDS)
            assertNotSame(first, second)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun savedProfileIsAppliedToTheConfigurationMeasuredByTheCore() {
        Core.reset(1)
        Core.release.countDown()
        val node = LinkParser.parse("vless://test@profile.example.test:443?security=tls")!!
        val result = runBlocking {
            NodeTester.testAll(listOf(node), "https://probe.example.test/", 1,
                mapOf(node.id to NodeProfile(fingerprint = "firefox"))).toList().single()
        }
        assertTrue(result.alive)
        assertTrue(Core.configurations.single().contains("\"fingerprint\":\"firefox\""))
    }

    @Test
    fun explicitTcpTestsTheEndpointWithoutLaunchingXray() = runBlocking {
        Core.reset(1)
        java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()).use { listener ->
            val node = LinkParser.parse("vless://test@127.0.0.1:${listener.localPort}?security=tls")!!
            val result = NodeTester.userCheck(listOf(node), "https://unused.example.test/", 1, emptyMap(),
                app.farvater.vpn.data.ProbeMethod.TCP).toList().single()
            assertEquals(app.farvater.vpn.engine.TestMethod.TCP, result.method)
            assertTrue(result.alive)
        }
        assertTrue(Core.configurations.isEmpty())
    }

    @Test
    fun udpNodeDoesNotGetATcpVerdictOrLoseHealth() = runBlocking {
        Core.reset(1)
        val result = NodeTester.userCheck(nodes(false, false).take(1), "https://unused.example.test/", 1,
            emptyMap(), app.farvater.vpn.data.ProbeMethod.TCP).toList().single()
        assertFalse(result.evaluated)
        assertFalse(result.alive)
        assertTrue(Core.configurations.isEmpty())
    }

    @Test
    fun explicitHttpsUsesSavedProfileEvenWhenEndpointTcpIsUnreachable() = runBlocking {
        Core.reset(1)
        Core.release.countDown()
        val node = LinkParser.parse("vless://test@unresolved.invalid:443?security=tls")!!
        val result = NodeTester.userCheck(listOf(node), "https://probe.example.test/", 1,
            mapOf(node.id to NodeProfile(fingerprint = "firefox")), app.farvater.vpn.data.ProbeMethod.HTTPS).toList().single()
        assertEquals(app.farvater.vpn.engine.TestMethod.REAL, result.method)
        assertTrue(Core.configurations.single().contains("firefox"))
    }

    @Test
    fun configuredConcurrencyIsClampedToTheInitialBudget() {
        exercise(concurrency = 0, sameSni = false, sameHost = false, expected = 1)
        exercise(concurrency = 8, sameSni = false, sameHost = false, expected = 2)
        exercise(concurrency = 100, sameSni = false, sameHost = false, expected = 4)
    }

    @Test
    fun sameSniCannotExceedTheInitialBudget() {
        exercise(concurrency = 16, sameSni = true, sameHost = false, expected = 4)
    }

    @Test
    fun sameHostLimitsCoreChecksToThree() {
        exercise(concurrency = 16, sameSni = false, sameHost = true, expected = 3)
    }

    @Test
    fun cancellationInterruptsActiveChecksAndDoesNotPublishResults() = runBlocking {
        Core.reset(4)
        val queue = nodes(false, false, 1000)
        val result = async(Dispatchers.Default) { NodeTester.testAll(queue, "https://example.test/", 4).toList() }
        try {
            assertTrue(Core.entered.await(5, TimeUnit.SECONDS))
            result.cancelAndJoin()
            assertTrue(result.isCancelled)
            assertEquals(4, Core.configurations.size)
            assertEquals(0, Core.active.get())
        } finally {
            Core.release.countDown()
            result.cancelAndJoin()
        }
    }

    @Test
    fun brokenCachedNodeCannotAbortTheNextHttpsCheck() = runBlocking {
        Core.reset(1)
        Core.release.countDown()
        val good = nodes(false, false).first()
        val stale = good.copy(id = "stale", raw = """{"outbounds":[]}""")
        val checked = NodeTester.userCheck(listOf(stale, good), "https://probe.example.test/", 1, emptyMap(),
            app.farvater.vpn.data.ProbeMethod.HTTPS).toList().associateBy { it.nodeId }
        assertFalse(checked.getValue(stale.id).evaluated)
        assertTrue(checked.getValue(good.id).alive)
    }

    @Test
    fun manualHttpsWaitsItsTurnOnALowMemoryDevice() = runBlocking {
        Core.reset(1)
        Core.parallelism = 1
        val checked = async(Dispatchers.Default) {
            NodeTester.userCheck(nodes(false, false), "https://probe.example.test/", 32, emptyMap(),
                app.farvater.vpn.data.ProbeMethod.HTTPS).toList()
        }
        try {
            assertTrue(Core.entered.await(5, TimeUnit.SECONDS))
            assertFalse(Core.overLimit.await(250, TimeUnit.MILLISECONDS))
            Core.release.countDown()
            assertEquals(40, checked.await().count { it.alive })
        } finally {
            Core.release.countDown()
            checked.cancelAndJoin()
        }
    }

    @Test
    fun duplicateSubscriptionsPublishAllAliasesWithoutRepeatingWork() = runBlocking {
        val queue = nodes(false, false, 20).let { source ->
            List(1000) { i -> source[i % source.size].copy(id = i.toString()) }
        }
        Core.reset(4)
        Core.release.countDown()
        val results = NodeTester.userCheck(queue, app.farvater.vpn.data.ProbeUrls.GOOGLE, 16,
            emptyMap(), app.farvater.vpn.data.ProbeMethod.HTTPS).toList()
        assertEquals(queue.map { it.id }.toSet(), results.map { it.nodeId }.toSet())
        assertEquals(20, Core.configurations.size)
        assertTrue(Core.peak.get() <= 4)
        assertEquals(0, Core.active.get())
    }

    @Test fun autoLeavesOneSlotForPathfinderOnCapableDevices() = runBlocking {
        Core.reset(6)
        Core.parallelism = 7
        val job = async(Dispatchers.Default) {
            NodeTester.testAll(nodes(false, false), app.farvater.vpn.data.ProbeUrls.GOOGLE, 32).toList()
        }
        try {
            assertTrue(Core.entered.await(5, TimeUnit.SECONDS))
            assertFalse(Core.overLimit.await(150, TimeUnit.MILLISECONDS))
            Core.release.countDown()
            assertEquals(40, job.await().size)
            assertEquals(6, Core.peak.get())
        } finally {
            Core.release.countDown()
            job.cancelAndJoin()
        }
    }

    @Test
    fun emptyListCompletesWithoutCoreCalls() = runBlocking {
        Core.reset(1)
        assertTrue(NodeTester.testAll(emptyList(), "https://example.test/", 16).toList().isEmpty())
        assertEquals(0, Core.peak.get())
    }

    private fun exercise(concurrency: Int, sameSni: Boolean, sameHost: Boolean, expected: Int, maximum: Int = expected) = runBlocking {
        Core.reset(expected)
        val result = async(Dispatchers.Default) { NodeTester.testAll(nodes(sameSni, sameHost), "https://example.test/", concurrency).toList() }
        try {
            assertTrue(Core.entered.await(5, TimeUnit.SECONDS))
            if (sameHost) assertFalse(Core.overLimit.await(200, TimeUnit.MILLISECONDS))
            Core.release.countDown()
            val completed = result.await()
            assertEquals(40, completed.size)
            assertEquals(40, completed.map { it.nodeId }.toSet().size)
            assertTrue(completed.all { it.alive })
            assertTrue("peak=${Core.peak.get()}, maximum=$maximum", Core.peak.get() <= maximum)
            assertEquals(0, Core.active.get())
        } finally {
            Core.release.countDown()
            result.cancelAndJoin()
        }
    }

    private fun nodes(sameSni: Boolean, sameHost: Boolean, size: Int = 40) = List(size) { index ->
        ProxyNode("n$index", Protocol.HYSTERIA2, "n$index", if (sameHost) "node.example.test" else "node$index.example.test", 443,
            "test", params = mapOf("sni" to if (sameSni) "sni.example.test" else "sni$index.example.test"), raw = "hy2://test")
    }

    @Implements(value = ProbeClient::class, isInAndroidSdk = false)
    internal class Core {
        @Implementation
        fun isAvailable() = true

        @Implementation
        fun getMeasurementParallelism() = parallelism

        @Implementation
        fun measureSession(id: String, config: String, port: Int, account: LocalProxyAuth.Account,
            url: String, deep: Boolean, lane: ProbeLane, queuedAt: Long, continuation: Continuation<TestResult>): Any? {
            val suspended: suspend () -> TestResult = {
                configurations += config
                TestResult(id, runInterruptible { measureDelay(config, url) }, TestMethod.REAL)
            }
            return suspended.startCoroutineUninterceptedOrReturn(continuation)
        }

        private fun measureDelay(config: String, url: String): Long {
            val count = active.incrementAndGet()
            peak.accumulateAndGet(count, ::maxOf)
            if (count > limit) overLimit.countDown()
            entered.countDown()
            try {
                check(release.await(10, TimeUnit.SECONDS))
                return 10
            } finally {
                active.decrementAndGet()
            }
        }

        companion object {
            val configurations = java.util.concurrent.CopyOnWriteArrayList<String>()
            val active = AtomicInteger()
            val peak = AtomicInteger()
            lateinit var entered: CountDownLatch
            lateinit var release: CountDownLatch
            lateinit var overLimit: CountDownLatch
            var parallelism = 4
            var limit = 0

            fun reset(count: Int) {
                parallelism = 4
                configurations.clear()
                active.set(0)
                peak.set(0)
                entered = CountDownLatch(count)
                release = CountDownLatch(1)
                overLimit = CountDownLatch(1)
                limit = count
            }
        }
    }
}
