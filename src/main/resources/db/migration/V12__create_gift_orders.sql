CREATE TABLE gift_order (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL REFERENCES invite_group(id),
    request_id uuid NOT NULL,
    total_amount numeric(10, 2) NOT NULL CHECK (total_amount > 0),
    status varchar(32) NOT NULL CHECK (status IN ('AWAITING_PAYMENT')),
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT gift_order_group_request_unique UNIQUE (group_id, request_id),
    CHECK (expires_at > created_at)
);

CREATE TABLE gift_order_item (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES gift_order(id),
    gift_id uuid NOT NULL,
    gift_name varchar(160) NOT NULL,
    quantity integer NOT NULL CHECK (quantity > 0),
    unit_price numeric(10, 2) NOT NULL CHECK (unit_price > 0),
    CONSTRAINT gift_order_item_gift_fk FOREIGN KEY (gift_id) REFERENCES gift(id),
    UNIQUE (order_id, gift_id)
);

CREATE TABLE payment (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES gift_order(id),
    gateway varchar(40) NOT NULL CHECK (gateway IN ('MERCADO_PAGO')),
    gateway_order_id varchar(80) UNIQUE,
    checkout_url text,
    created_at timestamptz NOT NULL,
    CHECK ((gateway_order_id IS NULL) = (checkout_url IS NULL))
);

CREATE INDEX gift_order_status_expires_idx ON gift_order (status, expires_at);
CREATE INDEX gift_order_item_gift_idx ON gift_order_item (gift_id);
CREATE INDEX payment_order_idx ON payment (order_id);
