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
import org.springframework.data.jpa.repository.Query;

interface GiftOrderRepository extends JpaRepository<GiftOrder, UUID> {

    Optional<GiftOrder> findByGroupIdAndRequestId(UUID groupId, UUID requestId);

    @Query("""
            select o.id from GiftOrder o
            where (o.status = br.com.wedding.api.gift.order.GiftOrderStatus.AWAITING_PAYMENT
                or (o.status = br.com.wedding.api.gift.order.GiftOrderStatus.PAID and o.createdAt >= :paidSince))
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
