ALTER TABLE gift_order ADD COLUMN unconfirmed_cancellation_at timestamptz;

CREATE INDEX gift_order_unconfirmed_cancellation_idx ON gift_order (unconfirmed_cancellation_at, next_reconcile_at)
    WHERE unconfirmed_cancellation_at IS NOT NULL;
