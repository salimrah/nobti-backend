-- Which files are written. Without a time, the file must be written (again).
CREATE TABLE activity.archive (
    kind       TEXT NOT NULL,
    -- The day of the events, or the first day of the month for the other kinds.
    day        DATE NOT NULL,
    written_at TIMESTAMPTZ,
    PRIMARY KEY (kind, day)
);

-- The world outside, because it explains a large part of demand.
CREATE TABLE activity.weather_hour (
    -- A square of about 5 km, such as "33.60,-7.60".
    area        TEXT        NOT NULL,
    hour_start  TIMESTAMPTZ NOT NULL,
    temperature REAL,
    rain_mm     REAL,
    PRIMARY KEY (area, hour_start)
);

CREATE TABLE activity.calendar_day (
    day            DATE    NOT NULL,
    country        CHAR(2) NOT NULL,
    public_holiday TEXT,
    ramadan        BOOLEAN NOT NULL DEFAULT FALSE,
    -- Null when it is not known yet.
    school_holiday BOOLEAN,
    -- Days that depend on the moon are only expected until the ministry announces them.
    confirmed      BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (day, country)
);

-- School holidays: decision 047.26 of the ministry of education, for 2026-2027.
INSERT INTO activity.calendar_day (day, country, school_holiday)
SELECT d::date, 'MA', CASE WHEN d > '2027-06-30' THEN NULL ELSE
    d BETWEEN '2026-12-06' AND '2026-12-13' OR d BETWEEN '2027-01-24' AND '2027-01-31'
    OR d BETWEEN '2027-03-21' AND '2027-03-28' OR d BETWEEN '2027-05-09' AND '2027-05-16' END
FROM generate_series(timestamp '2026-12-01', timestamp '2027-12-31', interval '1 day') d;

UPDATE activity.calendar_day c SET public_holiday = h.name, confirmed = h.confirmed
FROM (VALUES
    (date '2027-01-01', 'NEW_YEAR', TRUE),
    (date '2027-01-11', 'INDEPENDENCE_MANIFESTO', TRUE),
    (date '2027-01-14', 'AMAZIGH_NEW_YEAR', TRUE),
    (date '2027-05-01', 'LABOUR_DAY', TRUE),
    (date '2027-07-30', 'THRONE_DAY', TRUE),
    (date '2027-08-14', 'OUED_ED_DAHAB', TRUE),
    (date '2027-08-20', 'REVOLUTION_DAY', TRUE),
    (date '2027-08-21', 'YOUTH_DAY', TRUE),
    -- The sources do not agree whether shops and offices have this day off.
    (date '2027-10-31', 'UNITY_DAY', FALSE),
    (date '2027-11-06', 'GREEN_MARCH', TRUE),
    (date '2027-11-18', 'INDEPENDENCE_DAY', TRUE),
    (date '2027-03-10', 'EID_AL_FITR', FALSE),
    (date '2027-03-11', 'EID_AL_FITR', FALSE),
    (date '2027-05-17', 'EID_AL_ADHA', FALSE),
    (date '2027-05-18', 'EID_AL_ADHA', FALSE),
    (date '2027-06-06', 'ISLAMIC_NEW_YEAR', FALSE),
    (date '2027-08-15', 'MAWLID', FALSE),
    (date '2027-08-16', 'MAWLID', FALSE)
) h (day, name, confirmed) WHERE c.day = h.day;

UPDATE activity.calendar_day SET ramadan = TRUE, confirmed = FALSE WHERE day BETWEEN '2027-02-08' AND '2027-03-09';
