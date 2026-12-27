ALTER TABLE orders
    ADD COLUMN purchase_id UUID UNIQUE;

ALTER TABLE orders
    ADD COLUMN status VARCHAR(20)
        NOT NULL DEFAULT 'COMPLETED';

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_status
        CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED'));