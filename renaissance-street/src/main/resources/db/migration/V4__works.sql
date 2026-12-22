-- The video itself lives on the CDN; we keep only its id.
CREATE TABLE works (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    artist_id      BIGINT      NOT NULL REFERENCES artists (id),
    title          TEXT        NOT NULL,
    length_minutes INTEGER     NOT NULL CHECK (length_minutes > 0),
    cdn_video_id   TEXT        NOT NULL UNIQUE,
    context_note   TEXT        NOT NULL CHECK (btrim(context_note) <> ''),
    status         TEXT        NOT NULL DEFAULT 'draft'
                   CHECK (status IN ('draft', 'pending', 'approved', 'feedback')),
    reviewer_note  TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX works_by_artist ON works (artist_id, created_at DESC);
