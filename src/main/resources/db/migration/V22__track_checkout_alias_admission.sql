ALTER TABLE gift_order_request_alias ADD COLUMN created_at timestamptz;

UPDATE gift_order_request_alias alias
SET created_at = orders.created_at
FROM gift_order orders
WHERE orders.id = alias.order_id;

CREATE INDEX gift_order_request_alias_group_created_idx ON gift_order_request_alias (group_id, created_at);
