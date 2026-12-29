package app.farvater.vpn

import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.engine.*
import app.farvater.vpn.engine.BlockSignal.*
import org.junit.Assert.*
import org.junit.Test

class NetworkConsensusTest {
    private val up = List(3) { PASS }
    private val down = List(3) { TIMEOUT }
    private fun round(foreign: List<BlockSignal>, domestic: List<BlockSignal> = up) = ProbeRound(foreign, domestic)

    @Test fun oneBrokenEndpointDoesNotVetoTwoStableDownloads() {
        for (error in listOf(DNS_FAILURE, TLS_FAILURE, HTTP_UNAVAILABLE, INCOMPLETE, TIMEOUT, REJECTED)) {
            val r = round(listOf(PASS, PASS, error))
            assertEquals(NetMode.BLACK, r.confirm(r).mode)
        }
    }

    @Test fun neverConfirmAllowlistAfterAnySuccessfulDownload() {
        val first = round(down)
        assertEquals(NetMode.WHITE, first.confirm(round(listOf(REJECTED, TIMEOUT, DNS_FAILURE))).mode)
        for (i in down.indices) {
            val other = round(down.mapIndexed { index, signal -> if (i == index) PASS else signal })
            assertNull(first.confirm(other).mode)
            assertNull(other.confirm(first).mode)
        }
    }

    @Test fun quorumMustUseTheSameSitesInBothRounds() {
        val a = listOf(PASS, PASS, TIMEOUT)
        val b = listOf(TIMEOUT, PASS, PASS)
        assertNull(round(a).confirm(round(b)).mode)
        assertNull(round(down, a).confirm(round(down, b)).mode)
        assertNull(round(up).confirm(round(down)).mode)
    }

    @Test fun networkFailuresAreNotAnAllowlist() {
        val outage = round(down, down)
        assertEquals(UNREACHABLE, outage.confirm(outage).signal)
        assertNull(outage.confirm(outage).mode)
        for (signal in listOf(DNS_FAILURE, TLS_FAILURE, HTTP_UNAVAILABLE, INCOMPLETE)) {
            val failed = round(List(3) { signal })
            assertNull(failed.confirm(failed).mode)
            assertEquals(signal, failed.confirm(failed).signal)
        }
    }

    @Test fun historicalModeNeverBecomesCurrentAfterFailure() {
        val route = NetworkAssessment(RouteState.ONLINE, 4)
        val good = route.withMeasurement(route, NetMode.WHITE, 1000)
        val failed = good.withMeasurement(route, null, 2000, DNS_FAILURE)
        assertTrue(good.reusable(route, 1001))
        assertFalse(good.reusable(route, 61000))
        assertFalse(good.reusable(route.copy(epoch = 5), 1001))
        assertFalse(failed.reusable(route, 2001))
        assertNull(failed.mode)
        assertEquals(1000L, failed.previousAt)
        assertEquals(NetMode.WHITE, failed.previousMode)
        assertEquals(DNS_FAILURE, failed.reason)
        for (state in RouteState.values().filter { it != RouteState.ONLINE }) {
            val other = route.copy(route = state)
            assertEquals(other, other.withMeasurement(route, NetMode.WHITE, 3000))
        }
    }
}
