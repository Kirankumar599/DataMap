package com.datamap.v1.storage;

/**
 * Ordered session states per API Contract v1.0 Section 4.
 */
public enum SessionState {
    CREATED(0),
    UPLOADED(1),
    SCANNED(2),
    LINKED(3),
    PURPOSE_SET(4),
    APPLIED(5),
    GONE(6);

    private final int order;

    SessionState(int order) {
        this.order = order;
    }

    public boolean isAtLeast(SessionState required) {
        return this != GONE && this.order >= required.order;
    }
}
