package br.com.wedding.api.gift.order;

import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class GiftCheckoutReconciliation {

    private static final PageRequest ONE_ORDER = PageRequest.ofSize(1);
    private static final int BATCH_SIZE = 20;
    private static final PageRequest BACKGROUND_BATCH = PageRequest.ofSize(BATCH_SIZE);
    private static final Duration PAID_RECHECK_WINDOW = Duration.ofDays(90);
    private static final Duration UNCONFIRMED_CANCELLATION_WINDOW = Duration.ofDays(2);

    private final GiftOrderRepository orders;
    private final GiftCheckoutLifecycleService lifecycle;
    private final MercadoPagoCheckoutClient mercadoPago;
    private final Clock clock;
    private final MercadoPagoNotificationService notifications;

    @Scheduled(fixedDelayString = "${app.mercado-pago.reconciliation-interval:PT15S}",
            initialDelayString = "${app.mercado-pago.reconciliation-interval:PT15S}")
    public boolean runBackground() {
        if (!mercadoPago.isConfigured()) {
            return false;
        }
        boolean completed = true;
        try {
            for (int processed = 0; processed < BATCH_SIZE && notifications.processNext(); processed++) {
                // Each iteration claims and processes one notification in its own transaction.
            }
        } catch (RuntimeException e) {
            completed = false;
            log.error("Payment notification worker could not complete the batch", e);
        }
        var now = clock.instant();
        for (UUID id : orders.findDueForBackgroundReconciliation(now, now.minus(PAID_RECHECK_WINDOW),
                now.minus(UNCONFIRMED_CANCELLATION_WINDOW), BACKGROUND_BATCH)) {
            try {
                lifecycle.reconcile(id);
            } catch (RuntimeException e) {
                completed = false;
                log.error("Could not complete scheduled reconciliation for gift order {}", id, e);
            }
        }
        return completed;
    }

    public void reconcileDue(UUID eventId, UUID priorityGroupId) {
        reconcile(eventId, null, priorityGroupId);
    }

    void reconcileExpired(UUID eventId, UUID giftId) {
        reconcile(eventId, giftId, null);
    }

    public Set<UUID> receivedGiftIds(UUID eventId) {
        return orders.findPaidGiftIds(eventId);
    }

    private void reconcile(UUID eventId, UUID giftId, UUID priorityGroupId) {
        if (mercadoPago.isConfigured()) {
            orders.findDueOrders(eventId, giftId, priorityGroupId, clock.instant(), ONE_ORDER).forEach(lifecycle::reconcile);
        }
    }
}
