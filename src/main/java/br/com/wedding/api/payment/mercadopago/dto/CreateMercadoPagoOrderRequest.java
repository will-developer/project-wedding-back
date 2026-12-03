package br.com.wedding.api.payment.mercadopago.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class CreateMercadoPagoOrderRequest {

    private final String type;

    @JsonProperty("processing_mode")
    private final String processingMode;

    @JsonProperty("external_reference")
    private final String externalReference;

    @JsonProperty("total_amount")
    private final String totalAmount;

    private final List<MercadoPagoOrderItemRequest> items;

    private final MercadoPagoCheckoutConfig config;
}
