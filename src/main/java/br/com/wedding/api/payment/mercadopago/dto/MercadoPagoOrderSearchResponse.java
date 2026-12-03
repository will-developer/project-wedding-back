package br.com.wedding.api.payment.mercadopago.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class MercadoPagoOrderSearchResponse {

    private List<MercadoPagoOrderResponse> data;
}
