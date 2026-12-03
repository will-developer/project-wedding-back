package br.com.wedding.api.gift.order.dto;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

import br.com.wedding.api.gift.order.GiftOrderStatus;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftCheckoutResponse {

    private final UUID orderId;
    private final URI checkoutUrl;
    private final GiftOrderStatus status;
    private final Instant expiresAt;
}
