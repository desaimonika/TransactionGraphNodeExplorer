package com.iacuitydemo.web.dto;

import com.iacuitydemo.model.NodeTransaction;

/** A transaction together with the id of the child node it belongs to. */
public record ChildTransactionView(String nodeId, NodeTransaction transaction) {
}
