package app.farvater.vpn.engine

import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.data.NodeCheck
import app.farvater.vpn.data.NodeHealth

object NodeQuality {
    const val FRESH_WINDOW_MS = 10 * 60 * 1000L
    const val STALE_WINDOW_MS = NodeHealth.TTL_MS

    private const val FRESH_BONUS = 500_000L
    private const val FRESH_DECAY = 10_000L
    private const val FAIL_PENALTY = 250_000L

    fun score(result: TestResult, now: Long = System.currentTimeMillis(), fails: Int = 0): Long {
        if (!result.confirmed || result.at > now) return Long.MIN_VALUE
        val age = (now - result.at).coerceAtLeast(0L)
        if (age >= STALE_WINDOW_MS) return Long.MIN_VALUE
        val freshness = when {
            age < FRESH_WINDOW_MS -> FRESH_BONUS - age / FRESH_DECAY
            else -> (FRESH_BONUS - FRESH_WINDOW_MS / FRESH_DECAY) * (STALE_WINDOW_MS - age) /
                (STALE_WINDOW_MS - FRESH_WINDOW_MS)
        }
        val latency = -result.delayMs.coerceAtMost(Int.MAX_VALUE.toLong())
        val stability = -(fails.coerceAtLeast(0) * FAIL_PENALTY)
        val reliability = result.stats?.let {
            if (it.attempts > 0) (it.attempts - it.successes) * FAIL_PENALTY / it.attempts else 0
        } ?: 0L
        return freshness + latency + stability - reliability
    }

    fun isFresh(result: TestResult, now: Long = System.currentTimeMillis()): Boolean {
        if (!result.confirmed || result.at > now) return false
        val age = (now - result.at).coerceAtLeast(0L)
        return age < FRESH_WINDOW_MS
    }

    private class Row(val node: ProxyNode, val group: Int, val latency: Long)

    internal fun orderForDisplay(
        nodes: List<ProxyNode>,
        results: Map<String, TestResult>,
        now: Long = System.currentTimeMillis(),
    ): List<ProxyNode> {
        if (results.isEmpty() || nodes.size < 2) return nodes
        val rows = ArrayList<Row>(nodes.size)
        var ordered = true
        for (node in nodes) {
            val result = results[node.id]
            val group = when {
                result == null || !result.evaluated -> 2
                !result.alive -> 3
                result.confirmed -> 0
                else -> 1
            }
            val key = when {
                result == null -> Long.MAX_VALUE
                result.confirmed -> -score(result, now).coerceAtLeast(Long.MIN_VALUE + 1)
                else -> result.delayMs
            }
            if (ordered && rows.isNotEmpty()) {
                val last = rows.last()
                if (group < last.group || (group == last.group && key < last.latency)) ordered = false
            }
            rows.add(Row(node, group, key))
        }
        if (ordered) return nodes
        rows.sortWith { a, b ->
            if (a.group == b.group) a.latency.compareTo(b.latency) else a.group.compareTo(b.group)
        }
        return rows.map { it.node }
    }

    fun rankMatches(nodes: List<ProxyNode>, results: Map<String, TestResult>,
        now: Long = System.currentTimeMillis()): List<ProxyNode> {
        if (results.isEmpty() || nodes.size < 2) return nodes
        return nodes.map { node -> node to (results[node.id]?.let { score(it, now) } ?: Long.MIN_VALUE) }
            .sortedByDescending { it.second }.map { it.first }
    }

    internal fun keepOrder(previous: List<ProxyNode>, nodes: List<ProxyNode>): List<ProxyNode> {
        if (previous.isEmpty() || nodes.size < 2) return nodes
        val index = HashMap<String, Int>(previous.size * 2)
        previous.forEachIndexed { i, node -> index[node.id] = i }
        val remaining = LinkedHashMap<String, ProxyNode>(nodes.size * 2)
        for (node in nodes) remaining[node.id] = node
        if (index.size != previous.size || remaining.size != nodes.size) {
            return nodes.sortedBy { index[it.id] ?: Int.MAX_VALUE }
        }
        val ordered = ArrayList<ProxyNode>(nodes.size)
        previous.forEach { remaining.remove(it.id)?.let(ordered::add) }
        ordered.addAll(remaining.values)
        return ordered
    }

    fun bestId(results: Map<String, TestResult>, now: Long = System.currentTimeMillis(),
        fails: Map<String, Int> = emptyMap()): String? {
        var best: String? = null
        var bestScore = Long.MIN_VALUE
        for ((id, result) in results) {
            val quality = score(result, now, fails[id] ?: 0)
            if (quality > bestScore) {
                best = id
                bestScore = quality
            }
        }
        return best
    }

    fun isBest(id: String, results: Map<String, TestResult>, now: Long = System.currentTimeMillis(),
        fails: Map<String, Int> = emptyMap()): Boolean = bestId(results, now, fails) == id

    fun failsByNode(history: Map<String, NodeCheck>, mode: String): Map<String, Int> {
        val prefix = "$mode/"
        return history.filterKeys { it.startsWith(prefix) }
            .mapKeys { it.key.removePrefix(prefix) }
            .mapValues { it.value.fails }
    }
}
