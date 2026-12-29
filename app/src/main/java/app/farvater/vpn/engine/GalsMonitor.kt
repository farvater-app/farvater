package app.farvater.vpn.engine

import android.content.Context
import android.os.SystemClock
import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.core.model.NetModeChoice
import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.data.GalsGroup
import app.farvater.vpn.data.GalsPolicy
import app.farvater.vpn.data.GalsStrategy
import app.farvater.vpn.data.Prefs
import app.farvater.vpn.data.SubscriptionRepository
import app.farvater.vpn.vpn.VpnBus
import app.farvater.vpn.vpn.VpnState
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class GalsMonitor(
    private val context: Context,
    private val prefs: Prefs,
    private val repository: SubscriptionRepository,
    private val liveCheck: suspend (ProxyNode, NodeProfile?, GalsGroup, String, Boolean) -> PathResult = GalsProbe::live,
    private val candidateCheck: suspend (AutomaticContext, GalsGroup, String, Boolean, ProbeLane) -> PathResult =
        { checked, group, url, dns, lane ->
            GalsProbe.findInLane(checked.node, checked.profile, checked.mode == NetMode.BLACK, dns, group, url, 2, lane)
        },
) {
    internal var recovery = RecoveryPolicy()
    private var previousEpoch = VpnBus.networkEpoch.get()
    private data class Reserve(val context: AutomaticContext, val profile: NodeProfile, val observedAt: Long)
    private var reserve: Reserve? = null
    private var cursor = 0

    suspend fun check(session: VpnState.Connected, activate: (AutomaticContext) -> Unit): Boolean? {
        val settings = prefs.settings
        val policy = GalsPolicy.from(settings)
        val group = policy.group ?: return null
        val mode = when (settings.netMode) {
            NetModeChoice.AUTO -> NetMode.entries.firstOrNull { it.name == prefs.lastNetMode }
            else -> NetMode.valueOf(settings.netMode.name)
        }
        val epoch = VpnBus.automaticEpoch.get()
        val network = ProbeNetwork(context)
        val stop = VpnBus.stopEpoch.get()
        val saved = prefs.profileFor(session.node.id)
        fun current() = session == VpnBus.state.value && epoch == VpnBus.automaticEpoch.get() &&
            network.current() && stop == VpnBus.stopEpoch.get() &&
            policy.sameBehavior(GalsPolicy.from(prefs.settings)) && prefs.profileFor(session.node.id) == saved &&
            prefs.lastNode == session.node && VpnBus.request.value == null
        if (!current()) return null
        if (previousEpoch != VpnBus.networkEpoch.get()) {
            reserve = null
            previousEpoch = VpnBus.networkEpoch.get()
            recovery.observe(true, SystemClock.elapsedRealtime())
            recovery.prefer("", false)
        }
        val live = liveCheck(session.node, saved, group, settings.testUrl, settings.encryptedDns)
        if (!current() || live.deferred) return null
        val healthy = live.profile != null
        val phase = recovery.observe(healthy, SystemClock.elapsedRealtime())
        if (phase == RecoveryPolicy.State.SUSPECT) return false
        if (healthy && (!settings.autoSwitch || !group.periodicOptimization || NodeCheckCoordinator.state.value.active ||
                phase == RecoveryPolicy.State.COOLDOWN)) {
            recovery.prefer("", false)
            return true
        }
        if (!healthy && !settings.autoSwitch) return false
        val reason = if (healthy) AutomaticReason.OPTIMIZATION else AutomaticReason.FAILOVER

        fun select(candidate: Reserve): Boolean = synchronized(Prefs.selectionLock) {
            if (!current() || !candidate.context.valid(prefs, repository)) return@synchronized false
            if (healthy && NodeCheckCoordinator.state.value.active) return@synchronized false
            if (!prefs.settings.autoSwitch) return@synchronized false
            val command = candidate.context.withProbeResult(candidate.profile, reason)
            if (!command.valid(prefs, repository)) return@synchronized false
            recovery.switched(SystemClock.elapsedRealtime())
            activate(command)
            true
        }

        val cached = reserve?.takeIf { !healthy && it.context.valid(prefs, repository) &&
            SystemClock.elapsedRealtime() - it.observedAt in 0..group.intervalSeconds * 2_000L }
        val sources = buildSet {
            add(ProxyNode.MANUAL_SOURCE)
            addAll(prefs.userSources.map { it.id })
            if (settings.communityEnabled) addAll(prefs.enabledSources)
        }
        sources.filter { (group.allSources || it in group.sourceIds) && it !in repository.snapshots.value }
            .forEach { repository.loadSnapshot(it) }
        val nodes = AutomaticNodes.candidates(prefs, repository, mode, policy).filter { it.id != session.node.id }
        if (nodes.isEmpty()) return healthy
        if (cached != null) cursor = nodes.indexOfFirst { it == cached.context.node }.coerceAtLeast(0)
        val attempts = if (healthy) 1 else minOf(2, nodes.size)
        repeat(attempts) {
            currentCoroutineContext().ensureActive()
            if (!current()) return null
            val index = cursor.mod(nodes.size)
            cursor = (index + 1) % nodes.size
            val node = nodes[index]
            val checked = AutomaticContext.capture(network, node, prefs, repository, mode, policy, reason) ?: return@repeat
            val lane = if (healthy) ProbeLane.NORMAL else ProbeLane.RECOVERY
            val result = candidateCheck(checked, group, settings.testUrl, settings.encryptedDns, lane)
            currentCoroutineContext().ensureActive()
            if (result.deferred || !current()) {
                recovery.prefer(node.id, false)
                return null
            }
            val profile = result.profile ?: run {
                recovery.prefer(node.id, false)
                return@repeat
            }
            if (!checked.valid(prefs, repository)) return@repeat
            val next = Reserve(checked, profile, SystemClock.elapsedRealtime())
            reserve = next
            val improved = if (group.strategy == GalsStrategy.THROUGHPUT) GalsPlan.worthSwitching(live.speedBps, result.speedBps)
                else recovery.improves(live.delayMs, result.delayMs)
            val switch = !healthy || recovery.prefer(node.id, improved)
            if (!switch && improved) cursor = index
            if (switch && select(next)) {
                reserve = null
                return healthy
            }
        }
        return healthy
    }
}
