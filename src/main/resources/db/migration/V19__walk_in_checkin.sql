-- Add CHECKED_IN status and checked_in_at timestamp so consultation duration is measured from actual check-in to checkout.
ALTER TABLE walk_in_requests
    ADD COLUMN checked_in_at TIMESTAMP;

ALTER TABLE walk_in_requests DROP CONSTRAINT walk_in_requests_status_check;
ALTER TABLE walk_in_requests ADD CONSTRAINT walk_in_requests_status_check
    CHECK (status IN ('PENDING', 'ACCEPTED', 'CHECKED_IN', 'DEFERRED', 'DECLINED', 'COMPLETED', 'CANCELLED'));
