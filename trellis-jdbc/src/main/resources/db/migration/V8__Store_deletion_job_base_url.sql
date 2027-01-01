-- A background job has no request, but its notifications and audit records need the URL that clients use.
-- There are no jobs yet, because no earlier version creates them.
ALTER TABLE deletion_job ADD COLUMN base_url text NOT NULL;

COMMENT ON COLUMN deletion_job.base_url IS 'The base URL of the server in the request that created the job.';
