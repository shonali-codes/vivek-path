-- A row here is what makes an account an artist. Everyone is a visitor.
-- Gallery fields (username, bio, UPI ID...) arrive with the gallery itself.
CREATE TABLE artists (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL UNIQUE REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
