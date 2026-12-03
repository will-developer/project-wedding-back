package br.com.wedding.api.payment.mercadopago.dto;

import java.net.URI;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class MercadoPagoOrderResponse {

    private String id;

    @JsonProperty("checkout_url")
    private URI checkoutUrl;
}
