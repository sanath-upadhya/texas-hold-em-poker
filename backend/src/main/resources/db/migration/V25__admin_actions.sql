-- What admins changed, for the admin console's activity log: one row per role change or chip
-- adjustment (lock, unlock and delete come later). admin_id is NULL for scripts/set-role.sh.
-- Rows are only ever added: a trigger refuses updates and deletes. Accounts are never deleted
-- (only anonymised), so both user references stay valid.
CREATE TABLE admin_actions (
    id          BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_id    UUID          REFERENCES users (id),
    target_id   UUID          NOT NULL REFERENCES users (id),
    action      VARCHAR(24)   NOT NULL CHECK (action IN ('ROLE_CHANGE', 'CHIP_ADJUSTMENT')),
    from_role   VARCHAR(16),
    to_role     VARCHAR(16),
    amount      BIGINT,
    reason      VARCHAR(200),
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE INDEX ix_admin_actions_target ON admin_actions (target_id, id DESC);

CREATE FUNCTION admin_actions_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'admin_actions rows can''t be changed or deleted';
END
$$;

CREATE TRIGGER admin_actions_append_only BEFORE UPDATE OR DELETE ON admin_actions
    FOR EACH ROW EXECUTE FUNCTION admin_actions_append_only();

-- Why the balance changed, for admin adjustments (the reason the admin gave).
ALTER TABLE chip_transactions ADD COLUMN note VARCHAR(200);
