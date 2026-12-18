package com.iacuitydemo.web.dto;

import com.iacuitydemo.model.NodeTransaction;

import java.util.List;

/** One node inside a depth-limited {@code childrenTree} (see maxDepth). */
public record ChildTreeNode(
        String id,
        String parentId,
        String name,
        String accountNumber,
        List<NodeTransaction> transactions,
        List<ChildTreeNode> children) {
}
