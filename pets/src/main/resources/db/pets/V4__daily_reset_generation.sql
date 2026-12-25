-- Every existing row belongs to generation zero. Opening a new allowance neither
-- changes the award history nor invalidates the unique deadline IDs.
ALTER TABLE pets ADD COLUMN daily_generation BIGINT NOT NULL DEFAULT 0;
ALTER TABLE rewards ADD COLUMN daily_generation BIGINT NOT NULL DEFAULT 0;
