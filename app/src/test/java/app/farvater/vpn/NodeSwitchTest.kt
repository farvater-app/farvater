package app.farvater.vpn

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.farvater.vpn.core.parser.LinkParser
import app.farvater.vpn.ui.MainViewModel
import app.farvater.vpn.ui.UiState
import app.farvater.vpn.vpn.TunnelCoordinator
import app.farvater.vpn.vpn.VpnBus
import app.farvater.vpn.vpn.VpnState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowVpnService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "ru")
class NodeSwitchTest {
    private lateinit var vm: MainViewModel
    private lateinit var state: MutableStateFlow<UiState>
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun prepare() {
        prepareRuntime(app)
        vm = MainViewModel(app)
        @Suppress("UNCHECKED_CAST")
        state = MainViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }
            .get(vm) as MutableStateFlow<UiState>
    }

    @After fun finish() {
        vm.viewModelScope.cancel()
    }

    @Test fun switchingNodeWhileConnectedStartsTheNewTunnel() {
        ShadowVpnService.setPrepareResult(null)
        val current = LinkParser.parse("vless://test@current.example.test:443?security=tls")!!
        val next = LinkParser.parse("vless://test@next.example.test:443?security=tls")!!
        state.value = state.value.copy(nodes = listOf(current, next), selectedId = current.id, savedNode = current)
        App.prefs.selectNode(current)
        VpnBus.state.value = VpnState.Connected(current, 1L)
        val before = state.value.message
        vm.select(next)
        assertEquals(before, state.value.message)
        assertEquals(TunnelCoordinator.ACTION_START, shadowOf(app).nextStartedService?.action)
    }

    @Test fun switchingNodeWhileDisconnectedOnlyChangesTheSelection() {
        ShadowVpnService.setPrepareResult(null)
        val current = LinkParser.parse("vless://test@current.example.test:443?security=tls")!!
        val next = LinkParser.parse("vless://test@next.example.test:443?security=tls")!!
        state.value = state.value.copy(nodes = listOf(current, next), selectedId = current.id, savedNode = current)
        App.prefs.selectNode(current)
        VpnBus.state.value = VpnState.Idle
        val before = state.value.message
        vm.select(next)
        assertEquals(before, state.value.message)
        assertNull(shadowOf(app).nextStartedService)
        assertEquals(next.id, App.prefs.selectedNodeId)
    }
}
