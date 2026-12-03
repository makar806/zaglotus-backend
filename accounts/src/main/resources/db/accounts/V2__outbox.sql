CREATE TABLE outbox (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    payload TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);
CREATE INDEX outbox_pending_idx ON outbox(created_at) WHERE published_at IS NULL;
