-- Allow up to 50 words for walk-in guest purpose.
ALTER TABLE walk_in_requests
    ALTER COLUMN purpose TYPE VARCHAR(500);
