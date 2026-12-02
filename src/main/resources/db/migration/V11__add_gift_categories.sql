CREATE TABLE gift_category (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL REFERENCES event(id),
    name varchar(80) NOT NULL CHECK (length(btrim(name)) > 0),
    display_order integer NOT NULL CHECK (display_order >= 0),
    UNIQUE (id, event_id)
);

CREATE UNIQUE INDEX gift_category_event_name_unique
    ON gift_category (event_id, lower(btrim(name)));

ALTER TABLE gift ADD COLUMN category_id uuid;

-- Preserve gifts already registered in other environments.
INSERT INTO gift_category (id, event_id, name, display_order)
SELECT gen_random_uuid(), event_id, 'Outros', 0
FROM gift GROUP BY event_id;

UPDATE gift g SET category_id = c.id
FROM gift_category c WHERE c.event_id = g.event_id;

ALTER TABLE gift ALTER COLUMN category_id SET NOT NULL;
ALTER TABLE gift ADD CONSTRAINT gift_category_event_fk
    FOREIGN KEY (category_id, event_id) REFERENCES gift_category (id, event_id);

CREATE INDEX gift_category_event_idx ON gift (category_id, event_id);
