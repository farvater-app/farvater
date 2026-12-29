package app.farvater.vpn

import android.app.Application
import app.farvater.vpn.data.NodeHealth
import app.farvater.vpn.data.Prefs
import app.farvater.vpn.engine.TestMethod
import app.farvater.vpn.engine.TestResult
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], application = Application::class)
class GalsPersistenceTest {
    @Test fun reopenAfterPartialAndFinishedBatches() {
        val app = RuntimeEnvironment.getApplication()
        val writer = Prefs(app)
        val now = System.currentTimeMillis()
        val tunnel = TestResult("one", 121, TestMethod.REAL, now)
        val tcp = TestResult("one", 27, TestMethod.TCP, now + 1, endpointOnly = true)
        writer.nodeHealth = NodeHealth.record(emptyMap(), "WHITE", listOf(tunnel), now)
        for (i in 1..2) {
            writer.displayChecks = NodeHealth.record(writer.displayChecks, "WHITE",
                listOf(tcp.copy(nodeId = if (i == 1) "one" else "two")), now + 1)
            val reader = Prefs(app)
            val restored = NodeHealth.forDisplay(reader.displayChecks, "WHITE", true, now + 2)
            assertEquals(i, restored.size)
            assertEquals(27L, restored.getValue("one").delayMs)
            assertFalse(restored.getValue("one").confirmed)
            assertEquals(tunnel, NodeHealth.results(reader.nodeHealth, "WHITE", now + 2)["one"])
            assertTrue(NodeHealth.forDisplay(reader.displayChecks, "BLACK", true, now + 2).isEmpty())
        }
        writer.displayChecks = emptyMap()
        assertTrue(Prefs(app).displayChecks.isEmpty())
    }
}
