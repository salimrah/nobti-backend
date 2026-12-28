-- Work that follows from a change. The row is written together with the change and deleted when the work is
-- done, so a crash in between loses nothing. A row without next_attempt_at has failed for good.
CREATE TABLE event_task (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    handler         VARCHAR(80)  NOT NULL,
    type            VARCHAR(120) NOT NULL,
    payload         TEXT         NOT NULL,
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ  DEFAULT now(),
    last_error      VARCHAR(500),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_event_task_due ON event_task (next_attempt_at) WHERE next_attempt_at IS NOT NULL;
