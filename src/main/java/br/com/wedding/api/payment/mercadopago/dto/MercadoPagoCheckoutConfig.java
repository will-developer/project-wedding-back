package br.com.wedding.api.payment.mercadopago.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class MercadoPagoCheckoutConfig {

    @JsonProperty("payment_method")
    private final PaymentMethod paymentMethod;

    @Getter
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class PaymentMethod {

        @JsonProperty("not_allowed_types")
        private final List<String> excludedTypes;

        @JsonProperty("max_installments")
        private final Integer maxInstallments;

        private final Installments installments;
    }

    @Getter
    @Builder
    public static class Installments {

        @JsonProperty("interest_free")
        private final InstallmentRange interestFree;
    }

    @Getter
    @Builder
    public static class InstallmentRange {

        private final String type;
        private final List<Integer> values;
    }
}
