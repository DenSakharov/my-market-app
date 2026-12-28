ALTER TABLE items
    ADD CONSTRAINT chk_items_price_positive
        CHECK (price > 0)
    NOT VALID;

DO $$
BEGIN
ALTER TABLE items
    VALIDATE CONSTRAINT chk_items_price_positive;
EXCEPTION
    WHEN check_violation THEN
        RAISE WARNING
            'Historical items contain non-positive prices. Constraint remains NOT VALID.';
END;
$$;