package br.com.wedding.api.gift.order;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findFirstByOrderIdOrderByCreatedAtDescIdDesc(UUID orderId);

    @Transactional
    @Modifying
    @Query("""
            update Payment p
            set p.gatewayOrderId = :gatewayOrderId, p.checkoutUrl = :checkoutUrl
            where p.id = :paymentId and p.gatewayOrderId is null
            """)
    int attachCheckout(UUID paymentId, String gatewayOrderId, String checkoutUrl);
}
