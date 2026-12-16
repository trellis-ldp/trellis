-- The ldp:inbox and oa:annotationService Link headers are no longer derived from user-managed triples.
-- These columns only held copies of values that remain in the description table.
ALTER TABLE resource DROP COLUMN ldp_inbox, DROP COLUMN oa_annotation_service;
