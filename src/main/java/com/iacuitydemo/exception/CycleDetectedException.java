package com.iacuitydemo.exception;

/**
 * Raised when traversing the dataset (either up the parentId chain or down
 * through children) revisits a node already seen on the current path,
 * meaning the data contains a cycle. Thrown per-request rather than at
 * startup so a cycle in one part of the dataset does not prevent the
 * application from loading or serving unrelated nodes.
 */
public class CycleDetectedException extends RuntimeException {

    public CycleDetectedException(String message) {
        super(message);
    }
}
