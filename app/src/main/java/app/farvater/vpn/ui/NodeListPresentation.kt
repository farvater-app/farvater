package app.farvater.vpn.ui

import app.farvater.vpn.core.model.ProxyNode

internal const val FlatGroup = "all:flat"
internal const val DeadGroup = "dead"

internal fun groupNodesForDisplay(
    nodes: List<ProxyNode>,
    sourceOrder: List<String>,
    groupedDead: Set<String>,
    flat: Boolean,
): List<Pair<String, List<ProxyNode>>> {
    if (flat) return listOf(FlatGroup to nodes)
    val order = (sourceOrder + ProxyNode.MANUAL_SOURCE).withIndex().associate { it.value to it.index }
    val groups = LinkedHashMap<String, MutableList<ProxyNode>>()
    val dead = ArrayList<ProxyNode>()
    for (node in nodes) {
        if (node.id in groupedDead) dead += node
        else groups.getOrPut(node.sourceId) { ArrayList() }.add(node)
    }
    return buildList {
        groups.entries.sortedBy { order[it.key] ?: Int.MAX_VALUE }.forEach { add(it.key to it.value) }
        if (dead.isNotEmpty()) add(DeadGroup to dead)
    }
}
