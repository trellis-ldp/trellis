-- Deleting a container and everything in it happens in the background, and has to continue after a restart.
CREATE TABLE deletion_job (
    id uuid PRIMARY KEY,
    target text NOT NULL,
    agent text NOT NULL,
    delegated_by text,
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    checked bigint NOT NULL DEFAULT 0,
    deleted bigint NOT NULL DEFAULT 0,
    error text,
    claim uuid,
    created timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated timestamptz NOT NULL DEFAULT clock_timestamp(),
    finished timestamptz
);

COMMENT ON TABLE deletion_job IS 'The background jobs that delete a resource and everything that it contains.';
COMMENT ON COLUMN deletion_job.id IS 'The identifier of the job.';
COMMENT ON COLUMN deletion_job.target IS 'The internal IRI of the resource to delete.';
COMMENT ON COLUMN deletion_job.agent IS 'The IRI of the agent that requested the deletion.';
COMMENT ON COLUMN deletion_job.delegated_by IS 'The IRI of the user that delegated access to the agent, if there is one.';
COMMENT ON COLUMN deletion_job.state IS 'The state of the job.';
COMMENT ON COLUMN deletion_job.checked IS 'The number of resources for which the permission of the agent was checked.';
COMMENT ON COLUMN deletion_job.deleted IS 'The number of resources that were deleted.';
COMMENT ON COLUMN deletion_job.error IS 'The reason for the failure, if the job failed.';
COMMENT ON COLUMN deletion_job.claim IS 'Identifies the claim of the worker that has the job. Each claim has a new value.';
COMMENT ON COLUMN deletion_job.created IS 'When the job was created.';
COMMENT ON COLUMN deletion_job.updated IS 'When the worker last recorded its progress.';
COMMENT ON COLUMN deletion_job.finished IS 'When the job succeeded or failed.';

-- There is at most one unfinished job for each target
CREATE UNIQUE INDEX idx_deletion_job_unfinished ON deletion_job (target) WHERE finished IS NULL;
