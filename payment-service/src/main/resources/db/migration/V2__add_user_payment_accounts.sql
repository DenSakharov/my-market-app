DELETE FROM payment.payments;
DELETE FROM payment.balance;

ALTER TABLE payment.balance
DROP CONSTRAINT balance_id_check;

ALTER TABLE payment.balance
ALTER COLUMN id TYPE BIGINT;

ALTER TABLE payment.balance
    RENAME COLUMN id TO user_id;

ALTER TABLE payment.payments
    ADD COLUMN user_id BIGINT NOT NULL;

ALTER TABLE payment.payments
    ADD CONSTRAINT fk_payments_user_balance
        FOREIGN KEY (user_id)
            REFERENCES payment.balance(user_id);

CREATE INDEX idx_payments_user_id
    ON payment.payments(user_id);