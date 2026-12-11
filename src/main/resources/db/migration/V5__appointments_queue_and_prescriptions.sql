-- OPD walk-in queue, delete requests, unregistered guest requests, and digital prescriptions.

CREATE TABLE appointments (
    id                    BIGSERIAL PRIMARY KEY,
    appointment_code      VARCHAR(20)    NOT NULL UNIQUE,
    token_number          INT            NOT NULL,
    patient_id            BIGINT         NOT NULL REFERENCES patients (id),
    doctor_id             BIGINT         NOT NULL REFERENCES doctors (id),
    appointment_date      DATE           NOT NULL,
    appointment_time      TIME           NOT NULL,
    type                  VARCHAR(20)    NOT NULL CHECK (type IN ('CONSULTATION', 'FOLLOW_UP')),
    status                VARCHAR(20)    NOT NULL DEFAULT 'SCHEDULED'
                          CHECK (status IN ('SCHEDULED', 'ADMITTED', 'COMPLETED', 'NO_SHOW')),
    fee                   NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (fee >= 0),
    payment_method        VARCHAR(20)    NOT NULL DEFAULT 'CASH'
                          CHECK (payment_method IN ('CASH', 'UPI', 'CARD', 'BANK_TRANSFER')),
    weight_kg             NUMERIC(5, 2)
                          CHECK (weight_kg IS NULL OR (weight_kg >= 0.10 AND weight_kg <= 500.00)),
    temperature_f         NUMERIC(4, 1)
                          CHECK (temperature_f IS NULL OR (temperature_f BETWEEN 80.0 AND 115.0)),
    priority_status       VARCHAR(20)
                          CHECK (priority_status IS NULL OR priority_status IN ('REQUESTED', 'ACKNOWLEDGED')),
    priority_requested_at TIMESTAMP,
    version               BIGINT         NOT NULL DEFAULT 0,
    deleted               BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at            TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at            TIMESTAMP      NOT NULL DEFAULT now(),
    created_by            VARCHAR(50),
    updated_by            VARCHAR(50)
);
CREATE INDEX idx_appointments_date_doctor ON appointments (appointment_date, doctor_id);
CREATE INDEX idx_appointments_patient ON appointments (patient_id);
CREATE INDEX idx_appointments_status ON appointments (status);
CREATE UNIQUE INDEX uq_appointment_token ON appointments (appointment_date, token_number);
CREATE INDEX idx_appointments_queue ON appointments (appointment_date, status, token_number);
CREATE INDEX idx_appointments_priority
    ON appointments (appointment_date, priority_status, priority_requested_at)
    WHERE priority_status IS NOT NULL AND deleted = FALSE;

CREATE TABLE appointment_delete_requests (
    id               BIGSERIAL PRIMARY KEY,
    appointment_id   BIGINT REFERENCES appointments (id) ON DELETE SET NULL,
    appointment_code VARCHAR(20)  NOT NULL,
    patient_id       BIGINT REFERENCES patients (id),
    patient_name     VARCHAR(100) NOT NULL,
    patient_phone    VARCHAR(20)  NOT NULL,
    appointment_date DATE         NOT NULL,
    token_number     INT          NOT NULL,
    status           VARCHAR(10)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    decided_by       VARCHAR(50),
    decided_at       TIMESTAMP,
    deleted          BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at       TIMESTAMP    NOT NULL DEFAULT now(),
    created_by       VARCHAR(50),
    updated_by       VARCHAR(50)
);
CREATE UNIQUE INDEX uq_delete_request_pending ON appointment_delete_requests (appointment_id) WHERE status = 'PENDING';
CREATE INDEX idx_delete_requests_status ON appointment_delete_requests (status);

CREATE TABLE walk_in_requests (
    id                     BIGSERIAL PRIMARY KEY,
    request_code           VARCHAR(20)  NOT NULL UNIQUE,
    guest_name             VARCHAR(100) NOT NULL,
    guest_phone            VARCHAR(20),
    patient_id             BIGINT REFERENCES patients (id),
    doctor_id              BIGINT       NOT NULL REFERENCES doctors (id),
    visit_date             DATE         NOT NULL DEFAULT CURRENT_DATE,
    purpose                VARCHAR(500),
    status                 VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                           CHECK (status IN ('PENDING', 'ACCEPTED', 'CHECKED_IN', 'DEFERRED', 'DECLINED', 'COMPLETED', 'CANCELLED')),
    response_type          VARCHAR(20)
                           CHECK (response_type IS NULL OR response_type IN
                                  ('IMMEDIATE', 'WAIT_10_MIN', 'WAIT_20_MIN', 'WAIT_30_MIN', 'WAIT_60_MIN', 'TOMORROW', 'CUSTOM')),
    estimated_wait_minutes INT
                           CHECK (estimated_wait_minutes IS NULL OR (estimated_wait_minutes BETWEEN 0 AND 480)),
    expected_date          DATE,
    expected_at            TIMESTAMP,
    accepted_at            TIMESTAMP,
    checked_in_at          TIMESTAMP,
    completed_at           TIMESTAMP,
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

CREATE TABLE prescriptions (
    id             BIGSERIAL PRIMARY KEY,
    appointment_id BIGINT    NOT NULL UNIQUE REFERENCES appointments (id) ON DELETE CASCADE,
    patient_id     BIGINT    NOT NULL REFERENCES patients (id),
    strokes        TEXT      NOT NULL DEFAULT '[]',
    weight_strokes TEXT      NOT NULL DEFAULT '[]',
    follow_up_date DATE,
    completed_at   TIMESTAMP,
    deleted        BOOLEAN   NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMP NOT NULL DEFAULT now(),
    updated_at     TIMESTAMP NOT NULL DEFAULT now(),
    created_by     VARCHAR(50),
    updated_by     VARCHAR(50)
);
CREATE INDEX idx_prescriptions_patient ON prescriptions (patient_id);
