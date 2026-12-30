-- Counting the members of a container takes longer as the container grows, so the number is stored with the container.
ALTER TABLE resource ADD COLUMN member_count bigint NOT NULL DEFAULT 0;

COMMENT ON COLUMN resource.member_count IS 'The number of resources that have this one as their parent. Triggers maintain it.';

UPDATE resource SET member_count = members.total
    FROM (SELECT is_part_of, count(*) AS total FROM resource WHERE is_part_of IS NOT NULL GROUP BY is_part_of) AS members
    WHERE resource.subject = members.is_part_of;

CREATE FUNCTION update_member_count() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.is_part_of IS NOT NULL THEN
        UPDATE resource SET member_count = member_count - 1 WHERE subject = OLD.is_part_of;
    END IF;
    IF NEW.is_part_of IS NOT NULL THEN
        UPDATE resource SET member_count = member_count + 1 WHERE subject = NEW.is_part_of;
    END IF;
    RETURN NULL;
END;
$$;

-- These run when the transaction commits, so that the row of the container is locked for as short a time as possible.
-- Otherwise, clients that write to the same container would wait for each other's whole request.
CREATE CONSTRAINT TRIGGER resource_member_added_or_removed AFTER INSERT OR DELETE ON resource
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION update_member_count();

-- Replacing a resource sets is_part_of to the same value, which does not change the count
CREATE CONSTRAINT TRIGGER resource_member_moved AFTER UPDATE OF is_part_of ON resource
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW WHEN (OLD.is_part_of IS DISTINCT FROM NEW.is_part_of) EXECUTE FUNCTION update_member_count();

-- A resource can be stored before its parent, so a new resource may already have members. Those written by the current
-- transaction are left out, because the triggers above add them when it commits.
CREATE FUNCTION initialize_member_count() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE resource SET member_count = members.total
        FROM (SELECT count(*) AS total FROM resource
            WHERE is_part_of = NEW.subject AND xmin <> pg_current_xact_id()::xid) AS members
        WHERE id = NEW.id AND members.total > 0;
    RETURN NULL;
END;
$$;

CREATE TRIGGER resource_added AFTER INSERT ON resource
    FOR EACH ROW EXECUTE FUNCTION initialize_member_count();
