-- Guest / walk-in doctor visits without requiring patient registration or token numbers.
CREATE SEQUENCE walk_in_code_seq START 1;

CREATE TABLE walk_in_requests (
    id                     BIGSERIAL PRIMARY KEY,
    request_code           VARCHAR(20)  NOT NULL UNIQUE,
    guest_name             VARCHAR(100) NOT NULL,
    guest_phone            VARCHAR(20),
    patient_id             BIGINT REFERENCES patients (id),
    doctor_id              BIGINT       NOT NULL REFERENCES doctors (id),
    visit_date             DATE         NOT NULL DEFAULT CURRENT_DATE,
    purpose                VARCHAR(255),
    status                 VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                           CHECK (status IN ('PENDING', 'ACCEPTED', 'DEFERRED', 'DECLINED', 'COMPLETED', 'CANCELLED')),
    response_type          VARCHAR(20)
                           CHECK (response_type IS NULL OR response_type IN
                                  ('IMMEDIATE', 'WAIT_10_MIN', 'WAIT_20_MIN', 'WAIT_30_MIN', 'WAIT_60_MIN', 'TOMORROW', 'CUSTOM')),
    estimated_wait_minutes INT
                           CHECK (estimated_wait_minutes IS NULL OR (estimated_wait_minutes BETWEEN 0 AND 480)),
    expected_date          DATE,
    expected_at            TIMESTAMP,
    doctor_note            VARCHAR(500),
    version                BIGINT       NOT NULL DEFAULT 0,
    deleted                BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at             TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at             TIMESTAMP    NOT NULL DEFAULT now(),
    created_by             VARCHAR(50),
    updated_by             VARCHAR(50)
);

CREATE INDEX idx_walk_ins_date_status ON walk_in_requests (visit_date, status) WHERE deleted = FALSE;
CREATE INDEX idx_walk_ins_expected_date ON walk_in_requests (expected_date, status) WHERE deleted = FALSE;
CREATE INDEX idx_walk_ins_doctor ON walk_in_requests (doctor_id, visit_date) WHERE deleted = FALSE;

INSERT INTO role_actions (role, action, allowed) VALUES
    ('ADMIN', 'WALK_IN_RESPOND', TRUE),
    ('STAFF', 'WALK_IN_RESPOND', FALSE);
