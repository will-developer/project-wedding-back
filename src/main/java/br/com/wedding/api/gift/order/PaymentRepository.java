package br.com.wedding.api.gift.order;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findFirstByOrderIdOrderByCreatedAtDescIdDesc(UUID orderId);

    Optional<Payment> findByGatewayOrderId(String gatewayOrderId);
}
