-- Reusable IPD service catalog and itemized patient services, tests, and extra charges.

CREATE TABLE ipd_service_items (
    id           BIGSERIAL PRIMARY KEY,
    name         VARCHAR(120)   NOT NULL,
    category     VARCHAR(20)    NOT NULL DEFAULT 'SERVICE'
                 CHECK (category IN ('SERVICE', 'TEST', 'MEDICATION', 'OTHER')),
    billing_unit VARCHAR(20)    NOT NULL DEFAULT 'PER_HOUR'
                 CHECK (billing_unit IN ('PER_HOUR', 'PER_DAY', 'PER_UNIT', 'FIXED')),
    unit_price   NUMERIC(10, 2) NOT NULL CHECK (unit_price >= 0),
    active       BOOLEAN        NOT NULL DEFAULT TRUE,
    deleted      BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP      NOT NULL DEFAULT now(),
    created_by   VARCHAR(50),
    updated_by   VARCHAR(50)
);
CREATE UNIQUE INDEX uq_ipd_service_items_name ON ipd_service_items (lower(name)) WHERE deleted = FALSE;

CREATE TABLE ipd_charges (
    id              BIGSERIAL PRIMARY KEY,
    admission_id    BIGINT         NOT NULL REFERENCES ipd_admissions (id),
    service_item_id BIGINT REFERENCES ipd_service_items (id),
    charge_date     DATE           NOT NULL,
    description     VARCHAR(160)   NOT NULL,
    category        VARCHAR(20)    NOT NULL DEFAULT 'SERVICE'
                    CHECK (category IN ('SERVICE', 'TEST', 'MEDICATION', 'OTHER')),
    billing_unit    VARCHAR(20)    NOT NULL DEFAULT 'FIXED'
                    CHECK (billing_unit IN ('PER_HOUR', 'PER_DAY', 'PER_UNIT', 'FIXED')),
    quantity        NUMERIC(10, 2) NOT NULL DEFAULT 1 CHECK (quantity > 0),
    unit_price      NUMERIC(10, 2) NOT NULL CHECK (unit_price >= 0),
    total_amount    NUMERIC(10, 2) NOT NULL CHECK (total_amount >= 0),
    notes           VARCHAR(500),
    deleted         BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP      NOT NULL DEFAULT now(),
    created_by      VARCHAR(50),
    updated_by      VARCHAR(50)
);
CREATE INDEX idx_ipd_charges_admission ON ipd_charges (admission_id, charge_date);

INSERT INTO ipd_service_items (name, category, billing_unit, unit_price, active)
VALUES
    ('Oxygen Support', 'SERVICE', 'PER_HOUR', 150.00, TRUE),
    ('Nebulizer', 'SERVICE', 'FIXED', 250.00, TRUE),
    ('Monitor / Ventilator', 'SERVICE', 'PER_DAY', 1200.00, TRUE),
    ('IV Drip / Infusion Set', 'SERVICE', 'PER_UNIT', 350.00, TRUE);
