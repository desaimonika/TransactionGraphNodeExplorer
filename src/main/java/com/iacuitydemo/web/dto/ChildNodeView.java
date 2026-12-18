package com.iacuitydemo.web.dto;

import com.iacuitydemo.model.NodeTransaction;

import java.util.List;

/** A direct child node together with its own transactions. */
public record ChildNodeView(
        String id,
        String parentId,
        String name,
        String accountNumber,
        List<NodeTransaction> transactions) {
}
