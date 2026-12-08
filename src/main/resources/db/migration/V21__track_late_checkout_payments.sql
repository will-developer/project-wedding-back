ALTER TABLE gift_order
    ADD COLUMN late_payment_detected_at timestamptz,
    ADD COLUMN late_payment_refunded_at timestamptz,
    ADD CONSTRAINT gift_order_late_payment_refund_check CHECK (
        late_payment_refunded_at IS NULL OR late_payment_detected_at IS NOT NULL
    );

CREATE INDEX gift_order_late_payment_pending_idx ON gift_order (group_id)
    WHERE late_payment_detected_at IS NOT NULL AND late_payment_refunded_at IS NULL;
