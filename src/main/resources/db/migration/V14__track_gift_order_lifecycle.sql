ALTER TABLE gift_order DROP CONSTRAINT gift_order_status_check;
ALTER TABLE gift_order ADD CONSTRAINT gift_order_status_check
    CHECK (status IN ('AWAITING_PAYMENT', 'PAID', 'CANCELED', 'REFUNDED'));
ALTER TABLE gift_order ADD COLUMN next_reconcile_at timestamptz;
