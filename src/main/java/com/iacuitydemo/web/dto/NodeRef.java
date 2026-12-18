package com.iacuitydemo.web.dto;

/** Minimal identifying view of a node, used inside {@code parentChain}. */
public record NodeRef(String id, String parentId, String name, String accountNumber) {
}
