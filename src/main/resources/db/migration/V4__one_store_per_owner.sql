-- A merchant account owns a single store (hypothesis of the current sprint).
-- The unique constraint also protects against two creation requests sent at the same time.
-- Its index replaces the plain index on owner_id.
DROP INDEX IF EXISTS idx_store_owner_id;
ALTER TABLE store ADD CONSTRAINT store_owner_unique UNIQUE (owner_id);
