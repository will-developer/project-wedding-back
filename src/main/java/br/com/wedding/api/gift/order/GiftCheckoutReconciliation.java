package br.com.wedding.api.gift.order;

import static java.util.stream.Collectors.toMap;

import java.time.Clock;
import java.util.Map;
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

    public Map<UUID, Long> receivedQuantities(UUID eventId) {
        return orders.sumPaidItems(eventId).stream()
                .collect(toMap(GiftOrderRepository.ReceivedQuantity::getGiftId, GiftOrderRepository.ReceivedQuantity::getQuantity));
    }

    private void reconcile(UUID eventId, UUID giftId, UUID priorityGroupId) {
        if (mercadoPago.isConfigured()) {
            orders.findDueOrders(eventId, giftId, priorityGroupId, clock.instant(), ONE_ORDER).forEach(lifecycle::reconcile);
        }
    }
}
