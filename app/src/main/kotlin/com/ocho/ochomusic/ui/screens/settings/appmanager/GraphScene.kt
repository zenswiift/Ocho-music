// what the canvas draws: the saved graph, plus a node per source and the quality behind it on a split stream or download

package com.ocho.ochomusic.ui.screens.settings.appmanager

import com.ocho.ochomusic.modules.graph.AppGraph
import com.ocho.ochomusic.modules.graph.GraphNode
import com.ocho.ochomusic.modules.graph.GraphWire
import com.ocho.ochomusic.modules.graph.NodeKind
import com.ocho.ochomusic.modules.graph.Slot
import com.ocho.ochomusic.modules.graph.SlotView
import com.ocho.ochomusic.modules.graph.SplitNodes

internal object GraphScene {

    // a source's cable is there unless it's paused in the slot, its quality's cable unless that quality node is unplugged
    fun expand(graph: AppGraph, slots: Map<Slot, SlotView>): AppGraph {
        val nodes = graph.nodes.toMutableList()
        val wires = graph.wires.toMutableList()
        for (slot in Slot.entries) {
            if (!graph.isSplit(slot)) continue
            val view = slots[slot] ?: continue
            for (row in view.rows) {
                val source = SplitNodes.sourceId(slot, row.id)
                nodes += GraphNode(source, NodeKind.Source)
                if (!row.paused) wires += GraphWire(slot.nodeId, row.id, source)
                val quality = view.qualities[row.id] ?: continue
                val qualityNode = SplitNodes.qualityId(slot, row.id)
                nodes += GraphNode(qualityNode, NodeKind.Quality)
                if (quality.plugged) wires += GraphWire(source, SplitNodes.QualitySocket, qualityNode)
            }
        }
        return graph.copy(nodes = nodes, wires = wires)
    }
}
