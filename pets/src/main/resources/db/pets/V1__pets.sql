CREATE TABLE pets (
    user_id UUID PRIMARY KEY,
    name VARCHAR(30) NOT NULL,
    experience INTEGER NOT NULL DEFAULT 0 CHECK (experience >= 0),
    meals INTEGER NOT NULL DEFAULT 0 CHECK (meals >= 0)
);
