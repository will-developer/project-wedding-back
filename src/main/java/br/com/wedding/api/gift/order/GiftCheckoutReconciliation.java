package br.com.wedding.api.gift.order;

import java.time.Clock;
import java.util.Set;
import java.util.UUID;

import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutClient;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GiftCheckoutReconciliation {

    private static final PageRequest ONE_ORDER = PageRequest.ofSize(1);

    private final GiftOrderRepository orders;
    private final GiftCheckoutLifecycleService lifecycle;
    private final MercadoPagoCheckoutClient mercadoPago;
    private final Clock clock;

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
