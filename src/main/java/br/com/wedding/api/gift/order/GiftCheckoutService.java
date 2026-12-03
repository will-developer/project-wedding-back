package br.com.wedding.api.gift.order;

import java.net.URI;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutUnavailableException;
import br.com.wedding.api.gift.order.dto.CreateGiftCheckoutRequest;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuotesResponse;
import br.com.wedding.api.gift.order.dto.GiftCheckoutResponse;
import br.com.wedding.api.guest.access.GuestIdentity;
import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutClient;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class GiftCheckoutService {

    private final GiftCheckoutReservationService reservations;
    private final PaymentRepository payments;
    private final MercadoPagoCheckoutClient mercadoPago;

    public GiftCheckoutQuotesResponse quotes(GuestIdentity identity, UUID giftId) {
        return reservations.quotes(identity, giftId, mercadoPago.isConfigured());
    }

    public GiftCheckoutResponse create(GuestIdentity identity, UUID requestId, CreateGiftCheckoutRequest request) {
        if (!mercadoPago.isConfigured()) {
            throw new GiftCheckoutUnavailableException();
        }
        ReservedGiftCheckout checkout = reservations.reserve(identity, requestId, request);
        URI checkoutUrl = checkout.getCheckoutUrl();
        if (checkoutUrl == null) {
            checkoutUrl = createGatewayCheckout(checkout);
        }

        return GiftCheckoutResponse.builder()
                .orderId(checkout.getOrderId())
                .checkoutUrl(checkoutUrl)
                .status(checkout.getStatus())
                .expiresAt(checkout.getExpiresAt())
                .build();
    }

    private URI createGatewayCheckout(ReservedGiftCheckout checkout) {
        UUID paymentId = checkout.getPaymentId();
        MercadoPagoOrderResponse result = mercadoPago.createCheckout(
                paymentId, checkout.getGiftName(), checkout.getAmount(), checkout.getMethod());
        URI url = result.getCheckoutUrl();
        if (payments.attachCheckout(paymentId, result.getId(), url.toASCIIString()) == 1) {
            return url;
        }
        return payments.findById(paymentId)
                .map(Payment::getCheckoutUrl)
                .map(URI::create)
                .orElseThrow(GiftCheckoutUnavailableException::new);
    }
}
