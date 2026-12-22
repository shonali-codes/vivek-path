-- An artist's row exists from the moment they become one, so gallery fields start empty.
-- A gallery is set up once it has a name and a username.
ALTER TABLE artists
    ADD COLUMN gallery_name   TEXT,
    ADD COLUMN username       TEXT UNIQUE,
    ADD COLUMN youtube_handle TEXT,
    ADD COLUMN bio            TEXT,
    ADD COLUMN upi_id         TEXT,
    ADD CONSTRAINT gallery_has_name_and_username CHECK ((gallery_name IS NULL) = (username IS NULL)),
    -- Lowercase only, so names that differ just by case cannot both be taken.
    ADD CONSTRAINT username_is_url_safe CHECK (username ~ '^[a-z0-9](-?[a-z0-9]){2,29}$');
