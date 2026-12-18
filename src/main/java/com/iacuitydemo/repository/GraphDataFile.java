package com.iacuitydemo.repository;

import com.iacuitydemo.model.GraphNode;

import java.util.List;

/**
 * Mirrors the top-level shape of {@code transactions-graph-nodes.json}:
 * {@code { "nodes": [ ... ] } }.
 */
class GraphDataFile {

    private List<GraphNode> nodes;

    public List<GraphNode> getNodes() {
        return nodes;
    }

    public void setNodes(List<GraphNode> nodes) {
        this.nodes = nodes;
    }
}
