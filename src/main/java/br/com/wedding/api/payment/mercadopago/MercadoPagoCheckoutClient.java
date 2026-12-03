package br.com.wedding.api.payment.mercadopago;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.util.List;
import java.util.UUID;

import br.com.wedding.api.payment.GiftPaymentMethod;
import br.com.wedding.api.payment.mercadopago.dto.CreateMercadoPagoOrderRequest;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoCheckoutConfig;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderItemRequest;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@RequiredArgsConstructor
public class MercadoPagoCheckoutClient {

    private final RestClient client;
    private final String accessToken;

    public boolean isConfigured() {
        return !accessToken.isBlank();
    }

    public MercadoPagoOrderResponse createCheckout(UUID attemptId, String giftName, BigDecimal amount,
            GiftPaymentMethod method) {
        if (!isConfigured()) {
            throw new IllegalStateException("Mercado Pago access token is not configured.");
        }
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Checkout amount must be positive.");
        }

        String reference = attemptId.toString();
        String price = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        MercadoPagoOrderItemRequest item = MercadoPagoOrderItemRequest.builder()
                .title(giftName)
                .unitPrice(price)
                .quantity(1)
                .build();
        CreateMercadoPagoOrderRequest order = CreateMercadoPagoOrderRequest.builder()
                .type("online")
                .processingMode("manual")
                .externalReference(reference)
                .totalAmount(price)
                .items(List.of(item))
                .config(paymentConfig(method))
                .build();
        MercadoPagoOrderResponse response;
        try {
            response = client.post()
                    .uri("/v1/orders")
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .header("X-Idempotency-Key", reference)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(order)
                    .retrieve()
                    .body(MercadoPagoOrderResponse.class);
        } catch (RestClientResponseException exception) {
            throw new MercadoPagoCheckoutException(
                    "Mercado Pago order request failed with HTTP " + exception.getStatusCode().value() + ".");
        } catch (RestClientException exception) {
            throw new MercadoPagoCheckoutException("Could not read an order response from Mercado Pago.");
        }

        if (response == null || response.getId() == null || response.getId().isBlank()
                || !isBrazilianCheckoutUrl(response.getCheckoutUrl())) {
            throw new MercadoPagoCheckoutException("Mercado Pago returned an invalid order or checkout URL.");
        }
        return response;
    }

    private MercadoPagoCheckoutConfig paymentConfig(GiftPaymentMethod method) {
        List<String> excluded = switch (method) {
            case PIX -> List.of("credit_card", "debit_card", "prepaid_card", "ticket", "account_money",
                    "digital_currency");
            case CREDIT_CARD -> List.of("bank_transfer", "debit_card", "prepaid_card", "ticket", "account_money",
                    "digital_currency");
        };
        return MercadoPagoCheckoutConfig.builder().paymentMethod(MercadoPagoCheckoutConfig.PaymentMethod.builder()
                .excludedTypes(excluded)
                .maxInstallments(method == GiftPaymentMethod.CREDIT_CARD ? 12 : null)
                .build()).build();
    }

    private boolean isBrazilianCheckoutUrl(URI url) {
        return url != null && "https".equalsIgnoreCase(url.getScheme())
                && ("www.mercadopago.com.br".equalsIgnoreCase(url.getHost())
                        || "mercadopago.com.br".equalsIgnoreCase(url.getHost()))
                && url.getUserInfo() == null && (url.getPort() == -1 || url.getPort() == 443);
    }
}
