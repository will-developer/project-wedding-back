package br.com.wedding.api.gift;

import java.util.UUID;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface GiftRepository extends JpaRepository<Gift, UUID> {

    @EntityGraph(attributePaths = "category")
    List<Gift> findAllByEventIdOrderByNameAscIdAsc(UUID eventId);

    @EntityGraph(attributePaths = "category")
    List<Gift> findAllByEventIdAndActiveTrueOrderByNameAscIdAsc(UUID eventId);

    Optional<Gift> findByIdAndEventId(UUID id, UUID eventId);

    @Modifying
    @Query("""
            update Gift g set g.availableQuantity = g.availableQuantity - 1
            where g.id = :id and g.event.id = :eventId and g.active = true and g.availableQuantity > 0
            """)
    int reserveOne(UUID id, UUID eventId);

    @Modifying
    @Query("""
            update Gift g set g.availableQuantity = g.availableQuantity + :quantity
            where g.id = :id and g.availableQuantity + :quantity <= g.totalQuantity
            """)
    int restoreStock(UUID id, int quantity);

    long countByCategoryIdAndEventId(UUID categoryId, UUID eventId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Gift g where g.category.id = :categoryId and g.event.id = :eventId")
    int deleteByCategoryAndEvent(UUID categoryId, UUID eventId);
}
