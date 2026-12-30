-- The answers of the nightly checks.
CREATE TABLE activity.quality_check (
    day        DATE             NOT NULL,
    name       TEXT             NOT NULL,
    -- Null when there was too little to say anything.
    value      DOUBLE PRECISION,
    failed     BOOLEAN          NOT NULL,
    checked_at TIMESTAMPTZ      NOT NULL DEFAULT now(),
    PRIMARY KEY (day, name)
);
