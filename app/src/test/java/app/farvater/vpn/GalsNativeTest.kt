package app.farvater.vpn

import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.engine.GalsPlan
import app.farvater.vpn.engine.NativeSample
import app.farvater.vpn.engine.TestFailure
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class GalsNativeTest {
    private val raw = """{"Delay":42,"Cold":70,"Attempts":3,"Successes":2,"Median":42,"Spread":14,"Verified":true,"Failure":"UNKNOWN"}"""

    @Test fun bindingPreservesStatsAndRequiresVerifiedPayload() {
        val result = NativeSample.decode(raw, "one", true, 10, 15)
        assertTrue(result.confirmed)
        assertEquals(42L, result.delayMs)
        assertEquals(15L, result.stats?.startupMs)
        assertEquals(2, result.stats?.successes)
        for (bad in listOf(null, "", "{}", raw.replace("true", "false"), raw.replace("42,", "0,"))) {
            val check = NativeSample.decode(bad, "one", true, 0, 0)
            assertFalse(check.confirmed)
        }
        assertEquals(TestFailure.STALE, NativeSample.decode(null, "one", false, 0, 0).reason)
    }

    private val nodes = List(8) { i ->
        ProxyNode("n$i", Protocol.HYSTERIA2, "n$i", "node$i.example.test", 443,
            "test", params = emptyMap(), raw = "hy2://test")
    }

    @Test fun groupStartsWithLiveNodeAndBoundsParallelism() = runBlocking {
        for (parallel in listOf(true, false)) {
            var active = 0
            var peak = 0
            val visited = mutableListOf<String>()
            val live = nodes.last()
            GalsPlan.checkCandidates(nodes, live, parallel) {
                visited.add(it.id)
                peak = maxOf(peak, ++active)
                yield()
                if (it == live) assertEquals(1, active)
                active--
            }
            assertEquals(live.id, visited.first())
            assertEquals(nodes.size, visited.size)
            assertEquals(nodes.size, visited.toSet().size)
            assertEquals(if (parallel) 2 else 1, peak)
        }
    }

    @Test fun cancellingGroupReleasesBothWorkersAndStartsNoMore() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        var started = 0
        var finished = 0
        val job = launch {
            GalsPlan.checkCandidates(nodes, null, true) {
                if (++started == 2) entered.complete(Unit)
                try { awaitCancellation() } finally { finished++ }
            }
        }
        withTimeout(3_000) { entered.await() }
        job.cancelAndJoin()
        assertEquals(2, started)
        assertEquals(2, finished)
    }
}
