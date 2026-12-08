package br.com.wedding.api.gift.order;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutConflictException;
import br.com.wedding.api.gift.GiftRepository;
import br.com.wedding.api.gift.order.GiftOrder.PaymentAdjustment;
import br.com.wedding.api.gift.order.dto.GiftCheckoutResponse;
import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutClient;
import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutException;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
class GiftCheckoutLifecycleService {

    private static final Duration RECHECK_DELAY = Duration.ofMinutes(1);
    private static final Duration PAID_RECHECK_DELAY = Duration.ofDays(1);
    private static final Duration UNCONFIRMED_RECHECK_DELAY = Duration.ofMinutes(15);

    private final GiftOrderRepository orders;
    private final PaymentRepository payments;
    private final GiftRepository gifts;
    private final MercadoPagoCheckoutClient mercadoPago;
    private final Clock clock;

    @Transactional(noRollbackFor = {GiftCheckoutConflictException.class, MercadoPagoCheckoutException.Rejected.class})
    public GiftCheckoutResponse open(UUID orderId) {
        GiftOrder order = orders.lockById(orderId).orElseThrow();
        if (order.getStatus() != GiftOrderStatus.AWAITING_PAYMENT || !clock.instant().isBefore(order.getExpiresAt())) {
            throw new GiftCheckoutConflictException("This checkout request is no longer open.");
        }
        Payment payment = paymentFor(order);
        if (payment.getCheckoutUrl() == null) {
            try {
                MercadoPagoOrderResponse remote = mercadoPago.createCheckout(payment.getId(),
                        order.getItems().getFirst().getGiftName(), order.getTotalAmount(), order.getPaymentMethod());
                if (payment.getGatewayOrderId() != null && !payment.getGatewayOrderId().equals(remote.getId())) {
                    throw new MercadoPagoCheckoutException("Recovered checkout ID did not match the recorded order.");
                }
                payment.attachCheckout(remote.getId(), remote.getCheckoutUrl().toASCIIString());
                order.deferReconciliationUntil(clock.instant());
            } catch (MercadoPagoCheckoutException.Rejected exception) {
                if (payment.getGatewayOrderId() != null) {
                    throw new MercadoPagoCheckoutException("Could not recover the existing checkout link.");
                }
                closeAndRestore(order);
                throw exception;
            }
        }
        return GiftCheckoutResponse.builder()
                .orderId(order.getId())
                .checkoutUrl(URI.create(payment.getCheckoutUrl()))
                .status(order.getStatus())
                .expiresAt(order.getExpiresAt())
                .build();
    }

    @Transactional
    public void reconcile(UUID orderId) {
        GiftOrder order = orders.tryLockById(orderId).orElse(null);
        Instant now = clock.instant();
        if (order == null || (order.getStatus() != GiftOrderStatus.AWAITING_PAYMENT
                && order.getStatus() != GiftOrderStatus.PAID && !order.hasPendingLatePayment()
                && order.getUnconfirmedCancellationAt() == null)
                || (order.getNextReconcileAt() != null && order.getNextReconcileAt().isAfter(now))) {
            return;
        }
        boolean awaitingPayment = order.getStatus() == GiftOrderStatus.AWAITING_PAYMENT;
        boolean expired = awaitingPayment && !now.isBefore(order.getExpiresAt());
        Duration delay = awaitingPayment ? RECHECK_DELAY : PAID_RECHECK_DELAY;
        if (order.getUnconfirmedCancellationAt() != null) {
            delay = UNCONFIRMED_RECHECK_DELAY;
        }
        Instant nextCheck = now.plus(delay);
        order.deferReconciliationUntil(!awaitingPayment || expired || order.getExpiresAt().isAfter(nextCheck)
                ? nextCheck : order.getExpiresAt());
        try {
            reconcile(order, paymentFor(order), expired);
        } catch (MercadoPagoCheckoutException exception) {
            log.warn("Could not reconcile gift order {}, will retry: {}", orderId, exception.getMessage());
        }
    }

    @Transactional(noRollbackFor = MercadoPagoCheckoutException.class)
    public boolean reconcileNotification(String gatewayId) {
        MercadoPagoOrderResponse remote = mercadoPago.getOrder(gatewayId);
        if (remote.getExternalReference() == null || remote.getExternalReference().isBlank()) {
            return false;
        }
        UUID paymentId;
        try {
            paymentId = UUID.fromString(remote.getExternalReference());
        } catch (IllegalArgumentException e) {
            return true;
        }
        GiftOrder order = payments.findOrderIdByPaymentId(paymentId).flatMap(orders::tryLockById).orElse(null);
        if (order == null) {
            return false;
        }
        Payment payment = payments.findById(paymentId).orElseThrow();
        verifyAndBind(order, payment, remote);
        applyRemoteStatus(order, remote);
        return true;
    }

    private void reconcile(GiftOrder order, Payment payment, boolean expired) {
        if (payment.getGatewayOrderId() == null && !expired && order.getStatus() == GiftOrderStatus.AWAITING_PAYMENT) {
            order.deferReconciliationUntil(order.getExpiresAt());
            return;
        }
        Optional<MercadoPagoOrderResponse> result = payment.getGatewayOrderId() == null
                ? mercadoPago.findOrderByReference(payment.getId(), order.getCreatedAt())
                : Optional.of(mercadoPago.getOrder(payment.getGatewayOrderId()));
        if (result.isEmpty()) {
            if (order.getStatus() == GiftOrderStatus.AWAITING_PAYMENT) {
                closeAndRestore(order);
                var now = clock.instant();
                order.markCancellationUnconfirmed(now);
                order.deferReconciliationUntil(now.plus(UNCONFIRMED_RECHECK_DELAY));
            }
            return;
        }
        MercadoPagoOrderResponse remote = result.get();
        verifyAndBind(order, payment, remote);

        if ((expired || order.getUnconfirmedCancellationAt() != null)
                && ("created".equals(remote.getStatus()) || "action_required".equals(remote.getStatus()))) {
            remote = mercadoPago.cancelOrder(remote.getId());
            verifyAndBind(order, payment, remote);
        }
        applyRemoteStatus(order, remote);
    }

    private void applyRemoteStatus(GiftOrder order, MercadoPagoOrderResponse remote) {
        recordPaymentAdjustment(order, remote);
        if (order.getStatus() == GiftOrderStatus.CANCELED) {
            if ("processed".equals(remote.getStatus()) && isAccredited(remote)
                    && order.getLatePaymentDetectedAt() == null) {
                order.recordLatePayment(clock.instant());
                order.clearUnconfirmedCancellation();
                order.deferReconciliationUntil(clock.instant().plus(PAID_RECHECK_DELAY));
                log.warn("Provider processed an already canceled gift order: local={}, remote={}", order.getId(), remote.getId());
            } else if ("refunded".equals(remote.getStatus())) {
                order.recordLatePaymentRefund(clock.instant());
                order.clearUnconfirmedCancellation();
            } else if (switch (remote.getStatus()) {
                case "canceled", "expired", "failed" -> true;
                default -> false;
            }) {
                order.clearUnconfirmedCancellation();
            }
            return;
        }
        if (order.getStatus() == GiftOrderStatus.REFUNDED
                || (order.getStatus() == GiftOrderStatus.PAID && !"refunded".equals(remote.getStatus()))) {
            return;
        }
        switch (remote.getStatus()) {
            case "processed" -> {
                if (isAccredited(remote)) {
                    order.markPaid();
                    order.deferReconciliationUntil(clock.instant().plus(PAID_RECHECK_DELAY));
                }
            }
            case "canceled", "expired", "failed" -> closeAndRestore(order);
            case "refunded" -> {
                restoreStock(order);
                order.markRefunded();
            }
            default -> { /* A pending or retryable order still owns its reservation. */ }
        }
    }

    private void recordPaymentAdjustment(GiftOrder order, MercadoPagoOrderResponse remote) {
        if ("charged_back".equals(remote.getStatus())) {
            PaymentAdjustment adjustment = switch (remote.getStatusDetail() == null ? "" : remote.getStatusDetail()) {
                case "settled" -> PaymentAdjustment.CHARGEBACK_SETTLED;
                case "reimbursed" -> PaymentAdjustment.CHARGEBACK_REIMBURSED;
                default -> PaymentAdjustment.CHARGEBACK_REVIEW;
            };
            order.recordPaymentAdjustment(adjustment, null);
        } else if ("processed".equals(remote.getStatus()) && "partially_refunded".equals(remote.getStatusDetail())) {
            order.recordPaymentAdjustment(PaymentAdjustment.PARTIAL_REFUND, partialRefundAmount(remote, order));
        }
    }

    private BigDecimal partialRefundAmount(MercadoPagoOrderResponse remote, GiftOrder order) {
        if (remote.getTransactions() == null || remote.getTransactions().getRefunds() == null) {
            return null;
        }
        var countedIds = new HashSet<String>();
        BigDecimal amount = BigDecimal.ZERO;
        for (var refund : remote.getTransactions().getRefunds()) {
            if (refund != null && "processed".equals(refund.getStatus()) && refund.getId() != null
                    && !refund.getId().isBlank() && refund.getAmount() != null && refund.getAmount().signum() > 0
                    && refund.getAmount().stripTrailingZeros().scale() <= 2
                    && countedIds.add(refund.getId())) {
                amount = amount.add(refund.getAmount());
            }
        }
        return amount.signum() > 0 && amount.compareTo(order.getTotalAmount()) < 0 ? amount : null;
    }
    private boolean isAccredited(MercadoPagoOrderResponse remote) {
        return "accredited".equals(remote.getStatusDetail()) || "partially_refunded".equals(remote.getStatusDetail());
    }

    private void verifyAndBind(GiftOrder order, Payment payment, MercadoPagoOrderResponse remote) {
        if (!payment.getId().toString().equals(remote.getExternalReference()) || remote.getStatus() == null
                || remote.getId() == null || !remote.getId().matches("ORD[A-Z0-9]{1,77}")
                || (payment.getGatewayOrderId() != null && !payment.getGatewayOrderId().equals(remote.getId()))
                || remote.getTotalAmount() == null || order.getTotalAmount().compareTo(remote.getTotalAmount()) != 0) {
            throw new MercadoPagoCheckoutException("Remote order reference, amount or status did not match.");
        }
        if (payment.getGatewayOrderId() == null) {
            payment.bindGatewayOrder(remote.getId());
        }
    }

    private Payment paymentFor(GiftOrder order) {
        return payments.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId()).orElseThrow();
    }

    private void closeAndRestore(GiftOrder order) {
        restoreStock(order);
        order.markCanceled();
    }

    private void restoreStock(GiftOrder order) {
        for (GiftOrderItem item : order.getItems()) {
            if (gifts.restoreStock(item.getGiftId(), item.getQuantity()) != 1) {
                throw new IllegalStateException("Could not restore gift inventory for order " + order.getId());
            }
        }
    }
}
