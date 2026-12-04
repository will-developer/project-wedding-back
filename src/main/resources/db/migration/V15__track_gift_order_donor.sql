alter table gift_order add column donor_guest_id uuid references guest (id) on delete set null;

create index gift_order_donor_guest_idx on gift_order (donor_guest_id) where donor_guest_id is not null;
