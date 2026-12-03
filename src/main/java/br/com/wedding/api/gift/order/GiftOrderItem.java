package br.com.wedding.api.gift.order;

import java.math.BigDecimal;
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
@Table(name = "gift_order_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class GiftOrderItem {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private GiftOrder order;

    @Column(nullable = false)
    private UUID giftId;

    @Column(nullable = false, length = 160)
    private String giftName;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    GiftOrderItem(GiftOrder order, UUID giftId, String giftName, BigDecimal price) {
        this.id = UUID.randomUUID();
        this.order = order;
        this.giftId = giftId;
        this.giftName = giftName;
        this.quantity = 1;
        this.unitPrice = price;
    }
}
