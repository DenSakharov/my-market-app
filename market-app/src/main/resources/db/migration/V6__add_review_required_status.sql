ALTER TABLE orders
DROP CONSTRAINT chk_orders_status;

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_status
        CHECK (status IN (
                          'PENDING',
                          'COMPLETED',
                          'FAILED',
                          'REVIEW_REQUIRED'
            ));