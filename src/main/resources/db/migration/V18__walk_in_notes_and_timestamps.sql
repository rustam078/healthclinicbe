-- Track walk-in check-in approval (accepted_at) and checkout (completed_at) timestamps.
ALTER TABLE walk_in_requests
    ADD COLUMN accepted_at  TIMESTAMP,
    ADD COLUMN completed_at TIMESTAMP;
