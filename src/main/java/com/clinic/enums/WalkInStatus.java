package com.clinic.enums;

import com.clinic.util.WorkflowStatus;

/**
 * Lifecycle of a guest / walk-in doctor visit request.
 * Staff may cancel only while PENDING; doctor accepts (or auto checks in on Immediate),
 * checks in when free, and marks COMPLETED at checkout.
 */
public enum WalkInStatus implements WorkflowStatus<WalkInStatus> {
    PENDING,
    ACCEPTED,
    CHECKED_IN,
    DEFERRED,
    DECLINED,
    COMPLETED,
    CANCELLED;

    @Override
    public boolean canMoveTo(WalkInStatus next) {
        return switch (this) {
            case PENDING -> next == ACCEPTED || next == CHECKED_IN || next == DEFERRED || next == DECLINED || next == CANCELLED;
            case ACCEPTED -> next == CHECKED_IN;
            case CHECKED_IN -> next == COMPLETED;
            case DEFERRED -> next == ACCEPTED || next == CHECKED_IN || next == DECLINED;
            case DECLINED, COMPLETED, CANCELLED -> false;
        };
    }
}
