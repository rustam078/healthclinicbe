-- Extensions and database sequences used for human-readable clinic codes.

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE SEQUENCE patient_code_seq START 1;
CREATE SEQUENCE appointment_code_seq START 1;
CREATE SEQUENCE ipd_code_seq START 1;
CREATE SEQUENCE walk_in_code_seq START 1;
CREATE SEQUENCE transaction_code_seq START 1;
