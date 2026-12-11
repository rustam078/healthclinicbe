package com.clinic.enums;

import com.clinic.util.WorkflowStatus;

/** Visit lifecycle: waits as Scheduled, moves to Admitted if sent to IPD, or ends as Completed / Missed (No-show). */
public enum AppointmentStatus implements WorkflowStatus<AppointmentStatus> {
    SCHEDULED, ADMITTED, COMPLETED, NO_SHOW;

    @Override
    public boolean canMoveTo(AppointmentStatus next) {
        return (this == SCHEDULED && (next == ADMITTED || next == COMPLETED || next == NO_SHOW))
                || (this == ADMITTED && next == COMPLETED);
    }
}
