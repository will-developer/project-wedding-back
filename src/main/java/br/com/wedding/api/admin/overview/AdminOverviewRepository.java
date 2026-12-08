package br.com.wedding.api.admin.overview;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import br.com.wedding.api.admin.overview.dto.AdminFamiliesResponse.Family;
import br.com.wedding.api.admin.overview.dto.AdminFamiliesResponse.Member;
import br.com.wedding.api.admin.overview.dto.AdminFamiliesResponse.OrderItem;
import br.com.wedding.api.admin.overview.dto.AdminOverviewReportResponse.Person;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse.Attendance;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse.AttentionOrder;
import br.com.wedding.api.admin.overview.dto.AdminPaymentReviewsResponse.Review;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse.Contributions;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse.Inventory;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse.StockItem;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class AdminOverviewRepository {

    private static final String PENDING_PAYMENT_REVIEWS = """
            from gift_order o join invite_group ig on ig.id = o.group_id
            where ig.event_id = :eventId
                and o.late_payment_detected_at is not null and o.late_payment_refunded_at is null
            """;

    private static final String FAMILIES = """
            with event_groups as (
                select id, group_name from invite_group where event_id = :eventId
            ), replies as (
                select group_id, count(*) as members,
                    count(*) filter (where is_supplier) as suppliers,
                    count(*) filter (where is_supplier and rsvp_status = 'confirmed') as confirmed_suppliers,
                    count(*) filter (where rsvp_status = 'confirmed') as confirmed,
                    count(*) filter (where rsvp_status = 'confirmed' and not is_child) as confirmed_adults,
                    count(*) filter (where rsvp_status = 'confirmed' and is_child) as confirmed_children,
                    count(*) filter (where rsvp_status = 'pending') as pending,
                    count(*) filter (where rsvp_status = 'declined') as declined,
                    count(*) filter (where rsvp_status = 'expired') as expired
                from guest join event_groups eg on eg.id = guest.group_id group by group_id
            )
            """;

    private static final String FAMILY_ROWS = FAMILIES + """
            , orders as (
                select o.group_id, count(*) filter (where o.status = 'PAID') as paid_orders,
                    count(*) filter (where o.status = 'PAID' and o.donor_guest_id is null) as paid_orders_without_donor,
                    count(*) filter (where o.status = 'AWAITING_PAYMENT') as pending_orders,
                    sum(o.total_amount) filter (where o.status = 'PAID') as paid_order_amount
                from gift_order o join event_groups eg on eg.id = o.group_id group by o.group_id
            ), items as (
                select o.group_id, sum(i.quantity) as received_units
                from gift_order_item i join gift_order o on o.id = i.order_id
                join event_groups eg on eg.id = o.group_id
                where o.status = 'PAID' group by o.group_id
            ), families as (
                select eg.id, eg.group_name as name, coalesce(r.members, 0) as members,
                    coalesce(r.suppliers, 0) as suppliers,
                    coalesce(r.confirmed, 0) as confirmed, coalesce(r.pending, 0) as pending,
                    coalesce(r.declined, 0) as declined, coalesce(r.expired, 0) as expired,
                    coalesce(o.paid_orders, 0) as paid_orders, coalesce(o.pending_orders, 0) as pending_orders,
                    coalesce(o.paid_orders_without_donor, 0) as paid_orders_without_donor,
                    coalesce(o.paid_order_amount, 0) as paid_order_amount,
                    coalesce(i.received_units, 0) as received_units
                from event_groups eg left join replies r on r.group_id = eg.id
                left join orders o on o.group_id = eg.id left join items i on i.group_id = eg.id
            )
            """;

    private static final String FAMILY_FILTERS = """
            from families
            where (:search = '' or strpos(lower(name), lower(:search)) > 0)
                and (not :supplierOnly or suppliers > 0)
                and case :gift
                    when 'RECEIVED' then paid_orders > 0
                    when 'PENDING' then paid_orders = 0 and pending_orders > 0
                    when 'NONE' then paid_orders = 0 and pending_orders = 0
                    when 'WITHOUT_CONFIRMED' then paid_orders = 0
                    else true end
                and case :rsvp
                    when 'CONFIRMED' then confirmed > 0
                    when 'PENDING' then pending > 0
                    when 'DECLINED' then declined > 0
                    when 'EXPIRED' then expired > 0
                    else true end
            """;

    private static final String STOCK = """
            with reservations as (
                select i.gift_id, sum(i.quantity) as reserved
                from gift_order_item i join gift_order o on o.id = i.order_id
                join invite_group ig on ig.id = o.group_id
                where ig.event_id = :eventId and o.status = 'AWAITING_PAYMENT'
                group by i.gift_id
            )
            """;

    private final JdbcClient jdbc;

    Attendance attendance(UUID eventId) {
        return jdbc.sql(FAMILIES + """
                select coalesce(sum(r.members), 0) as invited, coalesce(sum(r.confirmed), 0) as confirmed,
                    coalesce(sum(r.confirmed_adults), 0) as confirmed_adults,
                    coalesce(sum(r.confirmed_children), 0) as confirmed_children,
                    coalesce(sum(r.suppliers), 0) as suppliers,
                    coalesce(sum(r.confirmed_suppliers), 0) as confirmed_suppliers,
                    coalesce(sum(r.pending), 0) as pending, coalesce(sum(r.declined), 0) as declined,
                    coalesce(sum(r.expired), 0) as expired, count(*) as families,
                    count(*) filter (where r.pending > 0) as families_awaiting_reply,
                    count(*) filter (where r.pending > 0 and r.confirmed + r.declined > 0) as partial_replies
                from event_groups eg left join replies r on r.group_id = eg.id
                """).param("eventId", eventId).query(Attendance.class).single();
    }

    Contributions contributions(UUID eventId, OffsetDateTime now) {
        return jdbc.sql("""
                select count(distinct o.group_id) filter (where o.status = 'PAID') as families_with_gift,
                    count(distinct o.group_id) filter (where o.status = 'AWAITING_PAYMENT'
                        and not exists (select 1 from gift_order paid
                            where paid.group_id = o.group_id and paid.status = 'PAID')) as families_with_pending_order,
                    count(*) filter (where o.status = 'PAID') as paid_orders,
                    count(distinct o.donor_guest_id) filter (where o.status = 'PAID') as identified_donors,
                    count(*) filter (where o.status = 'PAID' and o.donor_guest_id is null) as paid_orders_without_donor,
                    count(*) filter (where o.status = 'AWAITING_PAYMENT') as pending_orders,
                    count(*) filter (where o.status = 'AWAITING_PAYMENT' and o.expires_at <= :now) as expired_reservations,
                    count(*) filter (where o.status = 'CANCELED') as canceled_orders,
                    count(*) filter (where o.status = 'REFUNDED') as refunded_orders,
                    count(*) filter (where o.status = 'PAID' and o.payment_method = 'PIX') as pix_orders,
                    count(*) filter (where o.status = 'PAID' and o.payment_method = 'CREDIT_CARD') as card_orders,
                    coalesce(sum(o.total_amount) filter (where o.status = 'PAID'), 0) as paid_order_amount,
                    count(*) filter (where o.status = 'PAID' and o.payment_adjustment = 'PARTIAL_REFUND') as partial_refund_orders,
                    coalesce(sum(o.partial_refund_amount) filter (where o.status = 'PAID'
                        and o.payment_adjustment = 'PARTIAL_REFUND'), 0) as known_partial_refund_amount,
                    count(*) filter (where o.status <> 'REFUNDED'
                        and o.payment_adjustment in ('CHARGEBACK_REVIEW', 'CHARGEBACK_SETTLED', 'CHARGEBACK_REIMBURSED'))
                        as chargeback_orders
                from gift_order o join invite_group ig on ig.id = o.group_id where ig.event_id = :eventId
                """).param("eventId", eventId).param("now", now).query(Contributions.class).single();
    }

    Inventory inventory(UUID eventId) {
        return jdbc.sql(STOCK + """
                select count(*) filter (where g.active) as active_gifts,
                    coalesce(sum(g.available_quantity) filter (where g.active), 0) as available_units,
                    coalesce(sum(r.reserved), 0) as reserved_units,
                    count(*) filter (where g.active and g.available_quantity = 0) as sold_out_gifts
                from gift g left join reservations r on r.gift_id = g.id where g.event_id = :eventId
                """).param("eventId", eventId).query(Inventory.class).single();
    }

    List<StockItem> lowStock(UUID eventId) {
        return jdbc.sql(STOCK + """
                select g.id, g.name, g.available_quantity as available, coalesce(r.reserved, 0) as reserved
                from gift g left join reservations r on r.gift_id = g.id
                where g.event_id = :eventId and g.active and g.available_quantity <= 1
                order by g.available_quantity, r.reserved desc nulls last, g.name, g.id limit 5
                """).param("eventId", eventId).query(StockItem.class).list();
    }

    List<Review> paymentReviews(UUID eventId, int size, long offset) {
        return jdbc.sql("""
                select o.id as order_id, ig.id as family_id, ig.group_name as family_name,
                    (select p.gateway_order_id from payment p
                     where p.order_id = o.id and p.gateway_order_id is not null
                     order by p.created_at desc, p.id desc limit 1) as gateway_order_id,
                    o.total_amount as order_amount, o.late_payment_detected_at as detected_at, o.payment_adjustment
                """ + PENDING_PAYMENT_REVIEWS + """
                order by o.late_payment_detected_at, o.id limit :size offset :offset
                """).param("eventId", eventId).param("size", size).param("offset", offset).query(Review.class).list();
    }

    long countPaymentReviews(UUID eventId) {
        return jdbc.sql("select count(*) " + PENDING_PAYMENT_REVIEWS)
                .param("eventId", eventId).query(Long.class).single();
    }

    List<AttentionOrder> attention(UUID eventId, OffsetDateTime now) {
        return jdbc.sql("""
                select o.id, o.group_id as family_id, ig.group_name as family_name,
                    case when o.late_payment_detected_at is not null and o.late_payment_refunded_at is null
                        then 'LATE_PAYMENT'
                        when o.status = 'REFUNDED' then o.status
                        else coalesce(o.payment_adjustment, o.status) end as status,
                    o.total_amount as amount, o.created_at,
                    (o.status = 'AWAITING_PAYMENT' and o.expires_at <= :now) as reservation_expired
                from gift_order o join invite_group ig on ig.id = o.group_id
                where ig.event_id = :eventId and (o.status in ('AWAITING_PAYMENT', 'REFUNDED')
                    or o.payment_adjustment is not null
                    or (o.late_payment_detected_at is not null and o.late_payment_refunded_at is null))
                order by (o.late_payment_detected_at is not null and o.late_payment_refunded_at is null) desc,
                    reservation_expired desc, o.created_at desc, o.id limit 6
                """).param("eventId", eventId).param("now", now).query(AttentionOrder.class).list();
    }

    List<Family> families(UUID eventId, String search, String gift, String rsvp, boolean supplierOnly, int size, long offset) {
        return filteredFamilies("select * " + FAMILY_FILTERS + " order by lower(name), id limit :size offset :offset",
                eventId, search, gift, rsvp, supplierOnly).param("size", size).param("offset", offset).query(Family.class).list();
    }

    long countFamilies(UUID eventId, String search, String gift, String rsvp, boolean supplierOnly) {
        return filteredFamilies("select count(*) " + FAMILY_FILTERS, eventId, search, gift, rsvp, supplierOnly)
                .query(Long.class).single();
    }

    List<Family> reportFamilies(UUID eventId, String search, String gift, String rsvp, boolean supplierOnly) {
        return filteredFamilies("select * " + FAMILY_FILTERS + " order by lower(name), id",
                eventId, search, gift, rsvp, supplierOnly).query(Family.class).list();
    }

    List<Person> reportPeople(UUID eventId, String search, String gift, String rsvp, boolean supplierOnly) {
        return filteredFamilies(", selected as (select id, name " + FAMILY_FILTERS + """
                ), gifts_by_person as (
                    select o.group_id, o.donor_guest_id, count(*) as paid_orders
                    from gift_order o join selected s on s.id = o.group_id
                    where o.status = 'PAID' and o.donor_guest_id is not null
                    group by o.group_id, o.donor_guest_id
                )
                select g.group_id as family_id, g.name, g.rsvp_status::text as rsvp_status,
                    g.is_child as child, g.is_supplier as supplier, coalesce(p.paid_orders, 0) as paid_orders
                from selected s join guest g on g.group_id = s.id
                left join gifts_by_person p on p.group_id = s.id and p.donor_guest_id = g.id
                order by lower(s.name), s.id, lower(g.name), g.id
                """, eventId, search, gift, rsvp, supplierOnly).query(Person.class).list();
    }

    private JdbcClient.StatementSpec filteredFamilies(String query, UUID eventId, String search, String gift, String rsvp,
            boolean supplierOnly) {
        return jdbc.sql(FAMILY_ROWS + query).param("eventId", eventId)
                .param("search", search).param("gift", gift).param("rsvp", rsvp).param("supplierOnly", supplierOnly);
    }

    List<Member> members(UUID groupId) {
        return jdbc.sql("""
                select id, name, rsvp_status::text as rsvp_status, is_child as child, is_supplier as supplier
                from guest where group_id = :groupId order by lower(name), id
                """).param("groupId", groupId).query(Member.class).list();
    }

    List<OrderItem> orders(UUID groupId, int limit) {
        return jdbc.sql("""
                select o.id, i.id as item_id, i.gift_name, i.quantity,
                    case when o.late_payment_refunded_at is not null or o.status = 'REFUNDED' then 'REFUNDED'
                        when o.late_payment_detected_at is not null then 'LATE_PAYMENT'
                        else coalesce(o.payment_adjustment, o.status) end as status,
                    o.payment_method as method,
                    o.total_amount as amount, o.created_at, p.gateway_order_id, donor.name as donor_name,
                    case when o.status = 'PAID' then o.partial_refund_amount end as partial_refund_amount
                from gift_order o join gift_order_item i on i.order_id = o.id
                left join guest donor on donor.id = o.donor_guest_id and donor.group_id = o.group_id
                left join lateral (
                    select gateway_order_id from payment where order_id = o.id
                    order by created_at desc, id desc limit 1
                ) p on true
                where o.group_id = :groupId
                order by o.created_at desc, o.id, i.id limit :limit
                """).param("groupId", groupId).param("limit", limit).query(OrderItem.class).list();
    }
}
