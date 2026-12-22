CREATE TABLE reviews (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    work_id     BIGINT      NOT NULL REFERENCES works (id),
    reviewer_id BIGINT      NOT NULL REFERENCES users (id),
    action      TEXT        NOT NULL CHECK (action IN ('approve', 'feedback')),
    note        TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT feedback_says_something CHECK (action <> 'feedback' OR btrim(coalesce(note, '')) <> '')
);
CREATE INDEX reviews_of_work ON reviews (work_id, id);

CREATE TABLE admin_audit (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id   BIGINT      NOT NULL REFERENCES users (id),
    action     TEXT        NOT NULL,
    target     TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Append-only: the database itself refuses to change or remove entries.
CREATE FUNCTION refuse_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'admin_audit is append-only';
END $$;
CREATE TRIGGER admin_audit_is_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON admin_audit
    FOR EACH STATEMENT EXECUTE FUNCTION refuse_audit_change();
