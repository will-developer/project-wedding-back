package br.com.wedding.api.gift;

import java.util.UUID;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

public interface GiftRepository extends JpaRepository<Gift, UUID> {

    @EntityGraph(attributePaths = "category")
    List<Gift> findAllByEventIdOrderByNameAscIdAsc(UUID eventId);

    @EntityGraph(attributePaths = "category")
    List<Gift> findAllByEventIdAndActiveTrueOrderByNameAscIdAsc(UUID eventId);

    Optional<Gift> findByIdAndEventId(UUID id, UUID eventId);

    boolean existsByCategoryIdAndEventId(UUID categoryId, UUID eventId);
}
