-- Introduce dedicated DOCTOR role and separate front-desk creation actions (book appointment, add guest walk-in)
-- so clinics can restrict doctors to clinical actions while keeping staff permissions configurable.

ALTER TABLE app_users DROP CONSTRAINT app_users_role_check;
ALTER TABLE app_users ADD CONSTRAINT app_users_role_check CHECK (role IN ('ADMIN', 'DOCTOR', 'STAFF'));

ALTER TABLE role_permissions DROP CONSTRAINT role_permissions_role_check;
ALTER TABLE role_permissions ADD CONSTRAINT role_permissions_role_check CHECK (role IN ('ADMIN', 'DOCTOR', 'STAFF'));

ALTER TABLE role_actions DROP CONSTRAINT role_actions_role_check;
ALTER TABLE role_actions ADD CONSTRAINT role_actions_role_check CHECK (role IN ('ADMIN', 'DOCTOR', 'STAFF'));

-- Default module access for DOCTOR: clinical queue & view-only patients/IPD, no Settings
INSERT INTO role_permissions (role, module, access) VALUES
    ('DOCTOR', 'DASHBOARD',   'READ'),
    ('DOCTOR', 'APPOINTMENT', 'WRITE'),
    ('DOCTOR', 'IPD',         'READ'),
    ('DOCTOR', 'PATIENT',     'READ'),
    ('DOCTOR', 'SETTINGS',    'NONE');

-- Front-desk creation actions (STAFF yes, DOCTOR no by default)
INSERT INTO role_actions (role, action, allowed) VALUES
    ('ADMIN',  'APPOINTMENT_BOOK',           TRUE),
    ('ADMIN',  'WALK_IN_CREATE',             TRUE),
    ('STAFF',  'APPOINTMENT_BOOK',           TRUE),
    ('STAFF',  'WALK_IN_CREATE',             TRUE),
    ('DOCTOR', 'APPOINTMENT_COMPLETE',       TRUE),
    ('DOCTOR', 'APPOINTMENT_PRIORITIZE',     TRUE),
    ('DOCTOR', 'WALK_IN_RESPOND',            TRUE),
    ('DOCTOR', 'PRESCRIPTION_VIEW',          TRUE),
    ('DOCTOR', 'IPD_DISCHARGE',              TRUE),
    ('DOCTOR', 'APPOINTMENT_APPROVE_DELETE', FALSE),
    ('DOCTOR', 'APPOINTMENT_BOOK',           FALSE),
    ('DOCTOR', 'WALK_IN_CREATE',             FALSE);
