-- Doctor-controlled patient priority without changing original token numbers or creating extra tables.
ALTER TABLE appointments
    ADD COLUMN priority_status       VARCHAR(20)
        CHECK (priority_status IS NULL OR priority_status IN ('REQUESTED', 'ACKNOWLEDGED')),
    ADD COLUMN priority_requested_at TIMESTAMP,
    ADD COLUMN version               BIGINT NOT NULL DEFAULT 0;

CREATE INDEX idx_appointments_priority
    ON appointments (appointment_date, priority_status, priority_requested_at)
    WHERE priority_status IS NOT NULL AND deleted = FALSE;

INSERT INTO role_actions (role, action, allowed) VALUES
    ('ADMIN', 'APPOINTMENT_PRIORITIZE', TRUE),
    ('STAFF', 'APPOINTMENT_PRIORITIZE', FALSE);
