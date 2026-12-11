-- Unified clinic payment ledger (OPD fees, IPD interim advances, and IPD discharge settlements).

CREATE TABLE payment_transactions (
    id                BIGSERIAL PRIMARY KEY,
    transaction_code  VARCHAR(20)    NOT NULL UNIQUE,
    source_type       VARCHAR(20)    NOT NULL
                      CHECK (source_type IN ('APPOINTMENT', 'IPD_INTERIM', 'IPD_DISCHARGE')),
    status            VARCHAR(20)    NOT NULL DEFAULT 'COMPLETED'
                      CHECK (status IN ('COMPLETED', 'VOIDED')),
    patient_id        BIGINT         NOT NULL REFERENCES patients (id),
    appointment_id    BIGINT REFERENCES appointments (id) ON DELETE SET NULL,
    admission_id      BIGINT REFERENCES ipd_admissions (id),
    reference_code    VARCHAR(20)    NOT NULL,
    amount            NUMERIC(10, 2) NOT NULL CHECK (amount > 0),
    payment_method    VARCHAR(20)    NOT NULL
                      CHECK (payment_method IN ('CASH', 'UPI', 'CARD', 'BANK_TRANSFER')),
    payment_reference VARCHAR(100),
    paid_at           TIMESTAMP      NOT NULL DEFAULT now(),
    notes             VARCHAR(255),
    deleted           BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at        TIMESTAMP      NOT NULL DEFAULT now(),
    created_by        VARCHAR(50),
    updated_by        VARCHAR(50)
);
CREATE INDEX idx_txn_paid_at ON payment_transactions (paid_at);
CREATE INDEX idx_txn_patient ON payment_transactions (patient_id);
CREATE INDEX idx_txn_admission ON payment_transactions (admission_id);
CREATE INDEX idx_txn_source ON payment_transactions (source_type);
