package com.iacuitydemo.web;

import com.iacuitydemo.web.dto.AggregatesResponse;
import com.iacuitydemo.web.dto.ChildrenTransactionsResponse;
import com.iacuitydemo.web.dto.ErrorResponse;
import com.iacuitydemo.web.dto.NodeDetailsResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end tests driving the real HTTP endpoints against the actual
 * {@code transactions-graph-nodes.json} dataset shipped with the app,
 * including its deliberately orphaned node N19 (parentId "N99", which does
 * not exist).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GraphControllerIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    @Test
    void rootNode_returnsLevelZeroAndDirectChildren() {
        NodeDetailsResponse resp = restTemplate.getForObject(url("/api/graph/nodes/N1"), NodeDetailsResponse.class);

        assertThat(resp.level()).isZero();
        assertThat(resp.isRoot()).isTrue();
        assertThat(resp.isLeaf()).isFalse();
        assertThat(resp.children()).extracting("id").containsExactlyInAnyOrder("N2", "N3");
        assertThat(resp.transactions()).hasSize(5);
        assertThat(resp.nextLevelTransactions()).hasSize(10);
    }

    @Test
    void deeplyNestedNode_hasCorrectLevelAndParentChain() {
        // N1 (root) -> N2 -> N4 -> N8
        NodeDetailsResponse resp = restTemplate.getForObject(url("/api/graph/nodes/N8"), NodeDetailsResponse.class);

        assertThat(resp.level()).isEqualTo(3);
        assertThat(resp.parentChain()).extracting("id").containsExactly("N1", "N2", "N4");
    }

    @Test
    void orphanNode_withMissingParent_isTreatedAsRoot() {
        NodeDetailsResponse resp = restTemplate.getForObject(url("/api/graph/nodes/N19"), NodeDetailsResponse.class);

        assertThat(resp.level()).isZero();
        assertThat(resp.isRoot()).isTrue();
        assertThat(resp.parentChain()).isEmpty();
    }

    @Test
    void unknownNode_returns404WithErrorBody() {
        ResponseEntity<ErrorResponse> resp = restTemplate.getForEntity(url("/api/graph/nodes/N999"), ErrorResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody().error()).isEqualTo("NODE_NOT_FOUND");
    }

    @Test
    void childrenTree_isReturnedWhenMaxDepthGreaterThanOne() {
        NodeDetailsResponse resp = restTemplate.getForObject(url("/api/graph/nodes/N1?maxDepth=2"), NodeDetailsResponse.class);

        assertThat(resp.childrenTree()).extracting("id").containsExactlyInAnyOrder("N2", "N3");
        assertThat(resp.childrenTree().stream().filter(c -> c.id().equals("N2")).findFirst().orElseThrow().children())
                .extracting("id")
                .containsExactlyInAnyOrder("N4", "N5");
    }

    @Test
    void outOfRangeMaxDepth_returns400() {
        ResponseEntity<ErrorResponse> resp = restTemplate.getForEntity(url("/api/graph/nodes/N1?maxDepth=99"), ErrorResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().error()).isEqualTo("INVALID_PARAMETER");
    }

    @Test
    void aggregates_summarizeSubtreeByRelativeLevel() {
        AggregatesResponse resp = restTemplate.getForObject(url("/api/graph/nodes/N1/aggregates"), AggregatesResponse.class);

        assertThat(resp.levels()).isNotEmpty();
        assertThat(resp.levels().get(0).level()).isZero();
        assertThat(resp.levels().get(0).nodeCount()).isEqualTo(1);
    }

    @Test
    void childrenTransactions_filtersByTxnType() {
        ChildrenTransactionsResponse resp = restTemplate.getForObject(
                url("/api/graph/nodes/N1/children-transactions?txnType=POS"), ChildrenTransactionsResponse.class);

        assertThat(resp.transactions()).isNotEmpty();
        assertThat(resp.transactions()).allSatisfy(t -> assertThat(t.transaction().getTxnType()).isEqualTo("POS"));
    }

    @Test
    void childrenTransactions_rejectsInvalidTxnType() {
        ResponseEntity<ErrorResponse> resp = restTemplate.getForEntity(
                url("/api/graph/nodes/N1/children-transactions?txnType=BOGUS"), ErrorResponse.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().error()).isEqualTo("INVALID_PARAMETER");
    }
}
