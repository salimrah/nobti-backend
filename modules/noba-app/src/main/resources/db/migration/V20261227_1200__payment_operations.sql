-- One row per money movement asked of the payment provider. The row id is the idempotency key.
CREATE TABLE payment_operation (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    type             VARCHAR(20)   NOT NULL,
    status           VARCHAR(20)   NOT NULL,
    transaction_id   UUID          NOT NULL REFERENCES payment_transaction(id),
    payout_id        UUID          REFERENCES payout(id),
    depends_on       UUID          REFERENCES payment_operation(id),
    amount           NUMERIC(10,2) NOT NULL CHECK (amount > 0),
    currency         VARCHAR(3)    NOT NULL,
    source_ref       VARCHAR(100)  NOT NULL,
    destination_ref  VARCHAR(100),
    reason           VARCHAR(500),
    result_ref       VARCHAR(100),
    last_error       VARCHAR(500),
    attempts         INT           NOT NULL DEFAULT 0,
    first_attempt_at TIMESTAMPTZ,
    claimed_until    TIMESTAMPTZ,
    created_at       TIMESTAMPTZ   NOT NULL,
    completed_at     TIMESTAMPTZ
);
CREATE INDEX idx_payment_operation_transaction ON payment_operation(transaction_id);
-- At most one unfinished movement of each kind per payment.
CREATE UNIQUE INDEX uq_payment_operation_pending ON payment_operation(transaction_id, type) WHERE status = 'PENDING';

ALTER TABLE payout ADD COLUMN transaction_id UUID REFERENCES payment_transaction(id);
UPDATE payout p SET transaction_id = t.id
    FROM payment_transaction t WHERE t.stripe_charge_id = p.source_charge_id;
