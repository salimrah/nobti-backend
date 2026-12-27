-- Purged accounts keep an empty users row, because payments, bookings and ratings point to it.
ALTER TABLE users ADD COLUMN purged_at TIMESTAMPTZ;

-- Both columns are NOT NULL, so ON DELETE SET NULL could only fail. Refuse the delete instead.
ALTER TABLE provider
    DROP CONSTRAINT fk_provider_user,
    ADD CONSTRAINT fk_provider_user FOREIGN KEY (user_id) REFERENCES users(id);
ALTER TABLE provider_rating
    DROP CONSTRAINT fk_provider_rating_customer,
    ADD CONSTRAINT fk_provider_rating_customer FOREIGN KEY (customer_id) REFERENCES users(id);
