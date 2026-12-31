-- The links that the server manages are not stored, because they follow from the other columns.
ALTER TABLE resource ADD COLUMN linkset jsonb;

COMMENT ON COLUMN resource.linkset IS 'The links that clients manage, in the structure of application/linkset+json.';
