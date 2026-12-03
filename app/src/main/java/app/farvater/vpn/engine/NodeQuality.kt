package app.farvater.vpn.engine

import app.farvater.vpn.data.NodeCheck
import app.farvater.vpn.data.NodeHealth

object NodeQuality {
    const val FRESH_WINDOW_MS = 10 * 60 * 1000L
    const val STALE_WINDOW_MS = NodeHealth.TTL_MS

    private const val REAL_BONUS = 1_000_000L
    private const val FRESH_BONUS = 500_000L
    private const val FRESH_DECAY = 50L
    private const val FAIL_PENALTY = 250_000L
    private const val LATENCY_DIVISOR = 100L

    fun score(result: TestResult, now: Long = System.currentTimeMillis(), fails: Int = 0): Long {
        if (!result.alive || !result.evaluated) return Long.MIN_VALUE
        val age = (now - result.at).coerceAtLeast(0L)
        if (age >= STALE_WINDOW_MS) return Long.MIN_VALUE
        val freshness = when {
            age < FRESH_WINDOW_MS -> FRESH_BONUS - age / FRESH_DECAY
            else -> (STALE_WINDOW_MS - age) / FRESH_DECAY
        }
        val method = if (result.method == TestMethod.REAL) REAL_BONUS else 0L
        val latency = -(result.delayMs / LATENCY_DIVISOR).coerceAtMost(Int.MAX_VALUE.toLong())
        val stability = -(fails.coerceAtLeast(0) * FAIL_PENALTY)
        return method + freshness + latency + stability
    }

    fun isFresh(result: TestResult, now: Long = System.currentTimeMillis()): Boolean {
        if (!result.alive || !result.evaluated) return false
        val age = (now - result.at).coerceAtLeast(0L)
        return age < FRESH_WINDOW_MS
    }

    fun bestId(results: Map<String, TestResult>, now: Long = System.currentTimeMillis(),
        fails: Map<String, Int> = emptyMap()): String? =
        results.filterValues { it.alive && it.evaluated }
            .maxByOrNull { (id, result) -> score(result, now, fails[id] ?: 0) }
            ?.key

    fun isBest(id: String, results: Map<String, TestResult>, now: Long = System.currentTimeMillis(),
        fails: Map<String, Int> = emptyMap()): Boolean = bestId(results, now, fails) == id

    fun failsByNode(history: Map<String, NodeCheck>, mode: String): Map<String, Int> {
        val prefix = "$mode/"
        return history.filterKeys { it.startsWith(prefix) }
            .mapKeys { it.key.removePrefix(prefix) }
            .mapValues { it.value.fails }
    }
}
