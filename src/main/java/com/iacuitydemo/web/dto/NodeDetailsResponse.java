package com.iacuitydemo.web.dto;

import com.iacuitydemo.model.NodeTransaction;

import java.util.List;

/** Response body for {@code GET /api/graph/nodes/{id}}. */
public record NodeDetailsResponse(
        String id,
        String parentId,
        String name,
        String accountNumber,
        int level,
        boolean isRoot,
        boolean isLeaf,
        List<NodeRef> parentChain,
        List<ChildNodeView> children,
        List<NodeTransaction> transactions,
        List<NodeTransaction> nextLevelTransactions,
        List<ChildTreeNode> childrenTree) {
}
