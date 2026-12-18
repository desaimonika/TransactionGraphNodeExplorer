package com.iacuitydemo.web.dto;

import java.util.List;

/** Response body for {@code GET /api/graph/nodes/{id}/aggregates}. */
public record AggregatesResponse(String nodeId, List<LevelAggregate> levels) {
}
