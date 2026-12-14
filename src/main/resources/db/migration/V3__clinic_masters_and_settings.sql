-- Clinic master records (doctor, rooms, beds), clinic settings, and document print templates.

CREATE TABLE doctors (
    id                      BIGSERIAL PRIMARY KEY,
    full_name               VARCHAR(100)   NOT NULL,
    specialization          VARCHAR(100),
    phone                   VARCHAR(20),
    email                   VARCHAR(120),
    facilities              VARCHAR(255)            DEFAULT 'NICU, CPAP, Emergency & Vaccination',
    consultation_fee        NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (consultation_fee >= 0),
    follow_up_validity_days INT            NOT NULL DEFAULT 30 CHECK (follow_up_validity_days BETWEEN 0 AND 365),
    signature               TEXT,
    active                  BOOLEAN        NOT NULL DEFAULT TRUE,
    deleted                 BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP      NOT NULL DEFAULT now(),
    created_by              VARCHAR(50),
    updated_by              VARCHAR(50)
);

CREATE TABLE room_types (
    id                   BIGSERIAL PRIMARY KEY,
    name                 VARCHAR(60)    NOT NULL,
    default_daily_charge NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (default_daily_charge >= 0),
    description          VARCHAR(160),
    active               BOOLEAN        NOT NULL DEFAULT TRUE,
    deleted              BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at           TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at           TIMESTAMP      NOT NULL DEFAULT now(),
    created_by           VARCHAR(50),
    updated_by           VARCHAR(50)
);
CREATE UNIQUE INDEX uq_room_type_name ON room_types (lower(name)) WHERE deleted = FALSE;

CREATE TABLE floors (
    id           BIGSERIAL PRIMARY KEY,
    floor_number INT         NOT NULL,
    name         VARCHAR(60) NOT NULL,
    notes        VARCHAR(160),
    active       BOOLEAN     NOT NULL DEFAULT TRUE,
    deleted      BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP   NOT NULL DEFAULT now(),
    created_by   VARCHAR(50),
    updated_by   VARCHAR(50)
);
CREATE UNIQUE INDEX uq_floor_number ON floors (floor_number) WHERE deleted = FALSE;
CREATE UNIQUE INDEX uq_floor_name ON floors (lower(name)) WHERE deleted = FALSE;

CREATE TABLE rooms (
    id           BIGSERIAL PRIMARY KEY,
    floor_id     BIGINT         NOT NULL REFERENCES floors (id),
    room_type_id BIGINT         NOT NULL REFERENCES room_types (id),
    room_number  VARCHAR(30)    NOT NULL,
    daily_charge NUMERIC(10, 2) NOT NULL DEFAULT 0 CHECK (daily_charge >= 0),
    active       BOOLEAN        NOT NULL DEFAULT TRUE,
    deleted      BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP      NOT NULL DEFAULT now(),
    created_by   VARCHAR(50),
    updated_by   VARCHAR(50)
);
CREATE UNIQUE INDEX uq_room_number ON rooms (lower(room_number)) WHERE deleted = FALSE;
CREATE INDEX idx_rooms_floor ON rooms (floor_id);
CREATE INDEX idx_rooms_type ON rooms (room_type_id);

CREATE TABLE beds (
    id         BIGSERIAL PRIMARY KEY,
    room_id    BIGINT      NOT NULL REFERENCES rooms (id),
    bed_number VARCHAR(20) NOT NULL,
    status     VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE'
               CHECK (status IN ('AVAILABLE', 'OCCUPIED', 'RESERVED', 'MAINTENANCE')),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP   NOT NULL DEFAULT now(),
    updated_at TIMESTAMP   NOT NULL DEFAULT now(),
    created_by VARCHAR(50),
    updated_by VARCHAR(50)
);
CREATE UNIQUE INDEX uq_bed_number ON beds (room_id, lower(bed_number)) WHERE deleted = FALSE;
CREATE INDEX idx_beds_status ON beds (status);

CREATE TABLE clinic_settings (
    id                      BIGSERIAL PRIMARY KEY,
    clinic_name             VARCHAR(120)   NOT NULL,
    address                 VARCHAR(255),
    phone                   VARCHAR(30),
    email                   VARCHAR(120),
    website                 VARCHAR(120),
    registration_no         VARCHAR(60),
    header_text             VARCHAR(255),
    footer_text             VARCHAR(255),
    currency_symbol         VARCHAR(5)     NOT NULL DEFAULT '₹',
    availability_text       VARCHAR(60)             DEFAULT '24×7',
    sidebar_mode         VARCHAR(10) NOT NULL DEFAULT 'FULL' CHECK (sidebar_mode IN ('FULL', 'ICONS')),
    auto_refresh_seconds INT         NOT NULL DEFAULT 10 CHECK (auto_refresh_seconds BETWEEN 0 AND 600),
    logo_path               VARCHAR(255),
    logo_width              INT            NOT NULL DEFAULT 180 CHECK (logo_width BETWEEN 20 AND 600),
    logo_height             INT            NOT NULL DEFAULT 60 CHECK (logo_height BETWEEN 20 AND 300),
    logo_position           VARCHAR(10)    NOT NULL DEFAULT 'LEFT' CHECK (logo_position IN ('LEFT', 'CENTER', 'RIGHT')),
    deleted                 BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP      NOT NULL DEFAULT now(),
    created_by              VARCHAR(50),
    updated_by              VARCHAR(50)
);

CREATE TABLE document_templates (
    id                 BIGSERIAL PRIMARY KEY,
    template_type      VARCHAR(30)  NOT NULL UNIQUE
                       CHECK (template_type IN ('ADMISSION_FORM', 'DISCHARGE_SUMMARY', 'REPORT', 'PRESCRIPTION')),
    title              VARCHAR(120) NOT NULL,
    page_width         INT          NOT NULL CHECK (page_width BETWEEN 200 AND 2000),
    page_height        INT          NOT NULL CHECK (page_height BETWEEN 200 AND 3000),
    header_height      INT          NOT NULL CHECK (header_height BETWEEN 40 AND 400),
    logo_area_width    INT          NOT NULL CHECK (logo_area_width BETWEEN 20 AND 600),
    logo_area_height   INT          NOT NULL CHECK (logo_area_height BETWEEN 20 AND 300),
    padding            INT          NOT NULL CHECK (padding BETWEEN 0 AND 100),
    padding_top        INT          NOT NULL CHECK (padding_top BETWEEN 0 AND 200),
    padding_bottom     INT          NOT NULL CHECK (padding_bottom BETWEEN 0 AND 200),
    margin             INT          NOT NULL CHECK (margin BETWEEN 0 AND 100),
    header_padding_top INT          NOT NULL DEFAULT 0 CHECK (header_padding_top BETWEEN 0 AND 200),
    header_text_align  VARCHAR(10)  NOT NULL DEFAULT 'AUTO' CHECK (header_text_align IN ('AUTO', 'LEFT', 'CENTER', 'RIGHT')),
    show_logo          BOOLEAN      NOT NULL DEFAULT TRUE,
    show_footer        BOOLEAN      NOT NULL DEFAULT TRUE,
    footer_text        VARCHAR(255),
    accent_color       VARCHAR(7)   NOT NULL DEFAULT '#0f766e',
    deleted            BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at         TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at         TIMESTAMP    NOT NULL DEFAULT now(),
    created_by         VARCHAR(50),
    updated_by         VARCHAR(50)
);

-- Single clinic settings row; administrators edit it from Settings
INSERT INTO clinic_settings (clinic_name, address, phone, email, header_text, footer_text)
VALUES ('My Clinic', 'Clinic address (update in Settings)', '', '', 'Quality care, close to home', NULL);

-- Default print templates (CSS pixels at 96 dpi: A4 = 794 x 1123, A5 = 559 x 794)
INSERT INTO document_templates (
    template_type, title, page_width, page_height, header_height,
    logo_area_width, logo_area_height, padding, padding_top, padding_bottom, margin, footer_text
) VALUES
    ('ADMISSION_FORM',    'Admission Record',   794, 1123, 130, 180, 60, 32, 32, 32, 24, 'This is a clinic record. Amounts shown are estimates, not a bill.'),
    ('DISCHARGE_SUMMARY', 'Discharge Summary',  794, 1123, 130, 180, 60, 32, 32, 32, 24, 'Follow the advice above and contact the clinic in case of any concern.'),
    ('REPORT',            'Clinic Report',      794, 1123, 120, 180, 60, 32, 32, 32, 24, 'Generated from the clinic management system.'),
    ('PRESCRIPTION',      'Prescription',       794, 1123, 120, 180, 60, 28, 28, 28, 12, 'Take medicines as advised. Please bring this prescription on your next visit.');

-- Starter room categories (editable and extensible by administrators from Settings -> Rooms & beds)
INSERT INTO room_types (name, default_daily_charge, description, active) VALUES
    ('General',      1000.00, 'Shared general ward beds',              TRUE),
    ('Semi-Private', 2000.00, 'Limited sharing room',                  TRUE),
    ('Private',      3500.00, 'Single private patient room',           TRUE),
    ('ICU',          5500.00, 'Intensive care / critical monitoring',  TRUE);
