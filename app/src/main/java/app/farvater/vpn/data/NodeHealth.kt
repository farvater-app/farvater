package app.farvater.vpn.data

import app.farvater.vpn.engine.ProbeStats
import app.farvater.vpn.engine.TestMethod
import app.farvater.vpn.engine.TestResult
import app.farvater.vpn.engine.TestFailure
import kotlinx.serialization.Serializable

@Serializable
data class NodeCheck(val delayMs: Long, val method: TestMethod, val at: Long, val fails: Int = 0,
    val reason: TestFailure = TestFailure.UNKNOWN, val stats: ProbeStats? = null)

@Serializable
data class FullNodeCheck(val failed: Set<String> = emptySet(), val at: Long = 0)

object NodeHealth {
    const val TTL_MS = 24 * 60 * 60 * 1000L
    const val DEAD_AFTER = 2
    private const val LIMIT = 3000

    fun record(
        history: Map<String, NodeCheck>,
        mode: String,
        results: Collection<TestResult>,
        now: Long = System.currentTimeMillis(),
        exempt: Set<String> = emptySet(),
    ): Map<String, NodeCheck> {
        val out = prune(history, now).toMutableMap()
        results.filter { it.evaluated }.forEach { r ->
            val key = key(mode, r.nodeId)
            val before = out[key]?.fails ?: 0
            val fails = when {
                r.alive -> 0
                r.nodeId in exempt -> before
                else -> before + 1
            }
            out[key] = NodeCheck(r.delayMs, r.method, r.at, fails, reason = r.reason, stats = r.stats)
        }
        if (out.size <= LIMIT) return out
        return out.entries.sortedBy { it.value.at }.takeLast(LIMIT).associate { it.key to it.value }
    }

    fun prune(history: Map<String, NodeCheck>, now: Long = System.currentTimeMillis()): Map<String, NodeCheck> =
        history.filterValues { now - it.at < TTL_MS }

    fun results(history: Map<String, NodeCheck>, mode: String, now: Long = System.currentTimeMillis()): Map<String, TestResult> =
        fresh(history, mode, now).map { (id, c) -> id to TestResult(id, c.delayMs, c.method, c.at, reason = c.reason, stats = c.stats) }.toMap()

    internal fun forDisplay(history: Map<String, NodeCheck>, mode: String, tcp: Boolean,
        now: Long = System.currentTimeMillis()): Map<String, TestResult> =
        fresh(history, mode, now).filter { (_, c) -> (c.method == TestMethod.TCP) == tcp && c.at <= now }
            .associate { (id, c) -> id to TestResult(id, c.delayMs, c.method, c.at, reason = c.reason,
                stats = c.stats, endpointOnly = tcp, control = false) }

    fun dead(history: Map<String, NodeCheck>, mode: String, now: Long = System.currentTimeMillis()): Set<String> {
        val prefix = "$mode/"
        return buildSet {
            for ((key, check) in history) {
                if (check.fails >= DEAD_AFTER && key.startsWith(prefix) && now - check.at < TTL_MS) {
                    add(key.removePrefix(prefix))
                }
            }
        }
    }

    fun completedCheck(
        expected: Set<String>,
        results: Collection<TestResult>,
        exempt: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ): FullNodeCheck? {
        val checked = results.associateBy { it.nodeId }
        if (expected.isEmpty() || checked.keys != expected || checked.values.any { !it.evaluated }) return null
        return FullNodeCheck(checked.values.filter { !it.alive && it.nodeId !in exempt }
            .take(LIMIT).mapTo(LinkedHashSet()) { it.nodeId }, now)
    }

    fun groupedDead(
        history: Map<String, NodeCheck>,
        full: FullNodeCheck?,
        mode: String,
        eligible: Set<String>? = null,
        exempt: Set<String> = emptySet(),
        now: Long = System.currentTimeMillis(),
    ): Set<String> {
        val failed = when {
            full == null -> dead(history, mode, now)
            now - full.at >= TTL_MS -> emptySet()
            else -> full.failed.filterTo(HashSet()) { id ->
                val latest = history[key(mode, id)]
                latest == null || latest.delayMs <= 0 || now - latest.at >= TTL_MS
            }
        }
        val visible = if (eligible == null) failed else failed intersect eligible
        return if (exempt.isEmpty()) visible else visible - exempt
    }

    private fun fresh(history: Map<String, NodeCheck>, mode: String, now: Long): List<Pair<String, NodeCheck>> {
        val prefix = "$mode/"
        return history.filter { it.key.startsWith(prefix) && now - it.value.at < TTL_MS }
            .map { it.key.removePrefix(prefix) to it.value }
    }

    private fun key(mode: String, nodeId: String) = "$mode/$nodeId"
}
