package com.iacuitydemo.service;

import com.iacuitydemo.exception.CycleDetectedException;
import com.iacuitydemo.exception.InvalidParameterException;
import com.iacuitydemo.exception.NodeNotFoundException;
import com.iacuitydemo.model.GraphNode;
import com.iacuitydemo.model.NodeTransaction;
import com.iacuitydemo.repository.GraphRepository;
import com.iacuitydemo.web.dto.AggregatesResponse;
import com.iacuitydemo.web.dto.ChildTreeNode;
import com.iacuitydemo.web.dto.ChildrenTransactionsResponse;
import com.iacuitydemo.web.dto.NodeDetailsResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link GraphService} against a hand-built, mocked
 * {@link GraphRepository}, so hierarchy edge cases (orphans, cycles,
 * missing nodes) can be exercised without depending on the shape of the
 * real dataset file.
 */
@ExtendWith(MockitoExtension.class)
class GraphServiceTest {

    @Mock
    private GraphRepository repository;

    private GraphNode node(String id, String parentId, NodeTransaction... txns) {
        GraphNode node = new GraphNode();
        node.setId(id);
        node.setParentId(parentId);
        node.setName("Node " + id);
        node.setAccountNumber("ACC-" + id);
        node.setTransactions(List.of(txns));
        return node;
    }

    private NodeTransaction txn(String txnId, String type, double amount) {
        NodeTransaction t = new NodeTransaction();
        t.setTxnId(txnId);
        t.setDirection("CREDIT");
        t.setTxnType(type);
        t.setAmount(amount);
        t.setCurrency("INR");
        t.setTimestamp("2025-01-01T00:00:00Z");
        t.setDescription(type + " " + txnId);
        return t;
    }

    private GraphService newService() {
        return new GraphService(repository);
    }

    @Test
    void rootNode_hasLevelZeroAndIsRoot() {
        GraphNode n1 = node("N1", null);
        when(repository.findById("N1")).thenReturn(Optional.of(n1));
        when(repository.findDirectChildren("N1")).thenReturn(List.of());

        NodeDetailsResponse resp = newService().getNodeDetails("N1", 1);

        assertThat(resp.level()).isZero();
        assertThat(resp.isRoot()).isTrue();
        assertThat(resp.isLeaf()).isTrue();
        assertThat(resp.parentChain()).isEmpty();
    }

    @Test
    void childNode_levelIsParentLevelPlusOne() {
        GraphNode n1 = node("N1", null);
        GraphNode n2 = node("N2", "N1");
        when(repository.findById("N1")).thenReturn(Optional.of(n1));
        when(repository.findById("N2")).thenReturn(Optional.of(n2));
        lenient().when(repository.findDirectChildren("N1")).thenReturn(List.of(n2));
        when(repository.findDirectChildren("N2")).thenReturn(List.of());

        NodeDetailsResponse resp = newService().getNodeDetails("N2", 1);

        assertThat(resp.level()).isEqualTo(1);
        assertThat(resp.isRoot()).isFalse();
        assertThat(resp.parentChain()).extracting("id").containsExactly("N1");
    }

    @Test
    void nodeWithMissingParent_isTreatedAsRootLikeOrphan() {
        GraphNode n19 = node("N19", "N99");
        when(repository.findById("N19")).thenReturn(Optional.of(n19));
        when(repository.findById("N99")).thenReturn(Optional.empty());
        when(repository.findDirectChildren("N19")).thenReturn(List.of());

        NodeDetailsResponse resp = newService().getNodeDetails("N19", 1);

        assertThat(resp.level()).isZero();
        assertThat(resp.isRoot()).isTrue();
        assertThat(resp.parentChain()).isEmpty();
    }

    @Test
    void unknownNode_throwsNodeNotFound() {
        when(repository.findById("N999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> newService().getNodeDetails("N999", 1))
                .isInstanceOf(NodeNotFoundException.class);
    }

    @Test
    void cyclicParentChain_throwsCycleDetected() {
        GraphNode a = node("A", "B");
        GraphNode b = node("B", "A");
        when(repository.findById("A")).thenReturn(Optional.of(a));
        when(repository.findById("B")).thenReturn(Optional.of(b));

        assertThatThrownBy(() -> newService().getNodeDetails("A", 1))
                .isInstanceOf(CycleDetectedException.class);
    }

    @Test
    void maxDepthOutOfRange_throwsInvalidParameter() {
        GraphService service = newService();

        assertThatThrownBy(() -> service.getNodeDetails("N1", -1))
                .isInstanceOf(InvalidParameterException.class);
        assertThatThrownBy(() -> service.getNodeDetails("N1", 6))
                .isInstanceOf(InvalidParameterException.class);
    }

    @Test
    void childrenTree_respectsMaxDepth() {
        GraphNode n1 = node("N1", null);
        GraphNode n2 = node("N2", "N1");
        GraphNode n3 = node("N3", "N2");
        when(repository.findById("N1")).thenReturn(Optional.of(n1));
        when(repository.findDirectChildren("N1")).thenReturn(List.of(n2));
        when(repository.findDirectChildren("N2")).thenReturn(List.of(n3));

        NodeDetailsResponse resp = newService().getNodeDetails("N1", 2);

        assertThat(resp.childrenTree()).hasSize(1);
        ChildTreeNode level1 = resp.childrenTree().get(0);
        assertThat(level1.id()).isEqualTo("N2");
        assertThat(level1.children()).hasSize(1);
        ChildTreeNode level2 = level1.children().get(0);
        assertThat(level2.id()).isEqualTo("N3");
        assertThat(level2.children()).isEmpty();
    }

    @Test
    void levelAggregates_sumsCountsAndAmountsPerRelativeLevel() {
        GraphNode root = node("R", null, txn("T1", "POS", 100.0));
        GraphNode child = node("C", "R", txn("T2", "ATM", 50.0), txn("T3", "ATM", 25.0));
        when(repository.findById("R")).thenReturn(Optional.of(root));
        when(repository.findDirectChildren("R")).thenReturn(List.of(child));
        when(repository.findDirectChildren("C")).thenReturn(List.of());

        AggregatesResponse resp = newService().getLevelAggregates("R");

        assertThat(resp.levels()).hasSize(2);
        assertThat(resp.levels().get(0).level()).isZero();
        assertThat(resp.levels().get(0).nodeCount()).isEqualTo(1);
        assertThat(resp.levels().get(0).transactionCount()).isEqualTo(1);
        assertThat(resp.levels().get(0).totalAmount()).isEqualTo(100.0);
        assertThat(resp.levels().get(1).level()).isEqualTo(1);
        assertThat(resp.levels().get(1).nodeCount()).isEqualTo(1);
        assertThat(resp.levels().get(1).transactionCount()).isEqualTo(2);
        assertThat(resp.levels().get(1).totalAmount()).isEqualTo(75.0);
    }

    @Test
    void cyclicDescendants_throwsCycleDetectedDuringAggregation() {
        GraphNode x = node("X", null);
        GraphNode y = node("Y", "X");
        when(repository.findById("X")).thenReturn(Optional.of(x));
        when(repository.findDirectChildren("X")).thenReturn(List.of(y));
        when(repository.findDirectChildren("Y")).thenReturn(List.of(x));

        GraphService service = newService();
        assertThatThrownBy(() -> service.getLevelAggregates("X"))
                .isInstanceOf(CycleDetectedException.class);
    }

    @Test
    void childrenTransactions_filtersByAmountAndType() {
        GraphNode root = node("R", null);
        GraphNode c1 = node("C1", "R", txn("T1", "POS", 100.0));
        GraphNode c2 = node("C2", "R", txn("T2", "ATM", 200.0));
        when(repository.findById("R")).thenReturn(Optional.of(root));
        when(repository.findDirectChildren("R")).thenReturn(List.of(c1, c2));

        ChildrenTransactionsResponse resp = newService().getChildrenTransactions("R", 150.0, null, null);

        assertThat(resp.transactions()).hasSize(1);
        assertThat(resp.transactions().get(0).nodeId()).isEqualTo("C2");
    }

    @Test
    void childrenTransactions_rejectsUnknownTxnType() {
        GraphNode root = node("R", null);
        when(repository.findById("R")).thenReturn(Optional.of(root));

        GraphService service = newService();
        assertThatThrownBy(() -> service.getChildrenTransactions("R", null, null, "BOGUS"))
                .isInstanceOf(InvalidParameterException.class);
    }

    @Test
    void childrenTransactions_rejectsInvertedAmountRange() {
        GraphNode root = node("R", null);
        when(repository.findById("R")).thenReturn(Optional.of(root));

        GraphService service = newService();
        assertThatThrownBy(() -> service.getChildrenTransactions("R", 500.0, 100.0, null))
                .isInstanceOf(InvalidParameterException.class);
    }
}
