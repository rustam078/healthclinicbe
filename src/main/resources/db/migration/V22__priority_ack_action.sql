-- Separate action for acknowledging doctor-requested patient priority (Staff yes, Doctor no by default).
INSERT INTO role_actions (role, action, allowed) VALUES
    ('ADMIN',  'APPOINTMENT_PRIORITY_ACK', TRUE),
    ('STAFF',  'APPOINTMENT_PRIORITY_ACK', TRUE),
    ('DOCTOR', 'APPOINTMENT_PRIORITY_ACK', FALSE);
