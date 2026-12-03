package br.com.wedding.api.payment.mercadopago.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class MercadoPagoOrderItemRequest {

    private final String title;

    @JsonProperty("unit_price")
    private final String unitPrice;

    private final int quantity;
}
