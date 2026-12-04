-- Deleted accounts are kept (hands, pots and chip history point at them) but anonymised: the
-- username and email are replaced, the password can't match, the chips are zeroed, and
-- deleted_at is set. Tokens issued before the deletion are refused (SecurityConfig).
ALTER TABLE users ADD COLUMN deleted_at TIMESTAMPTZ;
