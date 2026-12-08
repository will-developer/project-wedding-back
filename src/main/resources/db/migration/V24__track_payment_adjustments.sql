ALTER TABLE gift_order
    ADD COLUMN payment_adjustment varchar(32) CHECK (payment_adjustment IN (
        'PARTIAL_REFUND', 'CHARGEBACK_REVIEW', 'CHARGEBACK_SETTLED', 'CHARGEBACK_REIMBURSED'
    )),
    ADD COLUMN partial_refund_amount numeric(14, 2) CHECK (
        partial_refund_amount > 0 AND partial_refund_amount < total_amount
    );
