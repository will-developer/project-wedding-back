package br.com.wedding.api.guest;

import java.util.UUID;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface GuestRepository extends JpaRepository<Guest, UUID> {

    Optional<Guest> findByIdAndGroupIdAndGroupEventId(UUID id, UUID groupId, UUID eventId);

    Optional<Guest> findByIdAndGroupEventId(UUID id, UUID eventId);

    @Query("select g.group.id from Guest g where g.id = :id and g.group.event.id = :eventId")
    Optional<UUID> findGroupIdByGuestAndEvent(UUID id, UUID eventId);

    List<Guest> findAllByGroupEventIdOrderByNameAscIdAsc(UUID eventId);

    List<Guest> findAllByGroupIdOrderByNameAscIdAsc(UUID groupId);
}
