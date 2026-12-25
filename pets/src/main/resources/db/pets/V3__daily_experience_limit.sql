-- A completed deadline is a meal even when today's allowance is exhausted.
ALTER TABLE rewards DROP CONSTRAINT rewards_gained_experience_check;
ALTER TABLE rewards ADD CONSTRAINT rewards_gained_experience_check
    CHECK (gained_experience BETWEEN 0 AND 100);

-- The reward ledger already contains the authoritative UTC timestamps.
-- No rewrite of existing pet experience or reward history is needed.
CREATE INDEX rewards_user_day_idx ON rewards (user_id, applied_at)
    INCLUDE (gained_experience) WHERE gained_experience > 0;
