-- Allow DOCTOR to approve or reject appointment deletion requests by default (configurable in Settings -> Permissions).
UPDATE role_actions
SET allowed = TRUE
WHERE role = 'DOCTOR' AND action = 'APPOINTMENT_APPROVE_DELETE';
