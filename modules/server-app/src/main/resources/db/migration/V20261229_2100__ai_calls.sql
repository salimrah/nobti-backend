-- Every question to a language model. Never the question or the answer.
CREATE TABLE activity.ai_call (
    id             UUID PRIMARY KEY,
    feature        TEXT           NOT NULL,
    model          TEXT           NOT NULL,
    prompt_version TEXT           NOT NULL,
    provider_id    UUID,
    input_tokens   INT,
    output_tokens  INT,
    -- What was reserved, until the real cost is known.
    cost_usd       NUMERIC(10, 6) NOT NULL,
    duration_ms    INT,
    -- Null while it is running. OK, REFUSED, INVALID, TIMEOUT.
    result         TEXT,
    -- ACCEPTED, EDITED, REJECTED. Null when the owner did nothing with it.
    user_action    TEXT,
    edit_share     REAL,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_activity_ai_call_month ON activity.ai_call (created_at, provider_id);
