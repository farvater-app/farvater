package app.farvater.vpn

import app.farvater.vpn.engine.NodeTester
import org.junit.Assert.*
import org.junit.Test

class NodeTesterSniLimitTest {
    @Test fun singleNodeKeepsFullParallelism() {
        assertEquals(NodeTester.sniLimit(1), NodeTester.sniLimit(0))
    }

    @Test fun sharedSniReducesParallelHandshakes() {
        val single = NodeTester.sniLimit(1)
        assertTrue(NodeTester.sniLimit(2) < single)
        assertTrue(NodeTester.sniLimit(3) <= NodeTester.sniLimit(2))
        assertTrue(NodeTester.sniLimit(20) <= NodeTester.sniLimit(4))
    }

    @Test fun limitStaysPositive() {
        assertTrue(NodeTester.sniLimit(500) >= 1)
    }
}
