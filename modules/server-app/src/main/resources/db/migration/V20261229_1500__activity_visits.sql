-- One row per visit, worked out from activity.event. Models learn from this table.
CREATE TABLE activity.visit (
    visit_id            UUID PRIMARY KEY,
    kind                TEXT        NOT NULL,
    provider_id         UUID        NOT NULL,
    subject_id          UUID,
    category            TEXT,
    service_id          UUID,
    -- Known when the client joined or booked: what a model may use.
    known_at            TIMESTAMPTZ NOT NULL,
    started_at          TIMESTAMPTZ NOT NULL,
    local_weekday       SMALLINT    NOT NULL,
    local_minute_of_day SMALLINT    NOT NULL,
    ahead               INT,
    staff_on_duty       INT,
    party_size          INT,
    minutes_since_open  INT,
    minutes_to_close    INT,
    recent_pace_minutes REAL,
    lead_minutes        INT,
    previous_visits     INT,
    previous_no_shows   INT,
    promised_min        INT,
    promised_max        INT,
    estimator_version   TEXT,
    -- Known at the end: what a model must guess.
    outcome             TEXT,
    waited_minutes      REAL,
    service_minutes     REAL,
    ended_at            TIMESTAMPTZ,
    quality             TEXT        NOT NULL DEFAULT 'OK'
);
CREATE INDEX idx_activity_visit_provider ON activity.visit (provider_id, ended_at);
CREATE INDEX idx_activity_visit_subject ON activity.visit (subject_id, provider_id);
CREATE INDEX idx_activity_visit_known ON activity.visit (known_at);

CREATE TABLE activity.demand_hour (
    provider_id          UUID        NOT NULL,
    hour_start           TIMESTAMPTZ NOT NULL,
    open_minutes         SMALLINT    NOT NULL DEFAULT 0,
    paused_minutes       SMALLINT    NOT NULL DEFAULT 0,
    staff_on_duty        INT,
    joined               INT         NOT NULL DEFAULT 0,
    completed            INT         NOT NULL DEFAULT 0,
    left_early           INT         NOT NULL DEFAULT 0,
    no_show              INT         NOT NULL DEFAULT 0,
    booked               INT         NOT NULL DEFAULT 0,
    refused              INT         NOT NULL DEFAULT 0,
    page_views           INT         NOT NULL DEFAULT 0,
    average_wait_minutes REAL,
    longest_queue        INT,
    PRIMARY KEY (provider_id, hour_start)
);
CREATE INDEX idx_activity_demand_hour ON activity.demand_hour (hour_start);

-- Our own test businesses never reach training.
CREATE TABLE activity.test_business (
    provider_id UUID PRIMARY KEY,
    marked_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
