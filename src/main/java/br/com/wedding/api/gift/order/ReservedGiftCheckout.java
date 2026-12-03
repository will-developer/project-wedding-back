package br.com.wedding.api.gift.order;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import br.com.wedding.api.payment.GiftPaymentMethod;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
class ReservedGiftCheckout {

    private final UUID orderId;
    private final UUID paymentId;
    private final String giftName;
    private final BigDecimal amount;
    private final GiftPaymentMethod method;
    private final GiftOrderStatus status;
    private final Instant expiresAt;
    private final URI checkoutUrl;
}
