-- When nobody said for three days whether the client came. Only for statistics.
ALTER TABLE appointment ADD COLUMN outcome_unknown_at TIMESTAMPTZ;
CREATE INDEX idx_appointment_unanswered ON appointment (end_time) WHERE status = 'CONFIRMED';
