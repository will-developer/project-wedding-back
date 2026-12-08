package br.com.wedding.api.gift.order;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findFirstByOrderIdOrderByCreatedAtDescIdDesc(UUID orderId);

    @Query("select p.order.id from Payment p where p.id = :id")
    Optional<UUID> findOrderIdByPaymentId(UUID id);
}
