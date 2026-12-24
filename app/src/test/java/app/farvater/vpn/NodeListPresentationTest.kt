package app.farvater.vpn

import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.ui.DeadGroup
import app.farvater.vpn.ui.FlatGroup
import app.farvater.vpn.ui.groupNodesForDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class NodeListPresentationTest {
    @Test fun groupingKeepsOldOrderAndMembershipWithLargeSources() {
        val ids = listOf("a", "b", "c", ProxyNode.MANUAL_SOURCE, "unknown1", "unknown2")
        val nodes = List(4000) { i ->
            ProxyNode("$i", Protocol.VLESS, "node-$i", "node.example.test", 443, "fixture", raw = "", sourceId = ids[i % ids.size])
        }.shuffled(kotlin.random.Random(35))
        val sourceOrder = listOf("c", "a", "b")
        val order = (sourceOrder + ProxyNode.MANUAL_SOURCE).withIndex().associate { it.value to it.index }
        for (dead in listOf(emptySet(), nodes.take(5).mapTo(HashSet()) { it.id }, nodes.mapTo(HashSet()) { it.id })) {
            val (failed, rest) = nodes.partition { it.id in dead }
            val previous = rest.groupBy { it.sourceId }.entries.sortedBy { order[it.key] ?: Int.MAX_VALUE }.map { it.key to it.value } +
                if (failed.isEmpty()) emptyList() else listOf(DeadGroup to failed)
            assertEquals(previous, groupNodesForDisplay(nodes, sourceOrder, dead, flat = false))
            val flat = groupNodesForDisplay(nodes, sourceOrder, dead, flat = true)
            assertEquals(FlatGroup, flat.single().first)
            assertSame(nodes, flat.single().second)
        }
    }
}
