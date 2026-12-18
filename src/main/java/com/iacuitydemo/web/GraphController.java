package com.iacuitydemo.web;

import com.iacuitydemo.service.GraphService;
import com.iacuitydemo.web.dto.AggregatesResponse;
import com.iacuitydemo.web.dto.ChildrenTransactionsResponse;
import com.iacuitydemo.web.dto.ErrorResponse;
import com.iacuitydemo.web.dto.NodeDetailsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/graph/nodes")
@Tag(name = "Graph Nodes", description = "Explore the transaction graph hierarchy")
public class GraphController {

    private final GraphService graphService;

    public GraphController(GraphService graphService) {
        this.graphService = graphService;
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Get node details",
            description = "Returns the node's details, its level in the hierarchy, its ancestor "
                    + "chain, its direct children with their transactions, its own transactions, "
                    + "the flattened transactions of its direct children, and (when maxDepth > 1) "
                    + "a nested children tree.")
    @ApiResponse(responseCode = "200", description = "Node found")
    @ApiResponse(responseCode = "400", description = "maxDepth out of range, or a cycle was detected",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Node does not exist",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public NodeDetailsResponse getNode(
            @Parameter(description = "Node id, e.g. N1", example = "N1") @PathVariable String id,
            @Parameter(description = "How many generations of descendants to include in childrenTree (0-5). "
                    + "Values <= 1 only return the flat 'children' list.")
            @RequestParam(defaultValue = "1") int maxDepth) {
        return graphService.getNodeDetails(id, maxDepth);
    }

    @GetMapping("/{id}/aggregates")
    @Operation(
            summary = "Get per-level subtree aggregates",
            description = "Node count, transaction count and total amount per level of the subtree "
                    + "rooted at this node. Level 0 is the node itself; levels are relative to it, "
                    + "not the node's absolute level in the whole graph.")
    @ApiResponse(responseCode = "200", description = "Aggregates computed")
    @ApiResponse(responseCode = "400", description = "A cycle was detected in the subtree",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Node does not exist",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public AggregatesResponse getAggregates(
            @Parameter(description = "Node id, e.g. N1", example = "N1") @PathVariable String id) {
        return graphService.getLevelAggregates(id);
    }

    @GetMapping("/{id}/children-transactions")
    @Operation(
            summary = "Get filtered direct-children transactions",
            description = "Transactions belonging to the direct children of this node, optionally "
                    + "filtered by amount range and/or transaction type.")
    @ApiResponse(responseCode = "200", description = "Transactions found")
    @ApiResponse(responseCode = "400", description = "Invalid txnType, or minAmount > maxAmount",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Node does not exist",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ChildrenTransactionsResponse getChildrenTransactions(
            @Parameter(description = "Node id, e.g. N1", example = "N1") @PathVariable String id,
            @Parameter(description = "Minimum transaction amount (inclusive)") @RequestParam(required = false) Double minAmount,
            @Parameter(description = "Maximum transaction amount (inclusive)") @RequestParam(required = false) Double maxAmount,
            @Parameter(description = "One of POS, ATM, TRANSFER, SALARY", example = "POS")
            @RequestParam(required = false) String txnType) {
        return graphService.getChildrenTransactions(id, minAmount, maxAmount, txnType);
    }
}
