package app.farvater.vpn

import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.engine.*
import app.farvater.vpn.data.ServiceCheck
import app.farvater.vpn.data.ServiceChecks
import app.farvater.vpn.data.ServiceReason
import app.farvater.vpn.data.ServiceVerdict
import app.farvater.vpn.ui.eligibleFailures
import app.farvater.vpn.ui.mergeChecks
import org.junit.Assert.*
import org.junit.Test

class NodeQualityTest {
    private val now = 100_000_000L
    private val node = ProxyNode("a", Protocol.VLESS, "a", "node.example", 443, "id", raw = "")
    private val recent = TestResult("a", 50, TestMethod.REAL, now)

    @Test fun displayOrderMatchesPreviousComparatorWithOneLookupPerNode() {
        val nodes = List(1000) { node.copy(id = it.toString()) }.shuffled(kotlin.random.Random(35))
        val samples = nodes.mapNotNull { n ->
            val i = n.id.toInt()
            val r = recent.copy(nodeId = n.id, delayMs = 1L + i % 71)
            when (i % 9) {
                0 -> null
                1 -> r.copy(delayMs = -1)
                2 -> r.copy(method = TestMethod.TCP, endpointOnly = true)
                3 -> r.copy(reason = TestFailure.BUSY, delayMs = -1)
                4 -> r.copy(at = now - NodeQuality.STALE_WINDOW_MS)
                5 -> r.copy(control = false)
                else -> r
            }
        }.associateBy { it.nodeId }
        var reads = 0
        val results = object : Map<String, TestResult> by samples {
            override fun get(key: String): TestResult? = samples[key].also { reads++ }
        }
        val expected = nodes.sortedWith(compareBy<ProxyNode>(
            { n ->
                val r = results[n.id]
                when {
                    r == null || !r.evaluated -> 2
                    !r.alive -> 3
                    r.confirmed -> 0
                    else -> 1
                }
            },
            { n -> results[n.id]?.let {
                if (it.confirmed) -NodeQuality.score(it, now).coerceAtLeast(Long.MIN_VALUE + 1) else it.delayMs
            } ?: Long.MAX_VALUE },
        ))
        val baseline = reads
        reads = 0
        assertEquals(expected, NodeQuality.orderForDisplay(nodes, results, now))
        assertEquals(nodes.size, reads)
        assertTrue(expected === NodeQuality.orderForDisplay(expected, samples, now))
        assertTrue(baseline > reads)
        println("Display order lookups for 1000 nodes: $baseline -> $reads")
    }

    @Test fun keepOrderMatchesStableSortWithLargeChangedLists() {
        val previous = List(4000) { node.copy(id = it.toString()) }.shuffled(kotlin.random.Random(35))
        val nodes = List(4000) { node.copy(id = (it + 1000).toString()) }.shuffled(kotlin.random.Random(36))
        val index = previous.withIndex().associate { it.value.id to it.index }
        val expected = nodes.sortedBy { index[it.id] ?: Int.MAX_VALUE }
        assertEquals(expected, NodeQuality.keepOrder(previous, nodes))
        val duplicates = nodes + nodes.first()
        assertEquals(duplicates.sortedBy { index[it.id] ?: Int.MAX_VALUE }, NodeQuality.keepOrder(previous, duplicates))
        val duplicatePrevious = previous + previous.first()
        val duplicateIndex = duplicatePrevious.withIndex().associate { it.value.id to it.index }
        assertEquals(nodes.sortedBy { duplicateIndex[it.id] ?: Int.MAX_VALUE }, NodeQuality.keepOrder(duplicatePrevious, nodes))
    }

    @Test fun progressReusesUnchangedChecksAndSeparatesTransientResults() {
        val current = mapOf("a" to recent)
        val transient = mapOf(
            "b" to recent.copy(nodeId = "b", endpointOnly = true),
            "c" to recent.copy(nodeId = "c", control = false),
            "d" to recent.copy(nodeId = "d", reason = TestFailure.BUSY),
        )
        val batch = current + transient
        assertSame(current, mergeChecks(current, batch, transient = false))
        assertSame(transient, mergeChecks(transient, batch, transient = true))
        assertSame(current, mergeChecks(current, mapOf("a" to recent.copy(at = now - 1)), false))
        val failed = recent.copy(delayMs = -1)
        assertEquals(mapOf("a" to failed), mergeChecks(current, mapOf("a" to failed), false))
        assertEquals(recent, current.getValue("a"))
        assertEquals(transient, mergeChecks(emptyMap(), batch, true))
    }

    @Test fun servicePlanStopsAfterTenDueNodes() {
        val nodes = List(1000) { node.copy(id = it.toString()) }
        val targets = ServiceChecks.builtIn
        val responded = ServiceCheck(ServiceVerdict.RESPONDED, ServiceReason.PAGE, now)
        for (fresh in listOf(0, 37, 999, 1000)) {
            val stored = nodes.take(fresh).flatMap { n ->
                targets.map { ServiceChecks.key("ANY", n.id, it) to responded }
            }.toMap()
            var reads = 0
            val history = object : Map<String, ServiceCheck> by stored {
                override fun get(key: String): ServiceCheck? = stored[key].also { reads++ }
            }
            val previous = nodes.mapNotNull { n ->
                targets.filter { ServiceChecks.due(history[ServiceChecks.key("ANY", n.id, it)], now) }
                    .takeIf { it.isNotEmpty() }?.let { n to it }
            }.take(ServiceChecks.MAX_NODES)
            val baseline = reads
            reads = 0
            assertEquals(previous, ServiceChecks.plan(nodes, targets, history, "ANY", now))
            assertEquals(minOf(nodes.size, fresh + ServiceChecks.MAX_NODES) * targets.size, reads)
            println("Service lookups with $fresh fresh nodes: $baseline -> $reads")
        }
    }

    @Test fun onlyFailuresNeedSourceChecks() {
        val nodes = List(1000) { node.copy(id = "$it", sourceId = "sub" + it % 100) }
        for (count in listOf(0, 1, 1000)) {
            val failed = nodes.take(count).mapTo(HashSet()) { it.id }
            var calls = 0
            fun allowed(n: ProxyNode): Boolean {
                calls++
                return n.sourceId != "sub5"
            }
            val expected = nodes.filter(::allowed).map { it.id }.intersect(failed)
            val baseline = calls
            calls = 0
            assertEquals(expected, eligibleFailures(nodes, failed, null, null, ::allowed))
            assertEquals(count, calls)
            println("Source checks with $count failures: $baseline -> $calls")
            val protectedIds = nodes.filter { it.id == "0" || it.sourceId == "sub3" }.map { it.id }.toSet()
            assertEquals(expected - protectedIds, eligibleFailures(nodes, failed, "0", "sub3", ::allowed))
        }
    }

    @Test fun ageNeverImprovesTheScore() {
        val scores = listOf(0L, NodeQuality.FRESH_WINDOW_MS - 1, NodeQuality.FRESH_WINDOW_MS,
            NodeQuality.STALE_WINDOW_MS - 1, NodeQuality.STALE_WINDOW_MS).map {
            NodeQuality.score(recent.copy(at = now - it), now)
        }
        assertTrue(scores.zipWithNext().all { (a, b) -> a >= b })
        assertTrue(NodeQuality.score(recent, now) > NodeQuality.score(recent.copy(delayMs = 90), now))
    }

    @Test fun finishingLastDoesNotWinTheBatch() {
        val faster = recent.copy(at = now - 30_000)
        assertTrue(NodeQuality.score(faster, now) > NodeQuality.score(recent.copy(delayMs = 80), now))
        val unstable = recent.copy(delayMs = 10, stats = ProbeStats(0, 0, 10, 3, 2, 10))
        assertTrue(NodeQuality.score(faster, now) > NodeQuality.score(unstable, now))
    }

    @Test fun searchRanksOnlyMatchingNodesAndKeepsUnknownsInOrder() {
        val b = node.copy(id = "b")
        val c = node.copy(id = "c")
        val results = mapOf("a" to recent, "hidden" to recent.copy(nodeId = "hidden", delayMs = 1))
        assertEquals(listOf(node, b, c), NodeQuality.rankMatches(listOf(b, node, c), results, now))
        val checked = results + ("c" to recent.copy(nodeId = "c", delayMs = 5))
        assertEquals(listOf(c, node, b), NodeQuality.rankMatches(listOf(b, node, c), checked, now))
    }

    @Test fun aFutureTimestampCannotWinAutomaticSelection() {
        val future = recent.copy(at = now + 1)
        assertFalse(NodeQuality.isFresh(future, now))
        assertNull(NodeQuality.bestId(mapOf(node.id to future), now))
    }

    @Test fun expiredResultsCannotWinByDefaultOrBecomeBackups() {
        val expired = mapOf(node.id to recent.copy(at = now - NodeQuality.STALE_WINDOW_MS))
        assertNull(NodeQuality.bestId(expired, now))
        assertTrue(Failover.pick(listOf(node), expired, emptySet(), now = now, fails = emptyMap(), useQuality = true).isEmpty())
        assertNull(GalsPlan.fallback(listOf(node), expired, emptySet(), emptySet(), emptyMap(), now, emptyMap(), true))
    }

    @Test fun scoutWaitsForTheCurrentRunEvenWhenCachedResultsAreRecent() {
        fun next(at: Long) = GalsPlan.next(listOf(node), mapOf(node.id to recent.copy(at = at)),
            emptySet(), emptySet(), emptySet(), emptySet(), now, emptyMap(), true, since = now - 100)
        assertNull(next(now - 101))
        assertEquals(node, next(now - 100))
    }

    @Test fun failedNodeCannotWinOnPartialSpeedAlone() {
        assertNull(GalsPlan.fallback(listOf(node), emptyMap(), setOf(node.id), setOf(node.id),
            mapOf(node.id to 500L), now, emptyMap(), true))
    }
}
