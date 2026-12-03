package br.com.wedding.api.gift.order;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface GiftOrderRepository extends JpaRepository<GiftOrder, UUID> {

    Optional<GiftOrder> findByGroupIdAndRequestId(UUID groupId, UUID requestId);
}
