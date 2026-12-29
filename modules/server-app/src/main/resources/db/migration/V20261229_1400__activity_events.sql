-- What happened, for statistics and training. Never names, contacts, texts or exact positions.
CREATE SCHEMA IF NOT EXISTS activity;

-- One table per month. Rows are never changed.
CREATE TABLE activity.event (
    id             BIGINT GENERATED ALWAYS AS IDENTITY,
    event_id       UUID        NOT NULL,
    name           TEXT        NOT NULL,
    schema_version SMALLINT    NOT NULL DEFAULT 1,
    occurred_at    TIMESTAMPTZ NOT NULL,
    recorded_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    source         TEXT        NOT NULL,
    provider_id    UUID,
    subject_id     UUID,
    session_id     UUID,
    visit_id       UUID,
    props          JSONB       NOT NULL DEFAULT '{}',
    UNIQUE (event_id, occurred_at)
) PARTITION BY RANGE (occurred_at);
CREATE INDEX idx_activity_event_provider ON activity.event (provider_id, occurred_at);
CREATE INDEX idx_activity_event_name ON activity.event (name, occurred_at);
CREATE INDEX idx_activity_event_visit ON activity.event (visit_id);
CREATE INDEX idx_activity_event_subject ON activity.event (subject_id);

CREATE TABLE activity.event_default PARTITION OF activity.event DEFAULT;

-- The tables of this month and of the given number of months after it. Months begin in UTC.
CREATE FUNCTION activity.make_partitions(months_ahead INT) RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE
    month TIMESTAMP;
BEGIN
    FOR i IN 0..months_ahead LOOP
        month := date_trunc('month', now() AT TIME ZONE 'UTC') + make_interval(months => i);
        EXECUTE format('CREATE TABLE IF NOT EXISTS activity.%I PARTITION OF activity.event FOR VALUES FROM (%L) TO (%L)',
                'event_' || to_char(month, 'YYYY_MM'), month::text || '+00', (month + interval '1 month')::text || '+00');
    END LOOP;
END $$;
SELECT activity.make_partitions(3);

-- The only link between a person and their events. Without the row, the events belong to nobody.
CREATE TABLE activity.subject (
    user_id    UUID PRIMARY KEY,
    subject_id UUID        NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
