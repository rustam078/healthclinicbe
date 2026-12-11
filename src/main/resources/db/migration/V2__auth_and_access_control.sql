-- Users, module permissions, and per-action access control.

CREATE TABLE app_users (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('ADMIN', 'DOCTOR', 'STAFF')),
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    deleted       BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMP    NOT NULL DEFAULT now(),
    created_by    VARCHAR(50),
    updated_by    VARCHAR(50)
);

CREATE TABLE role_permissions (
    id         BIGSERIAL PRIMARY KEY,
    role       VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'DOCTOR', 'STAFF')),
    module     VARCHAR(20) NOT NULL CHECK (module IN ('DASHBOARD', 'APPOINTMENT', 'IPD', 'REVENUE', 'PATIENT', 'SETTINGS')),
    access     VARCHAR(10) NOT NULL CHECK (access IN ('NONE', 'READ', 'WRITE')),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP   NOT NULL DEFAULT now(),
    updated_at TIMESTAMP   NOT NULL DEFAULT now(),
    created_by VARCHAR(50),
    updated_by VARCHAR(50),
    CONSTRAINT uq_role_module UNIQUE (role, module)
);

CREATE TABLE role_actions (
    id         BIGSERIAL PRIMARY KEY,
    role       VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'DOCTOR', 'STAFF')),
    action     VARCHAR(40) NOT NULL,
    allowed    BOOLEAN     NOT NULL DEFAULT FALSE,
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP   NOT NULL DEFAULT now(),
    updated_at TIMESTAMP   NOT NULL DEFAULT now(),
    created_by VARCHAR(50),
    updated_by VARCHAR(50),
    CONSTRAINT uq_role_action UNIQUE (role, action)
);

-- Default module access per role (editable by ADMIN from Settings -> Permissions)
INSERT INTO role_permissions (role, module, access) VALUES
    ('ADMIN',  'DASHBOARD',   'WRITE'),
    ('ADMIN',  'APPOINTMENT', 'WRITE'),
    ('ADMIN',  'IPD',         'WRITE'),
    ('ADMIN',  'REVENUE',     'WRITE'),
    ('ADMIN',  'PATIENT',     'WRITE'),
    ('ADMIN',  'SETTINGS',    'WRITE'),
    ('DOCTOR', 'DASHBOARD',   'READ'),
    ('DOCTOR', 'APPOINTMENT', 'WRITE'),
    ('DOCTOR', 'IPD',         'WRITE'),
    ('DOCTOR', 'REVENUE',     'READ'),
    ('DOCTOR', 'PATIENT',     'READ'),
    ('DOCTOR', 'SETTINGS',    'NONE'),
    ('STAFF',  'DASHBOARD',   'READ'),
    ('STAFF',  'APPOINTMENT', 'WRITE'),
    ('STAFF',  'IPD',         'WRITE'),
    ('STAFF',  'REVENUE',     'WRITE'),
    ('STAFF',  'PATIENT',     'WRITE'),
    ('STAFF',  'SETTINGS',    'NONE');

-- Default fine-grained clinical & front-desk actions per role
INSERT INTO role_actions (role, action, allowed) VALUES
    ('ADMIN',  'APPOINTMENT_BOOK',           TRUE),
    ('ADMIN',  'APPOINTMENT_COMPLETE',       TRUE),
    ('ADMIN',  'APPOINTMENT_APPROVE_DELETE', TRUE),
    ('ADMIN',  'APPOINTMENT_PRIORITIZE',     TRUE),
    ('ADMIN',  'APPOINTMENT_PRIORITY_ACK',   TRUE),
    ('ADMIN',  'IPD_DISCHARGE',              TRUE),
    ('ADMIN',  'PRESCRIPTION_VIEW',          TRUE),
    ('ADMIN',  'WALK_IN_CREATE',             TRUE),
    ('ADMIN',  'WALK_IN_RESPOND',            TRUE),
    ('DOCTOR', 'APPOINTMENT_BOOK',           FALSE),
    ('DOCTOR', 'APPOINTMENT_COMPLETE',       TRUE),
    ('DOCTOR', 'APPOINTMENT_APPROVE_DELETE', TRUE),
    ('DOCTOR', 'APPOINTMENT_PRIORITIZE',     TRUE),
    ('DOCTOR', 'APPOINTMENT_PRIORITY_ACK',   FALSE),
    ('DOCTOR', 'IPD_DISCHARGE',              TRUE),
    ('DOCTOR', 'PRESCRIPTION_VIEW',          TRUE),
    ('DOCTOR', 'WALK_IN_CREATE',             FALSE),
    ('DOCTOR', 'WALK_IN_RESPOND',            TRUE),
    ('STAFF',  'APPOINTMENT_BOOK',           TRUE),
    ('STAFF',  'APPOINTMENT_COMPLETE',       FALSE),
    ('STAFF',  'APPOINTMENT_APPROVE_DELETE', FALSE),
    ('STAFF',  'APPOINTMENT_PRIORITIZE',     FALSE),
    ('STAFF',  'APPOINTMENT_PRIORITY_ACK',   TRUE),
    ('STAFF',  'IPD_DISCHARGE',              TRUE),
    ('STAFF',  'PRESCRIPTION_VIEW',          TRUE),
    ('STAFF',  'WALK_IN_CREATE',             TRUE),
    ('STAFF',  'WALK_IN_RESPOND',            FALSE);

-- Default accounts for initial clinic setup (password: Test123!; change in Settings -> Users)
INSERT INTO app_users (username, password_hash, full_name, role, active) VALUES
    ('admin',  '$2a$10$CVhL2hl3bVQUivaaW.a/du0IcLLpCyBLB5nlrBNdrSyu9EhOzGRn.', 'Administrator', 'ADMIN',  TRUE),
    ('doctor', '$2a$10$CVhL2hl3bVQUivaaW.a/du0IcLLpCyBLB5nlrBNdrSyu9EhOzGRn.', 'Doctor',        'DOCTOR', TRUE),
    ('staff',  '$2a$10$CVhL2hl3bVQUivaaW.a/du0IcLLpCyBLB5nlrBNdrSyu9EhOzGRn.', 'Clinic Staff',  'STAFF',  TRUE);
