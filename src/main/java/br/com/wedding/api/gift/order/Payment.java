package br.com.wedding.api.gift.order;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "payment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class Payment {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private GiftOrder order;

    @Column(nullable = false, length = 40)
    private String gateway;

    @Column(length = 80)
    private String gatewayOrderId;

    @Column(columnDefinition = "text")
    private String checkoutUrl;

    @Column(nullable = false)
    private Instant createdAt;

    Payment(GiftOrder order, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.order = order;
        this.gateway = "MERCADO_PAGO";
        this.createdAt = createdAt;
    }

    void attachCheckout(String gatewayOrderId, String checkoutUrl) {
        bindGatewayOrder(gatewayOrderId);
        this.checkoutUrl = checkoutUrl;
    }

    void bindGatewayOrder(String gatewayOrderId) {
        this.gatewayOrderId = gatewayOrderId;
    }
}
