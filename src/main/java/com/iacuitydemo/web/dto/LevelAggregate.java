package com.iacuitydemo.web.dto;

/**
 * Aggregate figures for one level of a subtree. {@code level} is relative to
 * the subtree root (the requested node is level 0), not the node's absolute
 * level in the whole graph.
 */
public record LevelAggregate(int level, int nodeCount, int transactionCount, double totalAmount) {
}
