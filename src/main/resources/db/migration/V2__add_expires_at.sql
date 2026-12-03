-- Optional per-link expiration. NULL means "never expires", so every existing row
-- keeps its current behavior and no data backfill is required.
ALTER TABLE short_links
    ADD COLUMN expires_at TIMESTAMPTZ NULL;
