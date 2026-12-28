CREATE TABLE payment.balance (
                                 id INTEGER PRIMARY KEY CHECK (id = 1),
                                 amount NUMERIC NOT NULL CHECK (amount >= 0)
);

INSERT INTO payment.balance (id, amount)
VALUES (1, ${initialBalance});

CREATE TABLE payment.payments (
                                  purchase_id UUID PRIMARY KEY,
                                  amount NUMERIC NOT NULL CHECK (amount > 0),
                                  success BOOLEAN NOT NULL,
                                  balance_after NUMERIC NOT NULL CHECK (balance_after >= 0),
                                  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);