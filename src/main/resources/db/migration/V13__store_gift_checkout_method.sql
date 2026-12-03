ALTER TABLE gift_order
    ALTER COLUMN total_amount TYPE numeric(14, 2),
    ADD COLUMN payment_method varchar(20) CHECK (payment_method IN ('PIX', 'CREDIT_CARD'));
