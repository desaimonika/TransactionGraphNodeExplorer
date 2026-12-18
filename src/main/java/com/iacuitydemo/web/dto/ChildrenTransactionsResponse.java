package com.iacuitydemo.web.dto;

import java.util.List;

/** Response body for {@code GET /api/graph/nodes/{id}/children-transactions}. */
public record ChildrenTransactionsResponse(String id, int level, List<ChildTransactionView> transactions) {
}
