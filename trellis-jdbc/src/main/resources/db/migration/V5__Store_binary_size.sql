-- The size is recorded when the content is stored, so it is not known for existing binaries.
ALTER TABLE resource ADD COLUMN binary_size bigint;

COMMENT ON COLUMN resource.binary_size IS 'For an LDP-NR, the size of the binary in bytes, if known.';
