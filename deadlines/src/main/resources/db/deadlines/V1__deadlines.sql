CREATE TABLE deadlines (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    title VARCHAR(120) NOT NULL,
    description VARCHAR(1000),
    due_at TIMESTAMPTZ NOT NULL,
    difficulty VARCHAR(10) NOT NULL CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    status VARCHAR(10) NOT NULL CHECK (status IN ('OPEN', 'COMPLETED')),
    created_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    completion_key UUID,
    CONSTRAINT deadline_completion_consistent CHECK (
        (status = 'OPEN' AND completed_at IS NULL AND completion_key IS NULL) OR
        (status = 'COMPLETED' AND completed_at IS NOT NULL AND completion_key IS NOT NULL)
    )
);
CREATE INDEX deadlines_user_status_idx ON deadlines(user_id, status);
CREATE INDEX deadlines_user_due_idx ON deadlines(user_id, due_at);
