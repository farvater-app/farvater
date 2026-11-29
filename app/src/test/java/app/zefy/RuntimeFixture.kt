package app.zefy

import android.app.Application
import app.zefy.core.model.NetModeChoice
import app.zefy.data.Prefs
import app.zefy.data.SubscriptionRepository
import app.zefy.data.UpdateRepository
import app.zefy.ui.MainViewModel
import app.zefy.vpn.VpnBus
import app.zefy.vpn.VpnState
import kotlinx.coroutines.flow.MutableStateFlow

internal fun prepareRuntime(app: Application) {
    app.getSharedPreferences("farvater", 0).edit().clear().commit()
    app.getSharedPreferences("farvater_health", 0).edit().clear().commit()
    val prefs = Prefs(app)
    prefs.settings = prefs.settings.copy(netMode = NetModeChoice.BLACK, autoUpdates = false, modeNodes = false)
    mapOf("prefs" to prefs, "repo" to SubscriptionRepository(app), "updates" to UpdateRepository(app)).forEach { (name, value) ->
        App::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, value)
    }
    MainViewModel::class.java.getDeclaredField("cachedState").apply { isAccessible = true }.set(null, null)
    for (name in listOf("cachedResults")) {
        @Suppress("UNCHECKED_CAST")
        val flow = MainViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }.get(null) as MutableStateFlow<Any>
        flow.value = emptyMap<String, Any>()
    }
    VpnBus.state.value = VpnState.Idle
    VpnBus.request.value = null
    VpnBus.failedChecks.value = 0
}
