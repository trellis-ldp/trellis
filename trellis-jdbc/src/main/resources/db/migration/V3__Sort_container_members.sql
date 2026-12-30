-- Container listings are read in pages, sorted by the code points of the subject. The collation must match the one in
-- the query, or else PostgreSQL cannot use the index for sorting. This index also replaces the one on is_part_of alone.
CREATE INDEX idx_resource_member_order ON resource (is_part_of, subject COLLATE "C");
DROP INDEX idx_resource_parent;
