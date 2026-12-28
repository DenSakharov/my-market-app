-- Remove legacy test data without an authenticated owner.
DELETE FROM order_items;
DELETE FROM orders;
DELETE FROM cart_items;
DELETE FROM cart_lock;

-- User-specific shopping carts.
ALTER TABLE cart_items
    ADD COLUMN user_id BIGINT NOT NULL;

ALTER TABLE cart_items
    ADD CONSTRAINT fk_cart_items_user_id
        FOREIGN KEY (user_id) REFERENCES users(id);

ALTER TABLE cart_items
DROP CONSTRAINT uq_cart_items_item_id;

ALTER TABLE cart_items
    ADD CONSTRAINT uq_cart_items_user_item
        UNIQUE (user_id, item_id);

-- User-specific orders.
ALTER TABLE orders
    ADD COLUMN user_id BIGINT NOT NULL;

ALTER TABLE orders
    ADD CONSTRAINT fk_orders_user_id
        FOREIGN KEY (user_id) REFERENCES users(id);

CREATE INDEX idx_orders_user_id_status
    ON orders (user_id, status);

-- Replace the global cart lock with per-user locks.
ALTER TABLE cart_lock
DROP CONSTRAINT cart_lock_id_check;

ALTER TABLE cart_lock
ALTER COLUMN id TYPE BIGINT;

ALTER TABLE cart_lock
    RENAME COLUMN id TO user_id;

ALTER TABLE cart_lock
    ADD CONSTRAINT fk_cart_lock_user_id
        FOREIGN KEY (user_id) REFERENCES users(id);

INSERT INTO cart_lock (user_id)
SELECT id FROM users;