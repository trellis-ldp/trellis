-- A background job has no request, but access can depend on the client application that made the request.
-- This is null if the request had no client identifier.
ALTER TABLE deletion_job ADD COLUMN client_id text;

COMMENT ON COLUMN deletion_job.client_id IS 'The identifier of the client application that created the job, if known.';
