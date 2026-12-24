package app.farvater.vpn.engine

import app.farvater.vpn.core.model.ProxyNode

object Failover {
    const val GAP_MS = 2 * 60 * 1000L
    const val FAST_PROBE_S = 10
    const val BACKUPS = 8
    const val TRIES = 5

    fun pick(nodes: List<ProxyNode>, results: Map<String, TestResult>, dead: Set<String>, limit: Int = BACKUPS): List<ProxyNode> =
        nodes.filter { it.id !in dead && results[it.id]?.confirmed == true }
            .sortedBy { results.getValue(it.id).delayMs }
            .take(limit)

    fun pick(nodes: List<ProxyNode>, results: Map<String, TestResult>, dead: Set<String>, limit: Int = BACKUPS,
        now: Long, fails: Map<String, Int>, useQuality: Boolean): List<ProxyNode> {
        if (!useQuality) return pick(nodes, results, dead, limit)
        return nodes.asSequence().filter { it.id !in dead }
            .mapNotNull { node ->
                val result = results[node.id] ?: return@mapNotNull null
                val score = NodeQuality.score(result, now, fails[node.id] ?: 0)
                if (score == Long.MIN_VALUE) null else node to score
            }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()
    }

    const val SAME_FIRST = 2

    fun order(backups: List<ProxyNode>, current: ProxyNode, skip: Set<String> = emptySet()): List<ProxyNode> {
        val left = backups.filter { it.id != current.id && it.id !in skip }
        val (same, others) = left.partition { it.sourceId == current.sourceId }
        return same.take(SAME_FIRST) + others + same.drop(SAME_FIRST)
    }

    fun probeDue(tick: Int, lastProbe: Int, failures: Int, every: Int, early: Set<Int>, stall: Int): Boolean =
        tick in early || tick % every == 0 || (failures in 1 until stall && tick - lastProbe >= FAST_PROBE_S)
}

internal class RecoveryPolicy {
    enum class State { HEALTHY, SUSPECT, RECOVERING, COOLDOWN }

    var state = State.HEALTHY
        private set
    private var upgradedAt: Long? = null
    private var contender: String? = null

    fun observe(ok: Boolean, now: Long): State {
        state = when {
            ok && upgradedAt?.let { now - it in 0 until Failover.GAP_MS } == true -> State.COOLDOWN
            ok -> State.HEALTHY
            state == State.SUSPECT || state == State.RECOVERING -> State.RECOVERING
            else -> State.SUSPECT
        }
        if (!ok) contender = null
        return state
    }

    fun prefer(id: String, improved: Boolean): Boolean {
        val confirmed = state == State.HEALTHY && improved && contender == id
        contender = id.takeIf { improved && state == State.HEALTHY }
        return confirmed
    }

    fun switched(now: Long) {
        upgradedAt = now
        contender = null
        state = State.COOLDOWN
    }

    fun improves(active: Long, candidate: Long): Boolean =
        candidate > 0 && active - candidate >= 25 && candidate <= active * 0.8
}
