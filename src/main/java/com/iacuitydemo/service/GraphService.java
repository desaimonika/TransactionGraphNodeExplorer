package com.iacuitydemo.service;

import com.iacuitydemo.exception.CycleDetectedException;
import com.iacuitydemo.exception.InvalidParameterException;
import com.iacuitydemo.exception.NodeNotFoundException;
import com.iacuitydemo.model.GraphNode;
import com.iacuitydemo.model.NodeTransaction;
import com.iacuitydemo.repository.GraphRepository;
import com.iacuitydemo.web.dto.AggregatesResponse;
import com.iacuitydemo.web.dto.ChildNodeView;
import com.iacuitydemo.web.dto.ChildTransactionView;
import com.iacuitydemo.web.dto.ChildTreeNode;
import com.iacuitydemo.web.dto.ChildrenTransactionsResponse;
import com.iacuitydemo.web.dto.LevelAggregate;
import com.iacuitydemo.web.dto.NodeDetailsResponse;
import com.iacuitydemo.web.dto.NodeRef;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hierarchy and aggregation logic for the transaction graph. The repository
 * only knows how to look nodes up by id/parent; everything about levels,
 * ancestor chains, depth-limited subtrees and cycle detection lives here.
 */
@Service
public class GraphService {

    static final int DEFAULT_MAX_DEPTH = 1;
    static final int MIN_MAX_DEPTH = 0;
    static final int MAX_MAX_DEPTH = 5;

    private static final Set<String> VALID_TXN_TYPES = Set.of("POS", "ATM", "TRANSFER", "SALARY");

    private final GraphRepository repository;

    /**
     * Caches the (level, parentChain) result per node id. The dataset is
     * loaded once at startup and never mutated, so a successfully computed
     * result is valid forever; a node involved in a cycle simply never gets
     * cached (the exception is thrown again on each subsequent request,
     * which is fine for an in-memory, read-only dataset of this size).
     */
    private final Map<String, HierarchyInfo> hierarchyCache = new ConcurrentHashMap<>();

    public GraphService(GraphRepository repository) {
        this.repository = repository;
    }

    public NodeDetailsResponse getNodeDetails(String id, int maxDepth) {
        if (maxDepth < MIN_MAX_DEPTH || maxDepth > MAX_MAX_DEPTH) {
            throw new InvalidParameterException(
                    "maxDepth must be between " + MIN_MAX_DEPTH + " and " + MAX_MAX_DEPTH + " (got " + maxDepth + ")");
        }

        GraphNode node = requireNode(id);
        HierarchyInfo hierarchy = computeHierarchy(id);
        boolean isRoot = hierarchy.level() == 0;

        List<NodeRef> parentChain = hierarchy.parentChainIds().stream()
                .map(this::toNodeRef)
                .toList();

        List<GraphNode> directChildren = repository.findDirectChildren(id);
        List<ChildNodeView> children = directChildren.stream()
                .map(c -> new ChildNodeView(c.getId(), c.getParentId(), c.getName(), c.getAccountNumber(), c.getTransactions()))
                .toList();

        List<NodeTransaction> nextLevelTransactions = directChildren.stream()
                .flatMap(c -> c.getTransactions().stream())
                .toList();

        List<ChildTreeNode> childrenTree = maxDepth > 1
                ? buildChildrenTree(id, maxDepth, new LinkedHashSet<>(List.of(id)))
                : List.of();

        boolean isLeaf = directChildren.isEmpty();

        return new NodeDetailsResponse(
                node.getId(), node.getParentId(), node.getName(), node.getAccountNumber(),
                hierarchy.level(), isRoot, isLeaf,
                parentChain, children, node.getTransactions(), nextLevelTransactions, childrenTree);
    }

    public AggregatesResponse getLevelAggregates(String id) {
        GraphNode root = requireNode(id);

        Map<Integer, LevelAcc> accByLevel = new TreeMap<>();
        accumulateSubtree(root, 0, new LinkedHashSet<>(), accByLevel);

        List<LevelAggregate> levels = accByLevel.entrySet().stream()
                .map(e -> new LevelAggregate(e.getKey(), e.getValue().nodeCount, e.getValue().transactionCount, e.getValue().totalAmount))
                .toList();

        return new AggregatesResponse(id, levels);
    }

    public ChildrenTransactionsResponse getChildrenTransactions(String id, Double minAmount, Double maxAmount, String txnType) {
        requireNode(id);

        if (minAmount != null && maxAmount != null && minAmount > maxAmount) {
            throw new InvalidParameterException(
                    "minAmount (" + minAmount + ") must not be greater than maxAmount (" + maxAmount + ")");
        }

        String normalizedType = null;
        if (txnType != null && !txnType.isBlank()) {
            normalizedType = txnType.trim().toUpperCase(Locale.ROOT);
            if (!VALID_TXN_TYPES.contains(normalizedType)) {
                throw new InvalidParameterException(
                        "txnType must be one of " + VALID_TXN_TYPES + " (got '" + txnType + "')");
            }
        }
        String finalType = normalizedType;

        int level = computeHierarchy(id).level();

        List<ChildTransactionView> transactions = repository.findDirectChildren(id).stream()
                .flatMap(child -> child.getTransactions().stream()
                        .filter(t -> minAmount == null || t.getAmount() >= minAmount)
                        .filter(t -> maxAmount == null || t.getAmount() <= maxAmount)
                        .filter(t -> finalType == null || finalType.equalsIgnoreCase(t.getTxnType()))
                        .map(t -> new ChildTransactionView(child.getId(), t)))
                .toList();

        return new ChildrenTransactionsResponse(id, level, transactions);
    }

    private GraphNode requireNode(String id) {
        return repository.findById(id).orElseThrow(() -> new NodeNotFoundException(id));
    }

    private NodeRef toNodeRef(String id) {
        GraphNode node = requireNode(id);
        return new NodeRef(node.getId(), node.getParentId(), node.getName(), node.getAccountNumber());
    }

    /**
     * Walks up the parentId chain starting at {@code nodeId}, stopping at a
     * root (parentId == null) or an orphan (parentId points to a node that
     * isn't in the dataset - treated as root-like per spec). A node id
     * re-appearing on the way up means the data contains a cycle.
     */
    private HierarchyInfo computeHierarchy(String nodeId) {
        HierarchyInfo cached = hierarchyCache.get(nodeId);
        if (cached != null) {
            return cached;
        }

        GraphNode current = requireNode(nodeId);
        Set<String> visited = new LinkedHashSet<>();
        visited.add(current.getId());

        List<String> chain = new ArrayList<>();
        while (current.getParentId() != null) {
            GraphNode parent = repository.findById(current.getParentId()).orElse(null);
            if (parent == null) {
                break;
            }
            if (!visited.add(parent.getId())) {
                throw new CycleDetectedException("Cycle detected while resolving ancestors of node '" + nodeId
                        + "': node '" + parent.getId() + "' appears more than once in the parent chain");
            }
            chain.add(parent.getId());
            current = parent;
        }
        Collections.reverse(chain);

        HierarchyInfo info = new HierarchyInfo(chain.size(), List.copyOf(chain));
        hierarchyCache.put(nodeId, info);
        return info;
    }

    /**
     * Builds a nested tree of descendants, {@code remainingDepth} levels
     * deep. {@code pathVisited} tracks ids on the current root-to-node path
     * only (not the whole dataset), so siblings sharing a common descendant
     * id don't falsely trigger a cycle - only a node reappearing on its own
     * ancestor path does.
     */
    private List<ChildTreeNode> buildChildrenTree(String nodeId, int remainingDepth, Set<String> pathVisited) {
        if (remainingDepth <= 0) {
            return List.of();
        }
        List<ChildTreeNode> result = new ArrayList<>();
        for (GraphNode child : repository.findDirectChildren(nodeId)) {
            if (!pathVisited.add(child.getId())) {
                throw new CycleDetectedException(
                        "Cycle detected while building children tree: node '" + child.getId() + "' is its own ancestor");
            }
            List<ChildTreeNode> grandChildren = buildChildrenTree(child.getId(), remainingDepth - 1, pathVisited);
            result.add(new ChildTreeNode(child.getId(), child.getParentId(), child.getName(),
                    child.getAccountNumber(), child.getTransactions(), grandChildren));
            pathVisited.remove(child.getId());
        }
        return result;
    }

    /**
     * Depth-first walk of the subtree rooted at {@code node}, accumulating
     * per-level counts/totals. {@code relativeLevel} is 0 at {@code node}
     * itself and increases by one per generation of descendants.
     */
    private void accumulateSubtree(GraphNode node, int relativeLevel, Set<String> pathVisited, Map<Integer, LevelAcc> acc) {
        if (!pathVisited.add(node.getId())) {
            throw new CycleDetectedException(
                    "Cycle detected while aggregating subtree rooted at node: node '" + node.getId() + "' is its own ancestor");
        }

        LevelAcc levelAcc = acc.computeIfAbsent(relativeLevel, k -> new LevelAcc());
        List<NodeTransaction> transactions = node.getTransactions() != null ? node.getTransactions() : List.of();
        levelAcc.nodeCount++;
        levelAcc.transactionCount += transactions.size();
        for (NodeTransaction t : transactions) {
            levelAcc.totalAmount += Math.abs(t.getAmount());
        }

        for (GraphNode child : repository.findDirectChildren(node.getId())) {
            accumulateSubtree(child, relativeLevel + 1, pathVisited, acc);
        }

        pathVisited.remove(node.getId());
    }

    private record HierarchyInfo(int level, List<String> parentChainIds) {
    }

    private static final class LevelAcc {
        private int nodeCount;
        private int transactionCount;
        private double totalAmount;
    }
}
