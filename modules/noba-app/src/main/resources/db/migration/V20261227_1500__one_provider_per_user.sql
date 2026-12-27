-- One provider profile per user. Parallel requests could create several; keep the active one, else the
-- oldest. The others are deleted only if they hold nothing but setup data. If one has bookings, ratings,
-- a queue or anything else, this stops with an error, because someone has to decide what to keep.
CREATE TEMPORARY TABLE duplicate_provider ON COMMIT DROP AS
    SELECT id FROM (
        SELECT id, row_number() OVER (PARTITION BY user_id ORDER BY (status = 'ACTIVE') DESC, created_at, id) AS rank
        FROM provider
    ) ranked WHERE rank > 1;

DO $$
DECLARE
    t RECORD;
    used BIGINT;
BEGIN
    FOR t IN
        SELECT c.table_name FROM information_schema.columns c
            JOIN information_schema.tables b ON b.table_schema = c.table_schema AND b.table_name = c.table_name
        WHERE c.table_schema = current_schema() AND c.column_name = 'provider_id' AND b.table_type = 'BASE TABLE'
    LOOP
        IF t.table_name IN ('business_hours', 'provider_settings', 'provider_subscription', 'queue_analytics_snapshot') THEN
            EXECUTE format('DELETE FROM %I WHERE provider_id IN (SELECT id FROM duplicate_provider)', t.table_name);
        ELSE
            EXECUTE format('SELECT count(*) FROM %I WHERE provider_id IN (SELECT id FROM duplicate_provider)', t.table_name)
                INTO used;
            IF used > 0 THEN
                RAISE EXCEPTION 'Duplicate provider profiles still have % row(s) in %; merge them by hand first', used, t.table_name;
            END IF;
        END IF;
    END LOOP;
END $$;

DELETE FROM provider_search_view WHERE id IN (SELECT id FROM duplicate_provider);
DELETE FROM provider WHERE id IN (SELECT id FROM duplicate_provider);
CREATE UNIQUE INDEX uq_provider_user ON provider(user_id);

-- As long as the names they copy; a longer one made the history row fail.
ALTER TABLE user_service_history
    ALTER COLUMN provider_name TYPE VARCHAR(255),
    ALTER COLUMN service_name TYPE VARCHAR(255);
