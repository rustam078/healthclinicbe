-- IPD admissions and per-bed occupancy stay segments (rate locked at assignment time).

CREATE TABLE ipd_admissions (
    id                      BIGSERIAL PRIMARY KEY,
    ipd_code                VARCHAR(20)    NOT NULL UNIQUE,
    patient_id              BIGINT         NOT NULL REFERENCES patients (id),
    doctor_id               BIGINT         NOT NULL REFERENCES doctors (id),
    bed_id                  BIGINT         NOT NULL REFERENCES beds (id),
    admitted_at             TIMESTAMP      NOT NULL,
    expected_discharge_date DATE,
    reason                  VARCHAR(255)   NOT NULL,
    notes                   VARCHAR(1000),
    status                  VARCHAR(20)    NOT NULL DEFAULT 'ADMITTED' CHECK (status IN ('ADMITTED', 'DISCHARGED')),
    discharged_at           TIMESTAMP,
    discharge_condition     VARCHAR(20)
                            CHECK (discharge_condition IN ('RECOVERED', 'IMPROVED', 'REFERRED', 'AGAINST_ADVICE', 'DECEASED')),
    discharge_notes         VARCHAR(1000),
    discharge_summary       VARCHAR(2000),
    room_charges_total      NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (room_charges_total >= 0),
    service_charges_total   NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (service_charges_total >= 0),
    discount_amount         NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    discount_reason         VARCHAR(255),
    net_payable_amount      NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (net_payable_amount >= 0),
    paid_amount             NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0),
    payment_status          VARCHAR(20)    NOT NULL DEFAULT 'UNBILLED' CHECK (payment_status IN ('UNBILLED', 'PAID')),
    payment_method          VARCHAR(20)
                            CHECK (payment_method IN ('CASH', 'UPI', 'CARD', 'BANK_TRANSFER')),
    payment_reference       VARCHAR(100),
    version                 BIGINT         NOT NULL DEFAULT 0,
    deleted                 BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP      NOT NULL DEFAULT now(),
    created_by              VARCHAR(50),
    updated_by              VARCHAR(50),
    CONSTRAINT chk_discharge_after_admit CHECK (discharged_at IS NULL OR discharged_at >= admitted_at)
);
CREATE INDEX idx_ipd_patient ON ipd_admissions (patient_id);
CREATE INDEX idx_ipd_status ON ipd_admissions (status);
CREATE INDEX idx_ipd_admitted ON ipd_admissions (admitted_at);
CREATE UNIQUE INDEX uq_ipd_active_bed ON ipd_admissions (bed_id) WHERE status = 'ADMITTED' AND deleted = FALSE;
CREATE UNIQUE INDEX uq_ipd_active_patient ON ipd_admissions (patient_id) WHERE status = 'ADMITTED' AND deleted = FALSE;

CREATE TABLE ipd_bed_stays (
    id            BIGSERIAL PRIMARY KEY,
    admission_id  BIGINT         NOT NULL REFERENCES ipd_admissions (id),
    bed_id        BIGINT         NOT NULL REFERENCES beds (id),
    room_number   VARCHAR(20)    NOT NULL,
    room_type     VARCHAR(20)    NOT NULL
                  CHECK (room_type IN ('GENERAL', 'SEMI_PRIVATE', 'PRIVATE', 'ICU')),
    bed_number    VARCHAR(20)    NOT NULL,
    daily_rate    NUMERIC(10, 2) NOT NULL CHECK (daily_rate >= 0),
    started_at    TIMESTAMP      NOT NULL,
    ended_at      TIMESTAMP,
    transfer_note VARCHAR(500),
    deleted       BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at    TIMESTAMP      NOT NULL DEFAULT now(),
    created_by    VARCHAR(50),
    updated_by    VARCHAR(50),
    CONSTRAINT chk_bed_stay_end_after_start CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE INDEX idx_ipd_bed_stays_admission ON ipd_bed_stays (admission_id);
CREATE UNIQUE INDEX uq_ipd_bed_stays_open ON ipd_bed_stays (admission_id)
    WHERE ended_at IS NULL AND deleted = FALSE;
