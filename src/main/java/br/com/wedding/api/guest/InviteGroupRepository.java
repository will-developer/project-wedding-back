package br.com.wedding.api.guest;

import java.util.UUID;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface InviteGroupRepository extends JpaRepository<InviteGroup, UUID> {

    boolean existsByIdAndEventId(UUID id, UUID eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from InviteGroup g where g.id = :id and g.event.id = :eventId")
    Optional<InviteGroup> lockByIdAndEventId(UUID id, UUID eventId);

    boolean existsByInviteCode(String inviteCode);

    @Query("select count(o) > 0 from GiftOrder o where o.groupId = :groupId")
    boolean hasGiftOrders(UUID groupId);

    @Query("select count(o) > 0 from GiftOrder o where o.donorGuestId = :guestId")
    boolean hasGuestGiftOrders(UUID guestId);

    Optional<InviteGroup> findByInviteCode(String inviteCode);

    List<InviteGroup> findAllByEventIdOrderByGroupNameAscIdAsc(UUID eventId);
}
