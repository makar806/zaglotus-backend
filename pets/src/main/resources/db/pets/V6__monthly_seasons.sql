-- Half-open periods [starts_at, ends_at). A manual split moves only the owner's
-- end boundary. Natural months with no meals need no row or acknowledgement.
CREATE TABLE pet_seasons (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES pets(user_id),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    xp INTEGER NOT NULL DEFAULT 0 CHECK (xp >= 0),
    end_key UUID,
    acknowledged BOOLEAN NOT NULL DEFAULT false,
    CHECK (starts_at < ends_at),
    UNIQUE(user_id, ends_at),
    UNIQUE(user_id, end_key),
    UNIQUE(user_id, id)
);

ALTER TABLE rewards ADD COLUMN season_id UUID;

-- Rebuild the score from the signed award history, resetting at zero after
-- a penalty. A previous debug level reset may have left less lifetime XP.
WITH history AS (
    SELECT user_id, deadline_id, gained_experience, applied_at,
           date_trunc('month', applied_at AT TIME ZONE 'Europe/Kirov') AS local_month
    FROM rewards
), cumulative AS (
    SELECT user_id, local_month, gained_experience,
           SUM(gained_experience) OVER (
               PARTITION BY user_id, local_month ORDER BY applied_at, deadline_id
               ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
           ) AS running
    FROM history
), scores AS (
    SELECT user_id, local_month,
           SUM(gained_experience) - LEAST(0, MIN(running)) AS xp
    FROM cumulative GROUP BY user_id, local_month
)
INSERT INTO pet_seasons(user_id, starts_at, ends_at, xp)
SELECT s.user_id, s.local_month AT TIME ZONE 'Europe/Kirov',
       (s.local_month + interval '1 month') AT TIME ZONE 'Europe/Kirov',
       CASE WHEN s.local_month = date_trunc('month', now() AT TIME ZONE 'Europe/Kirov')
            THEN LEAST(p.experience, s.xp) ELSE s.xp END
FROM scores s JOIN pets p ON p.user_id = s.user_id;

UPDATE rewards r SET season_id = s.id FROM pet_seasons s
WHERE r.user_id = s.user_id AND r.applied_at >= s.starts_at AND r.applied_at < s.ends_at;

ALTER TABLE rewards ALTER COLUMN season_id SET NOT NULL;
ALTER TABLE rewards ADD FOREIGN KEY (user_id, season_id) REFERENCES pet_seasons(user_id, id);
CREATE INDEX rewards_season_idx ON rewards (season_id, applied_at, deadline_id);
CREATE INDEX pet_seasons_pending_idx ON pet_seasons(user_id, ends_at) WHERE NOT acknowledged;
