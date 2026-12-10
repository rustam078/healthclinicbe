package com.clinic.enums;

/** Individual actions that can be allowed or denied per role, on top of module read/write access. */
public enum Action {
    APPOINTMENT_BOOK,
    APPOINTMENT_COMPLETE,
    APPOINTMENT_APPROVE_DELETE,
    APPOINTMENT_PRIORITIZE,
    APPOINTMENT_PRIORITY_ACK,
    IPD_DISCHARGE,
    PRESCRIPTION_VIEW,
    WALK_IN_CREATE,
    WALK_IN_RESPOND
}
