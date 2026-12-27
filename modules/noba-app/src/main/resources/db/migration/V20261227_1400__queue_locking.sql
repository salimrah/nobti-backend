ALTER TABLE queue_member DROP CONSTRAINT IF EXISTS uq_queue_member_position;

-- One queue per provider. Two first joins at the same time could create two; keep the latest, and
-- move the members of the others to it. Their unfinished visits end, because no one could see them.
CREATE TEMPORARY TABLE duplicate_queue ON COMMIT DROP AS
    SELECT id, keep_id FROM (
        SELECT id, first_value(id) OVER (PARTITION BY provider_id ORDER BY updated_at DESC, id) AS keep_id FROM queue
    ) ranked WHERE id <> keep_id;
UPDATE queue_member m SET queue_id = d.keep_id,
        status = CASE WHEN m.status IN ('WAITING', 'NOTIFIED', 'ACTIVE') THEN 'CANCELLED' ELSE m.status END
    FROM duplicate_queue d WHERE m.queue_id = d.id;
DELETE FROM queue WHERE id IN (SELECT id FROM duplicate_queue);
DROP INDEX IF EXISTS idx_queue_provider;
CREATE UNIQUE INDEX uq_queue_provider ON queue(provider_id);

-- Only unfinished members have a place in the line. Finished ones are no longer loaded or renumbered.
-- Checked at commit, because renumbering repeats positions for a moment.
ALTER TABLE queue_member ADD CONSTRAINT uq_queue_member_active_position
    EXCLUDE USING btree (queue_id WITH =, position WITH =) WHERE (status IN ('WAITING', 'NOTIFIED', 'ACTIVE'))
    DEFERRABLE INITIALLY DEFERRED;
CREATE INDEX idx_queue_member_queue_created ON queue_member(queue_id, created_at);
