package app.farvater.vpn

import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.engine.BlockSignal
import app.farvater.vpn.engine.BlockingDetector
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class BlockingDetectorTest {
    @Test fun whiteListModeIsDetected() {
        val verdict = BlockingDetector.resolve(listOf(BlockSignal.PASS, BlockSignal.PASS),
            listOf(BlockSignal.TIMEOUT, BlockSignal.TIMEOUT))
        assertEquals(NetMode.WHITE, verdict.mode)
        assertEquals(BlockSignal.TIMEOUT, verdict.signal)
    }

    @Test fun blackListModeIsDetected() {
        val verdict = BlockingDetector.resolve(listOf(BlockSignal.TIMEOUT, BlockSignal.TIMEOUT),
            listOf(BlockSignal.PASS, BlockSignal.PASS))
        assertEquals(NetMode.BLACK, verdict.mode)
    }

    @Test fun frozenConnectionCountsAsBlocked() {
        val verdict = BlockingDetector.resolve(listOf(BlockSignal.FROZEN, BlockSignal.FROZEN),
            listOf(BlockSignal.PASS, BlockSignal.PASS))
        assertEquals(NetMode.BLACK, verdict.mode)
        assertEquals(BlockSignal.FROZEN, verdict.signal)
    }

    @Test fun readTimeoutIsFrozenWhileConnectTimeoutIsBlocked() {
        assertEquals(BlockSignal.FROZEN, BlockingDetector.signalOf(SocketTimeoutException("timeout")))
        assertEquals(BlockSignal.FROZEN, BlockingDetector.signalOf(SocketTimeoutException("Read timed out")))
        assertEquals(BlockSignal.TIMEOUT, BlockingDetector.signalOf(SocketTimeoutException("connect timed out")))
    }

    @Test fun dnsFailureAndSuccessAreRecognized() {
        assertEquals(BlockSignal.DNS_FAILURE, BlockingDetector.signalOf(UnknownHostException("host")))
        assertEquals(BlockSignal.PASS, BlockingDetector.signalOf(null))
    }
}
