package com.iacuitydemo.web;

import com.iacuitydemo.service.GraphService;
import com.iacuitydemo.web.dto.AggregatesResponse;
import com.iacuitydemo.web.dto.ChildrenTransactionsResponse;
import com.iacuitydemo.web.dto.NodeDetailsResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/graph/nodes")
public class GraphController {

    private final GraphService graphService;

    public GraphController(GraphService graphService) {
        this.graphService = graphService;
    }

    @GetMapping("/{id}")
    public NodeDetailsResponse getNode(@PathVariable String id,
                                        @RequestParam(defaultValue = "1") int maxDepth) {
        return graphService.getNodeDetails(id, maxDepth);
    }

    @GetMapping("/{id}/aggregates")
    public AggregatesResponse getAggregates(@PathVariable String id) {
        return graphService.getLevelAggregates(id);
    }

    @GetMapping("/{id}/children-transactions")
    public ChildrenTransactionsResponse getChildrenTransactions(
            @PathVariable String id,
            @RequestParam(required = false) Double minAmount,
            @RequestParam(required = false) Double maxAmount,
            @RequestParam(required = false) String txnType) {
        return graphService.getChildrenTransactions(id, minAmount, maxAmount, txnType);
    }
}
