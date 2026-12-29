package app.farvater.vpn.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.LinkProperties
import app.farvater.vpn.core.model.NetMode
import android.os.Build
import android.os.Process
import app.farvater.vpn.App
import app.farvater.vpn.vpn.TunnelCoordinator
import app.farvater.vpn.vpn.VpnBus
import app.farvater.vpn.vpn.VpnState
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

enum class RouteState { UNKNOWN, OFFLINE, PORTAL, VPN, BLOCKED, ONLINE }

data class NetworkAssessment(
    val route: RouteState = RouteState.UNKNOWN,
    val epoch: Long = 0,
    val mode: NetMode? = null,
    val checkedAt: Long = 0,
    val reason: BlockSignal? = null,
    val previousMode: NetMode? = null,
    val previousAt: Long = 0,
) {
    fun fresh(now: Long) = route == RouteState.ONLINE && mode != null && checkedAt > 0 &&
        now - checkedAt in 0L until 600_000L

    internal fun withMeasurement(observed: NetworkAssessment, result: NetMode?, at: Long, reason: BlockSignal? = null): NetworkAssessment =
        if (route == RouteState.ONLINE && observed.route == route && observed.epoch == epoch && at > 0) {
            copy(mode = result, checkedAt = at, reason = if (result == null) reason else null,
                previousMode = result ?: mode ?: previousMode,
                previousAt = if (result != null) at else if (mode != null) checkedAt else previousAt)
        } else this

    internal fun reusable(observed: NetworkAssessment, now: Long) =
        observed.route == route && observed.epoch == epoch && fresh(now) && now - checkedAt < 60_000L

    internal fun withPreviousForDisplay(previous: NetworkAssessment): NetworkAssessment =
        if ((route == RouteState.UNKNOWN || route == RouteState.VPN) && previous.mode != null && previous.checkedAt > 0) {
            copy(mode = previous.mode, checkedAt = previous.checkedAt)
        } else this
}

internal class DefaultRoute<T : Any> {
    private var current: T? = null
    private var capabilities = RouteState.UNKNOWN
    private var blocked = false
    private var transport: Int? = null
    private var link: Int? = null
    var invalidations = 0L
        private set
    private var physical: T? = null
    private var previousCapabilities = RouteState.UNKNOWN
    var state = NetworkAssessment()
        private set

    private fun update(changed: Boolean = false) {
        val route = if (blocked) RouteState.BLOCKED else capabilities
        if (!changed && state.route == route && !(blocked && capabilities != previousCapabilities)) return
        previousCapabilities = capabilities
        if (capabilities == RouteState.PORTAL || capabilities == RouteState.OFFLINE ||
            capabilities == RouteState.ONLINE && physical != null &&
            (physical != current || changed && (state.route == RouteState.ONLINE || blocked))) {
            invalidations++
        }
        if (capabilities == RouteState.ONLINE) physical = current
        state = NetworkAssessment(route, state.epoch + 1)
    }

    fun available(network: T) {
        if (network == current) return
        current = network
        blocked = false
        transport = null
        link = null
        capabilities = RouteState.UNKNOWN
        update(changed = true)
    }

    fun capabilities(network: T, route: RouteState, transports: Int) {
        if (network != current) return
        val changed = transport != null && transport != transports
        transport = transports
        capabilities = route
        update(changed)
    }

    fun link(network: T, signature: Int) {
        if (network != current) return
        val changed = link != null && link != signature
        link = signature
        if (changed) update(changed = true)
    }

    fun blocked(network: T, value: Boolean) {
        if (network != current) return
        blocked = value
        update()
    }

    fun lost(network: T) {
        if (network != current) return
        current = null
        blocked = false
        capabilities = RouteState.OFFLINE
        update()
    }
}

internal class NetworkContext(context: Context) {
    private val network = ProbeNetwork(context)
    private val settings = App.prefs.settings
    private val detected = App.prefs.lastNetMode
    private val profiles = App.prefs.nodeProfiles
    private val policy = app.farvater.vpn.data.GalsPolicy.from(settings)
    private val sources = App.repo.snapshots.value

    fun sameProfile(nodeId: String) = profiles[nodeId] == App.prefs.profileFor(nodeId)

    fun current(nodeId: String? = null): Boolean {
        val now = App.prefs.settings
        return network.current() && now.netMode == settings.netMode && App.prefs.lastNetMode == detected &&
            now.testUrl == settings.testUrl && now.encryptedDns == settings.encryptedDns &&
            now.probeMethod == settings.probeMethod && now.routeRules == settings.routeRules &&
            policy.sameBehavior(app.farvater.vpn.data.GalsPolicy.from(now)) &&
            sources === App.repo.snapshots.value && (nodeId == null || sameProfile(nodeId))
    }

    companion object {
        private val changes = MutableStateFlow(0L)
        val revisions = changes.asStateFlow()
        private val main = MainScope()

        fun invalidate(physical: Boolean = false) {
            VpnBus.networkEpoch.incrementAndGet()
            main.launch {
                NodeCheckCoordinator.invalidate()
                NodeCheckCoordinator.healthLock.withLock {
                    with(App.prefs) {
                        nodeHealth = emptyMap()
                        displayChecks = emptyMap()
                        fullNodeChecks = emptyMap()
                        serviceChecks = emptyMap()
                        if (physical) lastNetMode = null
                    }
                }
                changes.value++
            }
        }

        private val routeChanges = MutableStateFlow(NetworkAssessment())
        val route = routeChanges.asStateFlow()

        fun observe(context: Context) {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            val tracker = DefaultRoute<Network>()
            if (cm.activeNetwork == null) routeChanges.value = NetworkAssessment(RouteState.OFFLINE)
            val callback = object : ConnectivityManager.NetworkCallback() {
                private var handled = 0L

                private fun publish() {
                    val next = tracker.state
                    if (next == routeChanges.value) return
                    routeChanges.value = next
                    if (handled != tracker.invalidations) {
                        handled = tracker.invalidations
                        invalidate(physical = true)
                    } else if (next.route == RouteState.BLOCKED) {
                        VpnBus.networkEpoch.incrementAndGet()
                        main.launch { NodeCheckCoordinator.cancel() }
                    }
                }

                override fun onAvailable(network: Network) {
                    tracker.available(network)
                    publish()
                }

                override fun onLost(network: Network) {
                    tracker.lost(network)
                    publish()
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val status = when {
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) -> RouteState.VPN
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) -> RouteState.PORTAL
                        !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> RouteState.OFFLINE
                        else -> RouteState.ONLINE
                    }
                    var transports = 0
                    for (type in 0..NetworkCapabilities.TRANSPORT_VPN) {
                        if (caps.hasTransport(type)) transports = transports or (1 shl type)
                    }
                    tracker.capabilities(network, status, transports)
                    publish()
                }

                override fun onLinkPropertiesChanged(network: Network, props: LinkProperties) {
                    tracker.link(network, 31 * props.dnsServers.hashCode() + props.interfaceName.hashCode())
                    publish()
                }

                override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                    tracker.blocked(network, blocked)
                    publish()
                }
            }
            runCatching { cm.registerDefaultNetworkCallback(callback) }
        }

        fun physical(cm: ConnectivityManager): Network? {
            if (route.value.route != RouteState.ONLINE) return null
            val active = cm.activeNetwork ?: return null
            val caps = cm.getNetworkCapabilities(active) ?: return null
            val vpns = cm.allNetworks.filter {
                cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null
            when (VpnBus.state.value) {
                is VpnState.Idle, is VpnState.Failed -> if (vpns.isNotEmpty()) return null
                is VpnState.Connected -> {
                    if (Build.VERSION.SDK_INT < 29 || TunnelCoordinator.lockdownStatus() != false) return null
                    if (vpns.isNotEmpty()) {
                        if (Build.VERSION.SDK_INT < 30) return null
                        val vpn = cm.getNetworkCapabilities(vpns.singleOrNull() ?: return null) ?: return null
                        if (vpn.ownerUid != Process.myUid()) return null
                    }
                }
                else -> return null
            }
            return active
        }
    }
}
