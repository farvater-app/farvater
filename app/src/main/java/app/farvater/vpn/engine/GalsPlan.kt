package app.farvater.vpn.engine

import app.farvater.vpn.core.model.ProxyNode

object GalsPlan {
    private const val UPGRADE_RATIO = 1.5

    fun kind(node: ProxyNode): String = "${node.protocol}/${node.security}/${node.transport}"

    fun next(
        nodes: List<ProxyNode>,
        results: Map<String, TestResult>,
        dead: Set<String>,
        tried: Set<String>,
        failedKinds: Set<String>,
        failedHosts: Set<String>,
        since: Long,
    ): ProxyNode? = nodes
        .filter { it.id !in tried && it.id !in dead }
        .mapNotNull { node -> results[node.id]?.takeIf { it.confirmed && it.at >= since }?.let { node to it } }
        .sortedWith(
            compareBy(
                { (node, _) -> kind(node) in failedKinds || node.address.lowercase() in failedHosts },
                { (_, r) -> r.delayMs },
            ),
        )
        .firstOrNull()?.first

    fun next(
        nodes: List<ProxyNode>,
        results: Map<String, TestResult>,
        dead: Set<String>,
        tried: Set<String>,
        failedKinds: Set<String>,
        failedHosts: Set<String>,
        now: Long,
        fails: Map<String, Int>,
        useQuality: Boolean,
        since: Long = Long.MIN_VALUE,
    ): ProxyNode? {
        if (!useQuality) return next(nodes, results, dead, tried, failedKinds, failedHosts, now)
        return nodes.asSequence()
            .filter { it.id !in tried && it.id !in dead }
            .mapNotNull { node -> results[node.id]?.takeIf { it.at >= since && NodeQuality.isFresh(it, now) }?.let { node to it } }
            .minWithOrNull(
                compareBy(
                    { (node, _) -> kind(node) in failedKinds || node.address.lowercase() in failedHosts },
                    { (node, result) -> -NodeQuality.score(result, now, fails[node.id] ?: 0) },
                ),
            )?.first
    }

    fun shortlist(
        nodes: List<ProxyNode>, results: Map<String, TestResult>, since: Long, now: Long, deep: Boolean,
    ): List<ProxyNode> {
        val eligible = nodes.filter { node ->
            val result = results[node.id] ?: return@filter false
            result.at >= since && NodeQuality.isFresh(result, now) &&
                (!deep || result.stats?.payloadVerified == true && result.stats.medianMs != null)
        }
        return NodeQuality.rankMatches(eligible, results, now).take(8)
    }

    fun fastest(verified: Map<String, Long>): String? = verified.maxByOrNull { it.value }?.key

    fun fallback(
        nodes: List<ProxyNode>,
        results: Map<String, TestResult>,
        dead: Set<String>,
        tried: Set<String>,
        partial: Map<String, Long>,
    ): ProxyNode? {
        val byId = nodes.associateBy { it.id }
        fastest(partial.filterKeys { it in byId && it !in dead })?.let { return byId.getValue(it) }
        return nodes.firstOrNull { it.id !in tried && it.id !in dead && results[it.id]?.confirmed == true }
    }

    fun fallback(
        nodes: List<ProxyNode>,
        results: Map<String, TestResult>,
        dead: Set<String>,
        tried: Set<String>,
        partial: Map<String, Long>,
        now: Long,
        fails: Map<String, Int>,
        useQuality: Boolean,
    ): ProxyNode? {
        if (!useQuality) return fallback(nodes, results, dead, tried, partial)
        val byId = nodes.associateBy { it.id }
        fastest(partial.filterKeys { it in byId && it !in dead })?.let { return byId.getValue(it) }
        return nodes.filter { it.id !in tried && it.id !in dead }
            .mapNotNull { node -> results[node.id]?.takeIf { NodeQuality.score(it, now) != Long.MIN_VALUE }?.let { node to it } }
            .maxByOrNull { (node, result) -> NodeQuality.score(result, now, fails[node.id] ?: 0) }
            ?.first
    }

    fun worthSwitching(currentSpeed: Long, bestSpeed: Long): Boolean = bestSpeed > currentSpeed * UPGRADE_RATIO
}
