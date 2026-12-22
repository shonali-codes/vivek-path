-- Admins are appointed directly in the database; the app has no way to make one.
ALTER TABLE users ADD COLUMN is_admin BOOLEAN NOT NULL DEFAULT false;

-- When a reviewer confirmed the YouTube handle is really this artist's. Cleared when it changes.
ALTER TABLE artists ADD COLUMN youtube_handle_checked_at TIMESTAMPTZ;

CREATE TABLE policy_versions (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    version        TEXT        NOT NULL UNIQUE,
    effective_from TIMESTAMPTZ NOT NULL
);
-- Placeholder until the content policy is signed off (SPEC §18). Add the final one in a new migration.
INSERT INTO policy_versions (version, effective_from) VALUES ('draft-1', now());

-- Fixed at approval, so a later policy never reaches back to an approved work.
ALTER TABLE works
    ADD COLUMN policy_version TEXT REFERENCES policy_versions (version),
    ADD COLUMN approved_at    TIMESTAMPTZ,
    ADD CONSTRAINT approval_is_recorded
        CHECK (status <> 'approved' OR (policy_version IS NOT NULL AND approved_at IS NOT NULL));

CREATE INDEX works_awaiting_review ON works (created_at, id) WHERE status = 'pending';
