package com.iacuitydemo.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iacuitydemo.model.GraphNode;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads the static transaction graph dataset from the classpath once at
 * startup and exposes it as simple in-memory lookup structures. Loading is
 * deliberately "dumb" (no hierarchy validation, no cycle checks) - all
 * hierarchy semantics live in the service layer so that a malformed dataset
 * (missing parent, cycle) never prevents the application from starting.
 */
@Repository
public class GraphRepository {

    private static final Logger log = LoggerFactory.getLogger(GraphRepository.class);

    private final ObjectMapper objectMapper;
    private final Resource dataFile;

    private Map<String, GraphNode> nodeById = Map.of();
    private Map<String, List<GraphNode>> childrenByParentId = Map.of();

    public GraphRepository(ObjectMapper objectMapper,
                            @Value("${graph.data-file:classpath:transactions-graph-nodes.json}") Resource dataFile) {
        this.objectMapper = objectMapper;
        this.dataFile = dataFile;
    }

    @PostConstruct
    void loadData() throws IOException {
        GraphDataFile parsed;
        try (var in = dataFile.getInputStream()) {
            parsed = objectMapper.readValue(in, GraphDataFile.class);
        }
        List<GraphNode> nodes = parsed.getNodes() != null ? parsed.getNodes() : List.of();

        Map<String, GraphNode> byId = new ConcurrentHashMap<>();
        Map<String, List<GraphNode>> byParent = new ConcurrentHashMap<>();
        for (GraphNode node : nodes) {
            byId.put(node.getId(), node);
        }
        for (GraphNode node : nodes) {
            if (node.getParentId() != null) {
                byParent.computeIfAbsent(node.getParentId(), k -> new ArrayList<>()).add(node);
            }
        }

        this.nodeById = Collections.unmodifiableMap(byId);
        this.childrenByParentId = Collections.unmodifiableMap(byParent);
        log.info("Loaded {} graph node(s) from {}", nodeById.size(), dataFile.getDescription());
    }

    public Optional<GraphNode> findById(String id) {
        return Optional.ofNullable(nodeById.get(id));
    }

    public boolean exists(String id) {
        return nodeById.containsKey(id);
    }

    public List<GraphNode> findDirectChildren(String nodeId) {
        return childrenByParentId.getOrDefault(nodeId, List.of());
    }

    public int nodeCount() {
        return nodeById.size();
    }
}
