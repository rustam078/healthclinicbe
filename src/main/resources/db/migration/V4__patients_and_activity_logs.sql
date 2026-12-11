-- Registered patients and shared clinic activity audit timeline.

CREATE TABLE patients (
    id                      BIGSERIAL PRIMARY KEY,
    patient_code            VARCHAR(20)  NOT NULL UNIQUE,
    full_name               VARCHAR(100) NOT NULL,
    phone                   VARCHAR(20)  NOT NULL,
    gender                  VARCHAR(10)  NOT NULL CHECK (gender IN ('MALE', 'FEMALE', 'OTHER')),
    date_of_birth           DATE,
    address                 VARCHAR(255),
    emergency_contact_name  VARCHAR(100),
    emergency_contact_phone VARCHAR(20),
    blood_group             VARCHAR(5),
    status                  VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    deleted                 BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP    NOT NULL DEFAULT now(),
    created_by              VARCHAR(50),
    updated_by              VARCHAR(50)
);
CREATE INDEX idx_patients_name ON patients (lower(full_name));
CREATE INDEX idx_patients_phone ON patients (phone);
CREATE INDEX idx_patients_created ON patients (created_at);
CREATE INDEX idx_patients_name_trgm ON patients USING gin (lower(full_name) gin_trgm_ops);
CREATE INDEX idx_patients_phone_trgm ON patients USING gin (lower(phone) gin_trgm_ops);
CREATE INDEX idx_patients_code_trgm ON patients USING gin (lower(patient_code) gin_trgm_ops);

CREATE TABLE activity_logs (
    id           BIGSERIAL PRIMARY KEY,
    entity_type  VARCHAR(30)  NOT NULL,
    entity_id    BIGINT       NOT NULL,
    patient_id   BIGINT REFERENCES patients (id),
    action       VARCHAR(30)  NOT NULL,
    description  VARCHAR(500) NOT NULL,
    performed_by VARCHAR(50),
    performed_at TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX idx_activity_entity ON activity_logs (entity_type, entity_id);
CREATE INDEX idx_activity_patient ON activity_logs (patient_id);
