ALTER TABLE payment DROP CONSTRAINT payment_check;
ALTER TABLE payment ADD CONSTRAINT payment_checkout_requires_gateway_order
    CHECK (checkout_url IS NULL OR gateway_order_id IS NOT NULL);

CREATE TABLE mercado_pago_notification (
    gateway_order_id varchar(80) NOT NULL,
    request_id varchar(128) NOT NULL,
    received_at timestamptz NOT NULL,
    next_attempt_at timestamptz NOT NULL,
    processed_at timestamptz,
    attempts integer NOT NULL,
    PRIMARY KEY (gateway_order_id, request_id)
);

CREATE INDEX mercado_pago_notification_due_idx
    ON mercado_pago_notification (next_attempt_at, received_at) WHERE processed_at IS NULL;
CREATE INDEX gift_order_open_group_idx ON gift_order (group_id) WHERE status = 'AWAITING_PAYMENT';
