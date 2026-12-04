package br.com.wedding.api.gift.order;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutConflictException;
import br.com.wedding.api.gift.GiftRepository;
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

    private final GiftOrderRepository orders;
    private final PaymentRepository payments;
    private final GiftRepository gifts;
    private final MercadoPagoCheckoutClient mercadoPago;
    private final Clock clock;

    @Transactional(noRollbackFor = GiftCheckoutConflictException.class)
    public GiftCheckoutResponse open(UUID orderId) {
        GiftOrder order = orders.lockById(orderId).orElseThrow();
        if (order.getStatus() != GiftOrderStatus.AWAITING_PAYMENT || !clock.instant().isBefore(order.getExpiresAt())) {
            throw new GiftCheckoutConflictException("This checkout request is no longer open.");
        }
        Payment payment = paymentFor(order);
        if (payment.getGatewayOrderId() == null) {
            try {
                MercadoPagoOrderResponse remote = mercadoPago.createCheckout(payment.getId(),
                        order.getItems().getFirst().getGiftName(), order.getTotalAmount(), order.getPaymentMethod());
                payment.attachCheckout(remote.getId(), remote.getCheckoutUrl().toASCIIString());
                order.deferReconciliationUntil(clock.instant());
            } catch (MercadoPagoCheckoutException exception) {
                if (!exception.isRejected()) {
                    throw exception;
                }
                closeAndRestore(order);
                throw new GiftCheckoutConflictException("Mercado Pago rejected this checkout request.");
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
        if (order == null || order.getStatus() != GiftOrderStatus.AWAITING_PAYMENT
                || (order.getNextReconcileAt() != null && order.getNextReconcileAt().isAfter(now))) {
            return;
        }
        boolean expired = !now.isBefore(order.getExpiresAt());
        order.deferReconciliationUntil(expired || order.getExpiresAt().isAfter(now.plus(RECHECK_DELAY))
                ? now.plus(RECHECK_DELAY) : order.getExpiresAt());
        try {
            reconcile(order, paymentFor(order), expired);
        } catch (MercadoPagoCheckoutException exception) {
            log.warn("Could not reconcile gift order {}, will retry: {}", orderId, exception.getMessage());
        }
    }

    @Transactional
    public void reconcileNotification(String gatewayId) {
        Payment payment = payments.findByGatewayOrderId(gatewayId).orElse(null);
        if (payment == null) {
            return;
        }
        GiftOrder order = orders.lockById(payment.getOrder().getId()).orElseThrow();
        if (order.getStatus() == GiftOrderStatus.CANCELED || order.getStatus() == GiftOrderStatus.REFUNDED) {
            return;
        }
        MercadoPagoOrderResponse remote = mercadoPago.getOrder(gatewayId);
        verifyOrder(order, payment, remote);
        if (order.getStatus() == GiftOrderStatus.PAID && !"refunded".equals(remote.getStatus())) {
            return;
        }
        applyRemoteStatus(order, remote);
    }

    private void reconcile(GiftOrder order, Payment payment, boolean expired) {
        if (payment.getGatewayOrderId() == null && !expired) {
            order.deferReconciliationUntil(order.getExpiresAt());
            return;
        }
        Optional<MercadoPagoOrderResponse> result = payment.getGatewayOrderId() == null
                ? mercadoPago.findOrderByReference(payment.getId(), order.getCreatedAt())
                : Optional.of(mercadoPago.getOrder(payment.getGatewayOrderId()));
        if (result.isEmpty()) {
            closeAndRestore(order);
            return;
        }
        MercadoPagoOrderResponse remote = result.get();
        verifyOrder(order, payment, remote);

        if (expired && ("created".equals(remote.getStatus()) || "action_required".equals(remote.getStatus()))) {
            remote = mercadoPago.cancelOrder(remote.getId());
            verifyOrder(order, payment, remote);
        }
        applyRemoteStatus(order, remote);
    }

    private void applyRemoteStatus(GiftOrder order, MercadoPagoOrderResponse remote) {
        switch (remote.getStatus()) {
            case "processed" -> {
                if ("accredited".equals(remote.getStatusDetail()) || "partially_refunded".equals(remote.getStatusDetail())) {
                    order.markPaid();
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

    private void verifyOrder(GiftOrder order, Payment payment, MercadoPagoOrderResponse remote) {
        if (!payment.getId().toString().equals(remote.getExternalReference()) || remote.getStatus() == null
                || remote.getTotalAmount() == null || order.getTotalAmount().compareTo(remote.getTotalAmount()) != 0) {
            throw new MercadoPagoCheckoutException("Remote order reference, amount or status did not match.");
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
