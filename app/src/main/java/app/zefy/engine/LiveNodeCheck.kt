package app.zefy.engine

import app.zefy.core.model.ProxyNode
import app.zefy.vpn.VpnBus
import app.zefy.vpn.VpnState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object LiveNodeCheck {
    suspend fun measure(node: ProxyNode, url: String): TestResult {
        val session = (VpnBus.state.value as? VpnState.Connected)?.takeIf { it.node.id == node.id }
            ?: return TestResult(node.id, -1, TestMethod.REAL, reason = TestFailure.STALE)
        val epoch = VpnBus.stopEpoch.get()
        val result = try {
            withContext(Dispatchers.IO) { NodeTester.measureLiveLatency(node, url) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            TestResult(node.id, -1, TestMethod.REAL, reason = TestFailure.from(error))
        }
        return if (VpnBus.state.value == session && VpnBus.stopEpoch.get() == epoch) result
            else TestResult(node.id, -1, TestMethod.REAL, reason = TestFailure.STALE)
    }
}
