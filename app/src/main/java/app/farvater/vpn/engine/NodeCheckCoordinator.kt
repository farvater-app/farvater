package app.farvater.vpn.engine

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.farvater.vpn.App
import app.farvater.vpn.core.model.NetModeChoice
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.data.AppSettings
import app.farvater.vpn.data.BackupNodes
import app.farvater.vpn.data.NodeHealth
import app.farvater.vpn.data.ProbeMethod
import app.farvater.vpn.data.ServiceCheck
import app.farvater.vpn.data.ServiceChecks
import app.farvater.vpn.data.ServiceReason
import app.farvater.vpn.data.ServiceVerdict
import app.farvater.vpn.vpn.NodeCheckService
import app.farvater.vpn.vpn.VpnBus
import app.farvater.vpn.vpn.VpnState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

data class NodeCheckProgress(val done: Int, val total: Int, val alive: Int)

enum class NodeCheckFailure { START, TIMEOUT, INTERRUPTED }

data class NodeCheckWork(
    val session: Long = 0,
    val active: Boolean = false,
    val mode: String = "",
    val progress: NodeCheckProgress? = null,
    val checking: Set<String> = emptySet(),
    val services: Boolean = false,
    val serviceDone: Int = 0,
    val serviceTotal: Int = 0,
    val results: Map<String, TestResult> = emptyMap(),
    val revision: Long = 0,
    val failure: NodeCheckFailure? = null,
)

object NodeCheckCoordinator {
    const val MAX_DURATION_MS = 30 * 60 * 1000L
    internal val healthLock = Mutex()
    private val serviceLock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(NodeCheckWork())
    val state = _state.asStateFlow()
    private fun TestResult.forRequest(tcpOnly: Boolean): TestResult =
        if (tcpOnly && !endpointOnly) copy(endpointOnly = true) else this

    private var ready = CompletableDeferred<Unit>()
    private var startedAt = 0L
    private var nextJob = 0L
    private val jobs = mutableMapOf<Long, Job>()
    private data class HttpsCheckOrder(val mode: String, val url: String, val ids: LinkedHashSet<String>)
    private var incompleteHttps: HttpsCheckOrder? = null
    private var allJob: Job? = null
    private var serviceJob: Job? = null
    private var serviceGeneration = 0L
    private val singleJobs = mutableMapOf<String, Job>()

    fun testAll(context: Context, nodes: List<ProxyNode>, settings: AppSettings, mode: String,
        connected: ProxyNode?, exempt: Set<String>, allowServices: Boolean, fullScope: Boolean = true,
        shortlist: Int = 0): Job? {
        if (jobs.isNotEmpty() && _state.value.mode != mode) return null
        if (allJob?.isCompleted == false || nodes.isEmpty()) return allJob
        cancelServices()
        val generation = serviceGeneration
        val snapshot = NetworkContext(context)
        val profiles = App.prefs.nodeProfiles
        val tcpOnly = settings.probeMethod == ProbeMethod.TCP
        val job = launch(context, mode) {
            val order = if (shortlist == 0 && settings.probeMethod == ProbeMethod.HTTPS) {
                val ids = nodes.mapTo(LinkedHashSet()) { it.id }
                incompleteHttps?.takeIf { it.mode == mode && it.url == settings.testUrl && it.ids == ids }
                    ?: HttpsCheckOrder(mode, settings.testUrl, ids)
            } else null
            val scheduled = if (order != null && order === incompleteHttps) {
                val byId = nodes.associateBy { it.id }
                order.ids.map(byId::getValue)
            } else nodes
            var done = 0
            var alive = 0
            var confirmed = 0
            var lastFlush = 0L
            val pending = LinkedHashMap<String, TestResult>()
            val finished = LinkedHashMap<String, TestResult>()
            val observed = LinkedHashMap<String, TestResult>()
            suspend fun flush() {
                if (!snapshot.current()) return
                val batch = pending.values.toList()
                pending.clear()
                if (batch.isNotEmpty()) {
                    record(mode, nodes, batch, exempt, snapshot)
                    if (!snapshot.current()) return
                }
                val accepted = batch.filter { snapshot.sameProfile(it.nodeId) }.associateBy(TestResult::nodeId)
                val progress = NodeCheckProgress(done, nodes.size, alive)
                // Publish one consistent snapshot so the UI only sorts the catalogue once.
                _state.update { work ->
                    work.copy(
                        progress = progress.takeIf { work.active },
                        results = if (accepted.isEmpty()) work.results else work.results + accepted,
                        revision = if (accepted.isEmpty()) work.revision else work.revision + 1,
                    )
                }
            }
            suspend fun take(received: TestResult) {
                val result = received.forRequest(tcpOnly)
                if (!snapshot.current()) throw CancellationException("Measurement context changed")
                // After an interruption, retry the nodes that never returned a result first.
                order?.ids?.let { ids ->
                    if (ids.remove(result.nodeId)) ids.add(result.nodeId)
                }
                done++
                if (!snapshot.sameProfile(result.nodeId)) return
                if (result.evaluated) observed[result.nodeId] = result
                if (result.alive) alive++
                if (result.confirmed) confirmed++
                if (!result.evaluated || result.alive || result.nodeId !in exempt || result.nodeId == connected?.id) {
                    pending[result.nodeId] = result
                    if (result.evaluated) finished[result.nodeId] = result
                }
                if (done == 1 || SystemClock.elapsedRealtime() - lastFlush >= 300) {
                    flush()
                    lastFlush = SystemClock.elapsedRealtime()
                }
            }
            _state.update { it.copy(progress = NodeCheckProgress(0, nodes.size, 0)) }
            try {
                val tunnel = connected?.takeUnless { tcpOnly || settings.probeMethod == ProbeMethod.DEEP }?.let { LiveNodeCheck.measure(it, settings.testUrl) }
                if (tunnel != null) take(tunnel)
                val remaining = scheduled.filter { it.id != tunnel?.nodeId }
                val checks = NodeTester.userCheck(remaining, settings.testUrl, settings.concurrency, profiles, settings.probeMethod)
                if (shortlist > 0) {
                    if (confirmed < shortlist) checks.firstOrNull {
                        take(it)
                        confirmed >= shortlist
                    }
                } else checks.collect { take(it) }
            } finally {
                if (order != null) incompleteHttps = order.takeIf { snapshot.current() && done < nodes.size }
                withContext(NonCancellable) { flush() }
                _state.update { it.copy(progress = null) }
            }
            if (!snapshot.current()) return@launch
            healthLock.withLock {
                currentCoroutineContext().ensureActive()
                if (snapshot.current() && TunnelMeasurement.standard(settings.testUrl) && !tcpOnly && fullScope && currentMode() == mode) {
                    val current = when (val vpn = VpnBus.state.value) {
                        is VpnState.Connected -> vpn.node
                        is VpnState.Connecting -> vpn.node
                        else -> null
                    }
                    val protected = exempt + setOfNotNull(connected?.id, current?.id) +
                        if (current != null && App.prefs.userSources.any { it.id == current.sourceId }) {
                            nodes.filter { it.sourceId == current.sourceId }.map { it.id }
                        } else emptyList()
                    NodeHealth.completedCheck(nodes.mapTo(HashSet()) { it.id }, observed.values.filter { snapshot.sameProfile(it.nodeId) }, protected)?.let { full ->
                        App.prefs.fullNodeChecks = App.prefs.fullNodeChecks + (mode to full)
                        _state.update { it.copy(revision = it.revision + 1) }
                    }
                }
            }
            if (allowServices) checkServices(context, nodes.filter {
                snapshot.sameProfile(it.id) && finished[it.id]?.confirmed == true
            }.sortedBy { finished[it.id]?.delayMs }, mode, generation)
        }
        allJob = job
        job?.start()
        return job
    }

    fun testNode(context: Context, node: ProxyNode, settings: AppSettings, mode: String,
        connected: Boolean, exempt: Set<String>): Job? {
        if (singleJobs[node.id]?.isActive == true) return null
        val generation = serviceGeneration
        val snapshot = NetworkContext(context)
        val profiles = App.prefs.nodeProfiles
        val tcpOnly = settings.probeMethod == ProbeMethod.TCP
        val job = launch(context, mode) {
            _state.update { it.copy(checking = it.checking + node.id) }
            try {
                val result = if (connected && !tcpOnly && settings.probeMethod != ProbeMethod.DEEP) LiveNodeCheck.measure(node, settings.testUrl)
                    else NodeTester.userCheck(listOf(node), settings.testUrl, 1, profiles, settings.probeMethod).first().forRequest(tcpOnly)
                if (!snapshot.current(node.id)) return@launch
                if (result.evaluated) record(mode, listOf(node), listOf(result), exempt, snapshot)
                if (!snapshot.current(node.id)) return@launch
                _state.update { it.copy(results = it.results + (node.id to result), revision = it.revision + 1) }
                if (settings.probeMethod != ProbeMethod.DEEP && result.confirmed) checkServices(context, listOf(node), mode, generation)
            } finally {
                _state.update { it.copy(checking = it.checking - node.id) }
            }
        }
        if (job != null) {
            singleJobs[node.id] = job
            job.invokeOnCompletion { if (singleJobs[node.id] === job) singleJobs.remove(node.id) }
            job.start()
        }
        return job
    }

    private suspend fun record(mode: String, nodes: List<ProxyNode>, batch: List<TestResult>, exempt: Set<String>, snapshot: NetworkContext) {
        withContext(NonCancellable + Dispatchers.Default) {
            healthLock.withLock {
                if (batch.isEmpty() || !snapshot.current()) return@withLock
                val prefs = App.prefs
                val (display, valid) = batch.filter { it.evaluated && snapshot.sameProfile(it.nodeId) }
                    .partition { it.endpointOnly || !it.control }
                if (display.isNotEmpty()) prefs.displayChecks = NodeHealth.record(prefs.displayChecks, mode, display)
                if (valid.isEmpty()) return@withLock
                val history = NodeHealth.record(prefs.nodeHealth, mode, valid, exempt = exempt)
                prefs.nodeHealth = history
                val results = NodeHealth.results(history, mode)
                val previous = prefs.backupNodes.takeIf { it.mode == mode }?.nodes.orEmpty()
                val fails = NodeQuality.failsByNode(history, mode)
                prefs.backupNodes = BackupNodes(mode, Failover.pick((nodes + previous).filter(prefs::allowedForAuto)
                    .distinctBy { it.id }, results, NodeHealth.dead(history, mode),
                    now = System.currentTimeMillis(), fails = fails, useQuality = true))
            }
        }
    }

    private fun checkServices(context: Context, nodes: List<ProxyNode>, mode: String, generation: Long) {
        val prefs = App.prefs
        val snapshot = NetworkContext(context)
        val targets = ServiceChecks.targets(prefs.settings)
        if (generation != serviceGeneration || targets.isEmpty() || serviceJob?.isActive == true) return
        val candidates = ServiceChecks.plan(nodes, targets, prefs.serviceChecks, mode)
        if (candidates.isEmpty()) return
        val job = launch(context, mode) {
            _state.update { it.copy(services = true, serviceDone = 0, serviceTotal = candidates.sumOf { it.second.size }) }
            try {
                withTimeoutOrNull(90_000) {
                    for ((node, planned) in candidates) {
                        if (generation != serviceGeneration || mode != currentMode() || !prefs.settings.serviceChecksEnabled) break
                        val due = serviceLock.withLock {
                            val current = prefs.serviceChecks
                            val wanted = planned.filter { ServiceChecks.due(current[ServiceChecks.key(mode, node.id, it)]) }
                            prefs.serviceChecks = current + wanted.associate { target ->
                                ServiceChecks.key(mode, node.id, target) to ServiceCheck(ServiceVerdict.UNKNOWN,
                                    ServiceReason.INCOMPLETE, System.currentTimeMillis())
                            }
                            wanted
                        }
                        if (due.size != planned.size) _state.update {
                            it.copy(serviceTotal = it.serviceTotal - planned.size + due.size)
                        }
                        _state.update { it.copy(revision = it.revision + 1) }
                        app.farvater.vpn.net.orDefault(Unit) {
                            withTimeoutOrNull(25_000) {
                                ServiceProbe.check(node, prefs.profileFor(node.id), due) { target, result ->
                                    withContext(Dispatchers.Main.immediate) {
                                        serviceLock.withLock {
                                            if (generation == serviceGeneration && snapshot.current(node.id)) {
                                                prefs.serviceChecks = prefs.serviceChecks + (ServiceChecks.key(mode, node.id, target) to result)
                                                _state.update { it.copy(serviceDone = it.serviceDone + 1, revision = it.revision + 1) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                if (generation == serviceGeneration) _state.update { it.copy(services = false) }
            }
        }
        serviceJob = job
        job?.start()
    }

    private fun currentMode(): String = when (val mode = App.prefs.settings.netMode) {
        NetModeChoice.AUTO -> App.prefs.lastNetMode ?: "ANY"
        else -> mode.name
    }

    private fun launch(context: Context, mode: String, block: suspend CoroutineScope.() -> Unit): Job? {
        if (jobs.isNotEmpty() && _state.value.mode != mode) return null
        if (!_state.value.active && jobs.isNotEmpty()) return null
        if (jobs.isEmpty()) {
            ready = CompletableDeferred()
            startedAt = SystemClock.elapsedRealtime()
            val session = _state.value.session + 1
            _state.value = NodeCheckWork(session = session, active = true, mode = mode)
            try {
                ContextCompat.startForegroundService(context.applicationContext,
                    Intent(context, NodeCheckService::class.java).putExtra(NodeCheckService.EXTRA_SESSION, session))
            } catch (_: RuntimeException) {
                _state.update { it.copy(active = false, failure = NodeCheckFailure.START) }
                return null
            }
        }
        val session = _state.value.session
        val id = ++nextJob
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                withTimeout(5_000) { ready.await() }
                val remaining = MAX_DURATION_MS - (SystemClock.elapsedRealtime() - startedAt)
                withTimeout(remaining.coerceAtLeast(1)) { block() }
            } catch (_: TimeoutCancellationException) {
                if (isCurrent(session)) _state.update { it.copy(failure = NodeCheckFailure.TIMEOUT) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isCurrent(session)) _state.update { it.copy(failure = NodeCheckFailure.INTERRUPTED) }
            } finally {
                jobs.remove(id)
                if (isCurrent(session) && jobs.isEmpty()) _state.update {
                    it.copy(active = false, progress = null, checking = emptySet(), services = false)
                }
            }
        }
        jobs[id] = job
        return job
    }

    fun isCurrent(session: Long): Boolean = _state.value.active && session == _state.value.session

    fun ready(session: Long) {
        if (isCurrent(session)) ready.complete(Unit)
    }

    fun fail(session: Long, failure: NodeCheckFailure) {
        if (!isCurrent(session)) return
        _state.update { it.copy(failure = failure) }
        cancel()
    }

    internal fun invalidate() {
        cancel()
        incompleteHttps = null
        _state.update { it.copy(results = emptyMap(), revision = it.revision + 1) }
    }

    fun cancelServices() {
        serviceGeneration++
        serviceJob?.cancel()
        _state.update { it.copy(services = false) }
    }

    fun cancelIfModeChanged(mode: String) {
        if (_state.value.mode != mode && jobs.isNotEmpty()) cancel()
    }

    fun cancel(session: Long = _state.value.session) {
        if (session != _state.value.session) return
        serviceGeneration++
        jobs.values.toList().forEach { it.cancel() }
        _state.update { it.copy(active = false, progress = null, checking = emptySet(), services = false) }
    }
}
