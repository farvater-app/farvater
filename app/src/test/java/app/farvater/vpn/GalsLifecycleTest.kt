package app.farvater.vpn

import app.farvater.vpn.data.NodeHealth
import app.farvater.vpn.engine.*
import org.junit.Assert.*
import org.junit.Test

class GalsLifecycleTest {
    private fun online() = DefaultRoute<String>().apply {
        available("one")
        capabilities("one", RouteState.ONLINE, 1)
        link("one", 10)
    }

    @Test fun restrictingTheAppDoesNotEraseCompletedChecks() {
        val route = online()
        val before = route.state
        route.blocked("one", true)
        assertEquals(RouteState.BLOCKED, route.state.route)
        route.link("one", 10)
        route.capabilities("one", RouteState.ONLINE, 1)
        route.blocked("one", false)
        assertEquals(RouteState.ONLINE, route.state.route)
        assertTrue(route.state.epoch > before.epoch)
        assertEquals(0L, route.invalidations)
    }

    @Test fun changesDuringBackgroundStillInvalidateHistory() {
        val changes = listOf<DefaultRoute<String>.() -> Unit>(
            { link("one", 11) },
            { capabilities("one", RouteState.ONLINE, 2) },
            { capabilities("one", RouteState.PORTAL, 1) },
            { lost("one") },
            { available("two"); capabilities("two", RouteState.ONLINE, 1) },
        )
        for (change in changes) {
            val route = online()
            route.blocked("one", true)
            route.change()
            route.blocked("one", false)
            assertTrue(route.invalidations > 0)
        }
    }

    @Test fun restoreCompletedBatchesWithoutPromotingSocketsOrCustomChecks() {
        val time = 10_000L
        val tcp = TestResult("a", 9, TestMethod.TCP, time, endpointOnly = true)
        val custom = TestResult("b", 50, TestMethod.REAL, time, control = false)
        val first = NodeHealth.record(emptyMap(), "WHITE", listOf(tcp), time)
        val all = NodeHealth.record(first, "WHITE", listOf(custom, tcp.copy(nodeId = "c")), time)
        assertEquals(setOf("a"), NodeHealth.forDisplay(first, "WHITE", true, time).keys)
        val restored = NodeHealth.forDisplay(all, "WHITE", true, time)
        assertEquals(setOf("a", "c"), restored.keys)
        assertTrue(restored.values.all { it.alive && it.endpointOnly && !it.confirmed })
        assertFalse(NodeHealth.forDisplay(all, "WHITE", false, time).getValue("b").confirmed)
        assertTrue(NodeHealth.forDisplay(all, "BLACK", true, time).isEmpty())
        assertTrue(NodeHealth.forDisplay(all, "WHITE", true, time + NodeHealth.TTL_MS).isEmpty())
    }

    @Test fun bulkLimitsAndRetriesRespectPressureAndRemainingTime() {
        assertEquals(6, NodeTester.bulkWorkers(16, true))
        assertEquals(6, NodeTester.bulkWorkers(32, true))
        assertEquals(7, NodeTester.bulkWorkers(32, false))
        assertEquals(2, NodeTester.bulkWorkers(8, false))
        assertEquals(0L, TunnelMeasurement.retryBudget(4000, 4000, true))
        assertEquals(0L, TunnelMeasurement.retryBudget(4000, 2100, true))
        assertEquals(3200L, TunnelMeasurement.retryBudget(4000, 800, true))
        assertEquals(4000L, TunnelMeasurement.retryBudget(4000, 4000, false))
        val capacity = ProbeCapacity()
        val timeout = TestResult("a", -1, TestMethod.REAL, reason = TestFailure.TIMEOUT,
            stats = ProbeStats(0, 12, null, 1, 0))
        repeat(8) { capacity.observe(timeout, true, true) }
        assertEquals(6, capacity.limit)
        capacity.observe(timeout, false, true)
        assertEquals(4, capacity.limit)
        repeat(8) { capacity.observe(timeout.copy(reason = TestFailure.BUSY), true, true) }
        assertEquals(4, capacity.limit)
    }
}
