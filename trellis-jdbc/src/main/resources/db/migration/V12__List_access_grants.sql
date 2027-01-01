-- The clients that can use each permission, so that a grant can be hidden from the others
ALTER TABLE access_permission
    ADD COLUMN clients text[] NOT NULL,
    ADD COLUMN clients_excluded boolean NOT NULL;

COMMENT ON COLUMN access_permission.clients IS 'The clients in the constraints of the permission.';
COMMENT ON COLUMN access_permission.clients_excluded IS
    'Whether the clients are those that cannot use the permission, instead of those that can.';

-- This lists the grants of a storage, one page at a time
CREATE INDEX idx_access_grant_active ON access_grant (storage_id, id) WHERE revoked IS NULL;

-- This lists the grants of an agent in the same way. Without these copies, listing one page for an agent with many
-- grants would read all of them.
ALTER TABLE access_target
    ADD COLUMN storage_id bigint NOT NULL,
    ADD COLUMN grant_id uuid NOT NULL;

COMMENT ON COLUMN access_target.storage_id IS 'A copy of the storage of the grant.';
COMMENT ON COLUMN access_target.grant_id IS 'A copy of the grant of the permission.';

CREATE INDEX idx_access_target_list ON access_target (storage_id, assignee, grant_id) WHERE revoked IS NULL;
