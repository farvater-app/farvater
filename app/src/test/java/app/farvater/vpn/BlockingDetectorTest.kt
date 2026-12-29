package app.farvater.vpn

import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.engine.BlockSignal.*
import app.farvater.vpn.engine.BlockingDetector
import app.farvater.vpn.engine.DefaultRoute
import app.farvater.vpn.engine.NetworkAssessment
import app.farvater.vpn.engine.RouteState
import app.farvater.vpn.engine.GalsPlan
import app.farvater.vpn.engine.TestResult
import app.farvater.vpn.engine.TestMethod
import app.farvater.vpn.engine.ProbeStats
import app.farvater.vpn.core.parser.LinkParser
import app.farvater.vpn.engine.NetModeDetector
import app.farvater.vpn.engine.ProbeTokens
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class BlockingDetectorTest {
    @Test fun secondaryLossAndRepeatedCallbacksKeepTheSameEpoch() {
        val route = DefaultRoute<String>()
        route.available("wifi")
        route.capabilities("wifi", RouteState.ONLINE, 2)
        route.link("wifi", 1)
        val first = route.state
        route.lost("cell")
        route.capabilities("wifi", RouteState.ONLINE, 2)
        route.link("wifi", 1)
        assertEquals(first, route.state)
        route.link("wifi", 2)
        assertTrue(route.state.epoch > first.epoch)
        val next = route.state
        route.available("cell")
        route.capabilities("cell", RouteState.ONLINE, 1)
        route.lost("wifi")
        assertEquals(RouteState.ONLINE, route.state.route)
        assertTrue(route.state.epoch > next.epoch)
    }

    @Test fun blockedPortalAndVpnDoNotReusePhysicalAssessment() {
        val route = DefaultRoute<Int>()
        route.available(1)
        route.capabilities(1, RouteState.ONLINE, 2)
        val prior = route.state.copy(mode = NetMode.BLACK, checkedAt = 1_000)
        assertTrue(prior.fresh(2_000))
        assertFalse(prior.fresh(601_000))
        assertFalse(prior.fresh(999))
        route.blocked(1, true)
        assertEquals(RouteState.BLOCKED, route.state.route)
        route.capabilities(1, RouteState.PORTAL, 2)
        route.blocked(1, false)
        assertEquals(RouteState.PORTAL, route.state.route)
        route.available(2)
        route.capabilities(2, RouteState.VPN, 16)
        assertFalse(prior.copy(route = route.state.route).fresh(2_000))
        route.lost(2)
        assertEquals(RouteState.OFFLINE, route.state.route)
        route.available(3)
        route.capabilities(3, RouteState.ONLINE, 1)
        assertTrue(route.state.epoch > prior.epoch)
        assertNull(route.state.mode)
    }

    @Test fun previousAssessmentUnderVpnIsOnlyForDisplay() {
        val prior = NetworkAssessment(RouteState.ONLINE, 1, NetMode.WHITE, 1000)
        val unknown = NetworkAssessment(RouteState.UNKNOWN, 2).withPreviousForDisplay(prior)
        val vpn = NetworkAssessment(RouteState.VPN, 3).withPreviousForDisplay(unknown)
        assertEquals(NetMode.WHITE, vpn.mode)
        assertEquals(1000L, vpn.checkedAt)
        assertFalse(vpn.fresh(2000L))
        assertNull(NetworkAssessment(RouteState.ONLINE, 4).withPreviousForDisplay(vpn).mode)
        for (blocked in listOf(RouteState.OFFLINE, RouteState.BLOCKED, RouteState.PORTAL)) {
            assertNull(NetworkAssessment(blocked, 4).withPreviousForDisplay(vpn).mode)
        }
    }

    @Test fun onlyMeasurementsFromTheCurrentOnlineEpochCanUpdateTheDisplay() {
        val initial = NetworkAssessment(RouteState.ONLINE, 1)
        val measured = initial.withMeasurement(initial, NetMode.WHITE, 1000)
        assertTrue(measured.fresh(2000))
        val vpn = NetworkAssessment(RouteState.VPN, 2).withPreviousForDisplay(measured)
        assertEquals(vpn, vpn.withMeasurement(initial, NetMode.BLACK, 2000))
        assertFalse(vpn.fresh(2000))
        val next = NetworkAssessment(RouteState.ONLINE, 3)
        assertEquals(next, next.withMeasurement(initial, NetMode.BLACK, 2000))
        assertEquals(next, next.withMeasurement(vpn, NetMode.WHITE, 2000))
        assertNull(next.withMeasurement(next, null, 2000).mode)
        assertEquals(NetMode.BLACK, next.withMeasurement(next, NetMode.BLACK, 3000).mode)
    }

    @Test fun ambiguousForeignEvidenceCannotCorroborateEitherMode() {
        for (signal in listOf(TLS_FAILURE, DNS_FAILURE, INCOMPLETE, HTTP_UNAVAILABLE)) {
            assertNull(BlockingDetector.resolve(listOf(PASS, PASS, signal), reachable).mode)
            assertNull(BlockingDetector.resolve(listOf(TIMEOUT, REJECTED, signal), reachable).mode)
        }
    }

    @Test fun searchShortlistRequiresFreshTunnelAndVerifiedPayloadInDeepRound() {
        val nodes = List(1000) { LinkParser.parse("vless://fixture@n$it.example.test:443?security=tls")!! }
        val now = 999_999L
        val results = nodes.mapIndexed { i, node ->
            node.id to TestResult(node.id, i + 1L, TestMethod.REAL, now, stats = ProbeStats(1, 1, 2, 3, 3, 3, 1, true))
        }.toMap().toMutableMap()
        fun change(i: Int, block: (TestResult) -> TestResult) {
            val key = nodes[i].id
            results[key] = block(results.getValue(key))
        }
        change(0) { it.copy(method = TestMethod.TCP) }
        change(1) { it.copy(at = now - 1) }
        change(2) { it.copy(control = false) }
        change(3) { it.copy(stats = it.stats?.copy(payloadVerified = false)) }
        change(4) { it.copy(reason = app.farvater.vpn.engine.TestFailure.BUSY) }
        val quick = GalsPlan.shortlist(nodes, results, now, now, deep = false)
        assertEquals(8, quick.size)
        assertEquals(nodes[3], quick.first())
        assertEquals(nodes.subList(5, 13), GalsPlan.shortlist(nodes, results, now, now, deep = true))
    }

    private val reachable = listOf(PASS, PASS, UNKNOWN)
    private val blocked = listOf(TIMEOUT, REJECTED, UNKNOWN)

    @Test fun foreignDownloadsIndicateOrdinaryModeEvenWhenDomesticSitesWork() {
        assertEquals(NetMode.BLACK, BlockingDetector.resolve(reachable, reachable).mode)
        assertEquals(NetMode.BLACK, BlockingDetector.resolve(reachable, blocked).mode)
    }

    @Test fun mixedResultsAndInfrastructureErrorsDoNotConfirmRestrictions() {
        assertNull(BlockingDetector.resolve(listOf(PASS, PASS, TIMEOUT), reachable).mode)
        for (signal in listOf(TLS_FAILURE, DNS_FAILURE, HTTP_UNAVAILABLE, INCOMPLETE)) {
            assertNull(BlockingDetector.resolve(listOf(signal, signal), reachable).mode)
        }
    }

    @Test fun onlySuccessfulDownloadsReachingTheThresholdCount() {
        fun sample(code: Int, bytes: Int) = Response.Builder()
            .request(Request.Builder().url("https://example.test/").build())
            .protocol(Protocol.HTTP_1_1).code(code).message("sample")
            .body(ByteArray(bytes).toResponseBody()).build().use(NetModeDetector::downloadResult)

        val minimum = ProbeTokens.ENOUGH_BYTES
        assertEquals(UNKNOWN, sample(200, minimum - 1))
        assertEquals(UNKNOWN, sample(429, minimum))
        assertEquals(PASS, sample(206, minimum))
    }

    @Test fun allowlistRequiresDomesticReachabilityAndForeignFailures() {
        assertEquals(NetMode.WHITE, BlockingDetector.resolve(blocked, reachable).mode)
        assertNull(BlockingDetector.resolve(blocked, blocked).mode)
        assertNull(BlockingDetector.resolve(listOf(PASS, TIMEOUT, TIMEOUT), reachable).mode)
        assertNull(BlockingDetector.resolve(listOf(UNKNOWN, UNKNOWN), reachable).mode)
        assertNull(BlockingDetector.resolve(blocked, listOf(PASS)).mode)
        assertEquals(UNKNOWN, BlockingDetector.resolve(emptyList(), emptyList()).signal)
    }
}
