package com.iacuitydemo.model;

import java.util.List;

/**
 * A node in the transaction graph. The hierarchy is defined purely by
 * {@link #parentId}: a null parentId marks a root node, otherwise the node's
 * parent is whichever node in the dataset has a matching id (if any).
 */
public class GraphNode {

    private String id;
    private String parentId;
    private String name;
    private String accountNumber;
    private List<NodeTransaction> transactions;

    public GraphNode() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getParentId() {
        return parentId;
    }

    public void setParentId(String parentId) {
        this.parentId = parentId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public void setAccountNumber(String accountNumber) {
        this.accountNumber = accountNumber;
    }

    public List<NodeTransaction> getTransactions() {
        return transactions;
    }

    public void setTransactions(List<NodeTransaction> transactions) {
        this.transactions = transactions;
    }
}
