-- Access to a container can include everything below it, so a request has to find all the ancestors of a resource. This
-- table makes that one indexed lookup, however deep the resource is.
CREATE TABLE resource_closure (
    ancestor_id bigint NOT NULL REFERENCES resource (id) ON DELETE CASCADE,
    descendant_id bigint NOT NULL REFERENCES resource (id) ON DELETE CASCADE,
    depth integer NOT NULL,
    PRIMARY KEY (descendant_id, ancestor_id)
);

COMMENT ON TABLE resource_closure IS 'Every pair of a resource and one of its ancestors, derived from resource.is_part_of.';
COMMENT ON COLUMN resource_closure.ancestor_id IS 'The ancestor in the resource table.';
COMMENT ON COLUMN resource_closure.descendant_id IS 'The resource in the resource table. Each resource is also its own descendant.';
COMMENT ON COLUMN resource_closure.depth IS 'The number of levels between the two, which is 0 for the resource itself.';

-- This finds everything below a resource
CREATE INDEX idx_resource_closure_ancestor ON resource_closure (ancestor_id, depth);

-- The first migration creates the root resource
INSERT INTO resource_closure (ancestor_id, descendant_id, depth)
    SELECT id, id, 0 FROM resource WHERE subject = 'trellis:data/';
