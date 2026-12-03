CREATE TABLE processed_events (
    event_id UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE rewards (
    deadline_id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES pets(user_id),
    gained_experience INTEGER NOT NULL CHECK (gained_experience IN (20, 50, 100)),
    applied_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX rewards_user_idx ON rewards(user_id);
