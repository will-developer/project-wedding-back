ALTER TABLE gift_order ADD CONSTRAINT gift_order_group_id_id_uk UNIQUE (group_id, id);

CREATE TABLE gift_order_request_alias (
    group_id uuid NOT NULL,
    request_id uuid NOT NULL,
    order_id uuid NOT NULL,
    PRIMARY KEY (group_id, request_id),
    FOREIGN KEY (group_id, order_id) REFERENCES gift_order(group_id, id) ON DELETE CASCADE
);

CREATE INDEX gift_order_request_alias_order_idx ON gift_order_request_alias (order_id);
