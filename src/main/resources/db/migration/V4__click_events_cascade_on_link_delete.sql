-- The scheduled purge of expired short_links hard-deletes link rows. Without
-- ON DELETE CASCADE that delete violates this FK as soon as an expired link has
-- any click events, rolling back the whole purge. Analytics rows die with their
-- link — consistent with the app's hard-delete philosophy.
ALTER TABLE click_events DROP CONSTRAINT click_events_short_link_id_fkey;

ALTER TABLE click_events
    ADD CONSTRAINT click_events_short_link_id_fkey
    FOREIGN KEY (short_link_id) REFERENCES short_links(id) ON DELETE CASCADE;
