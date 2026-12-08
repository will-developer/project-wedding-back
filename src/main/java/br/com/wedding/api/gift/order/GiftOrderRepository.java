package br.com.wedding.api.gift.order;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface GiftOrderRepository extends JpaRepository<GiftOrder, UUID> {

    @Query(value = """
            select o.* from gift_order o
            where o.group_id = :groupId and (o.request_id = :requestId or o.id = (
                select a.order_id from gift_order_request_alias a
                where a.group_id = :groupId and a.request_id = :requestId
            ))
            """, nativeQuery = true)
    Optional<GiftOrder> findByGroupIdAndRequestId(UUID groupId, UUID requestId);

    @Modifying
    @Query(value = """
            insert into gift_order_request_alias (group_id, request_id, order_id)
            values (:groupId, :requestId, :orderId)
            """, nativeQuery = true)
    void bindResumedRequest(UUID groupId, UUID requestId, UUID orderId);

    long countByGroupIdAndStatus(UUID groupId, GiftOrderStatus status);

    boolean existsByGroupIdAndLatePaymentDetectedAtIsNotNullAndLatePaymentRefundedAtIsNull(UUID groupId);

    @Query("""
            select o from GiftOrder o where o.groupId = :groupId
                and o.status = br.com.wedding.api.gift.order.GiftOrderStatus.AWAITING_PAYMENT
                and exists (select i.id from GiftOrderItem i where i.order = o and i.giftId = :giftId)
            order by o.createdAt, o.id
            """)
    List<GiftOrder> findOpenForGift(UUID groupId, UUID giftId, Pageable page);

    @Query("""
            select o.id from GiftOrder o
            where (o.status = br.com.wedding.api.gift.order.GiftOrderStatus.AWAITING_PAYMENT
                or (o.status = br.com.wedding.api.gift.order.GiftOrderStatus.PAID and o.createdAt >= :paidSince)
                or (o.latePaymentDetectedAt is not null and o.latePaymentRefundedAt is null
                    and o.latePaymentDetectedAt >= :paidSince))
                and (o.nextReconcileAt is null or o.nextReconcileAt <= :now)
            order by case when o.status = br.com.wedding.api.gift.order.GiftOrderStatus.AWAITING_PAYMENT then 0 else 1 end,
                coalesce(o.nextReconcileAt, o.createdAt), o.id
            """)
    List<UUID> findDueForBackgroundReconciliation(Instant now, Instant paidSince, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from GiftOrder o where o.id = :id")
    Optional<GiftOrder> lockById(UUID id);

    @Query(value = "select * from gift_order where id = :id for update skip locked", nativeQuery = true)
    Optional<GiftOrder> tryLockById(UUID id);

    @Query("""
            select o.id from GiftOrder o
            where o.status = br.com.wedding.api.gift.order.GiftOrderStatus.AWAITING_PAYMENT
                and o.groupId in (select g.id from InviteGroup g where g.event.id = :eventId)
                and (o.nextReconcileAt is null or o.nextReconcileAt <= :now)
                and (:giftId is null or (o.expiresAt <= :now
                    and exists (select i.id from GiftOrderItem i where i.order = o and i.giftId = :giftId)))
            order by case when o.groupId = :priorityGroupId then 0 else 1 end,
                coalesce(o.nextReconcileAt, o.createdAt), o.id
            """)
    List<UUID> findDueOrders(UUID eventId, UUID giftId, UUID priorityGroupId, Instant now, Pageable page);

    @Query("""
            select distinct i.giftId from GiftOrderItem i
            where i.order.status = br.com.wedding.api.gift.order.GiftOrderStatus.PAID
                and i.order.groupId in (select g.id from InviteGroup g where g.event.id = :eventId)
            """)
    Set<UUID> findPaidGiftIds(UUID eventId);
}
