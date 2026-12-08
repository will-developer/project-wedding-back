package br.com.wedding.api.gift.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import br.com.wedding.api.gift.order.dto.GiftCheckoutQuote;
import br.com.wedding.api.payment.GiftPaymentMethod;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "gift_order")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class GiftOrder {

    enum PaymentAdjustment { PARTIAL_REFUND, CHARGEBACK_REVIEW, CHARGEBACK_SETTLED, CHARGEBACK_REIMBURSED }

    @Id
    private UUID id;

    @Column(nullable = false)
    private UUID groupId;

    private UUID donorGuestId;

    @Column(nullable = false)
    private UUID requestId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private GiftPaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private GiftOrderStatus status;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant nextReconcileAt;

    private Instant latePaymentDetectedAt;

    private Instant latePaymentRefundedAt;

    private Instant unconfirmedCancellationAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private PaymentAdjustment paymentAdjustment;

    @Column(precision = 14, scale = 2)
    private BigDecimal partialRefundAmount;

    @OneToMany(mappedBy = "order", cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    private List<GiftOrderItem> items;

    GiftOrder(UUID groupId, UUID donorGuestId, UUID requestId, UUID giftId, String giftName, GiftCheckoutQuote quote,
            Instant now, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.groupId = groupId;
        this.donorGuestId = donorGuestId;
        this.requestId = requestId;
        this.totalAmount = quote.getTotalAmount();
        this.paymentMethod = quote.getMethod();
        this.status = GiftOrderStatus.AWAITING_PAYMENT;
        this.createdAt = now;
        this.expiresAt = expiresAt;
        this.items = new ArrayList<>();
        this.items.add(new GiftOrderItem(this, giftId, giftName, quote.getGiftAmount()));
    }

    void markPaid() {
        status = GiftOrderStatus.PAID;
    }

    void markCanceled() {
        status = GiftOrderStatus.CANCELED;
    }

    void markCancellationUnconfirmed(Instant now) {
        unconfirmedCancellationAt = now;
    }

    void clearUnconfirmedCancellation() {
        unconfirmedCancellationAt = null;
    }

    void markRefunded() {
        status = GiftOrderStatus.REFUNDED;
    }

    void recordLatePayment(Instant detectedAt) {
        if (latePaymentDetectedAt == null) {
            latePaymentDetectedAt = detectedAt;
        }
    }

    void recordLatePaymentRefund(Instant refundedAt) {
        if (latePaymentDetectedAt != null && latePaymentRefundedAt == null) {
            latePaymentRefundedAt = refundedAt;
        }
    }

    boolean hasPendingLatePayment() {
        return latePaymentDetectedAt != null && latePaymentRefundedAt == null;
    }

    void recordPaymentAdjustment(PaymentAdjustment adjustment, BigDecimal refundedAmount) {
        paymentAdjustment = adjustment;
        if (refundedAmount != null && (partialRefundAmount == null || refundedAmount.compareTo(partialRefundAmount) > 0)) {
            partialRefundAmount = refundedAmount;
        }
    }

    void deferReconciliationUntil(Instant nextAttempt) {
        nextReconcileAt = nextAttempt;
    }
}
