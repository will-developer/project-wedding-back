package br.com.wedding.api.gift.order;

import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutUnavailableException;
import br.com.wedding.api.gift.order.dto.CreateGiftCheckoutRequest;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuotesResponse;
import br.com.wedding.api.gift.order.dto.GiftCheckoutResponse;
import br.com.wedding.api.guest.access.GuestIdentity;
import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class GiftCheckoutService {

    private final GiftCheckoutReservationService reservations;
    private final GiftCheckoutLifecycleService lifecycle;
    private final GiftCheckoutReconciliation reconciliation;
    private final MercadoPagoCheckoutClient mercadoPago;
    private final GiftCheckoutPricing pricing;

    public boolean hasPaymentUnderReview(GuestIdentity identity) {
        return reservations.hasPaymentUnderReview(identity);
    }

    public GiftCheckoutQuotesResponse quotes(GuestIdentity identity, UUID giftId) {
        reservations.requireInvitation(identity);
        reconciliation.reconcileExpired(identity.getEventId(), giftId);
        return reservations.quotes(identity, giftId, mercadoPago.isConfigured());
    }

    public GiftCheckoutResponse create(GuestIdentity identity, UUID requestId, CreateGiftCheckoutRequest request) {
        if (!mercadoPago.isConfigured() || !pricing.supports(request.getMethod())) {
            throw new GiftCheckoutUnavailableException();
        }
        reservations.requireInvitation(identity);
        reconciliation.reconcileExpired(identity.getEventId(), request.getGiftId());
        UUID orderId = reservations.reserve(identity, requestId, request);
        return lifecycle.open(orderId);
    }
}
