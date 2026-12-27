ALTER TABLE gift_card ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'MAD';
UPDATE gift_card g SET currency = upper(t.currency)
    FROM payment_transaction t WHERE t.id = g.payment_transaction_id;

ALTER TABLE payment_transaction ALTER COLUMN currency SET DEFAULT 'MAD';
ALTER TABLE payout ALTER COLUMN currency SET DEFAULT 'MAD';
