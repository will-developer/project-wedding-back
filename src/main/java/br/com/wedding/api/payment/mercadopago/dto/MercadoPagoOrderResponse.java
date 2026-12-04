package br.com.wedding.api.payment.mercadopago.dto;

import java.net.URI;
import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class MercadoPagoOrderResponse {

    private String id;

    private String status;

    @JsonProperty("status_detail")
    private String statusDetail;

    @JsonProperty("total_amount")
    private BigDecimal totalAmount;

    @JsonProperty("external_reference")
    private String externalReference;

    @JsonProperty("checkout_url")
    private URI checkoutUrl;
}
