package br.com.wedding.api.gift.category;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GiftCategoryRepository extends JpaRepository<GiftCategory, UUID> {
    List<GiftCategory> findAllByEventIdOrderByDisplayOrderAscNameAscIdAsc(UUID eventId);
    Optional<GiftCategory> findByIdAndEventId(UUID id, UUID eventId);
}
