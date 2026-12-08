package br.com.wedding.api.payment.mercadopago;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import br.com.wedding.api.payment.GiftPaymentMethod;
import br.com.wedding.api.payment.mercadopago.dto.CreateMercadoPagoOrderRequest;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoCheckoutConfig;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderItemRequest;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderResponse;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderSearchResponse;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

@Slf4j
@RequiredArgsConstructor
public class MercadoPagoCheckoutClient {

    private static final String KEY_ALREADY_USED = "idempotency_key_already_used";
    private static final String INVALID_INSTALLMENT_TYPE = "invalid installment_type";
    private static final Set<String> LOGGABLE_ERROR_CODES = Set.of(
            "unauthorized", "forbidden", "bad_request", "invalid_access_token", "required_properties",
            "order_items_total_amount_mismatch", "invalid_total_amount", "maximum_items", "unsupported_properties",
            "minimum_properties", "idempotency_validation_failed", "property_value", "property_type",
            "json_syntax_error", KEY_ALREADY_USED, "resource_locked", "internal_error",
            "invalid_idempotency_key_length", "empty_required_header", "invalid_installments");

    private final RestClient client;
    private final String accessToken;
    private final boolean excludeWallet;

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
        CreateMercadoPagoOrderRequest order = buildOrderRequest(reference, giftName, amount, method);
        MercadoPagoOrderResponse response;
        try {
            response = createOrRecover(order, reference);
        } catch (RestClientResponseException exception) {
            var paymentMethod = order.getConfig().getPaymentMethod();
            var providerError = safeError(exception);
            log.warn("Mercado Pago checkout rejected: attempt={}, method={}, httpStatus={}, code={}, reason={}, providerRequestId={}, maxInstallments={}",
                    attemptId, method, exception.getStatusCode().value(), providerError.getCode(), providerError.getReason(),
                    safeRequestId(exception), paymentMethod.getMaxInstallments());
            if (exception.getStatusCode().value() == 400) {
                throw new MercadoPagoCheckoutException.Rejected();
            }
            throw new MercadoPagoCheckoutException("Mercado Pago order request failed with HTTP "
                    + exception.getStatusCode().value() + ".");
        } catch (RestClientException exception) {
            Throwable cause = exception.getMostSpecificCause();
            log.warn("Mercado Pago checkout request failed: attempt={}, method={}, failure={}",
                    attemptId, method, cause.getClass().getSimpleName());
            throw new MercadoPagoCheckoutException("Could not read an order response from Mercado Pago.");
        }

        if (response == null || response.getId() == null || response.getId().isBlank()
                || !isBrazilianCheckoutUrl(response.getCheckoutUrl())) {
            log.warn("Mercado Pago checkout returned an incomplete or invalid response: attempt={}, method={}",
                    attemptId, method);
            throw new MercadoPagoCheckoutException("Mercado Pago returned an invalid order or checkout URL.");
        }
        return response;
    }

    private CreateMercadoPagoOrderRequest buildOrderRequest(String reference, String giftName, BigDecimal amount,
            GiftPaymentMethod method) {
        String price = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
        MercadoPagoOrderItemRequest item = MercadoPagoOrderItemRequest.builder()
                .title(giftName)
                .unitPrice(price)
                .quantity(1)
                .build();
        return CreateMercadoPagoOrderRequest.builder()
                .type("online")
                .processingMode("manual")
                .externalReference(reference)
                .totalAmount(price)
                .items(List.of(item))
                .config(paymentConfig(method))
                .build();
    }

    private MercadoPagoOrderResponse createOrRecover(CreateMercadoPagoOrderRequest order, String reference) {
        try {
            return postOrder(order, reference);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() != 409 || !KEY_ALREADY_USED.equals(safeError(exception).getCode())) {
                throw exception;
            }
            MercadoPagoOrderResponse existing;
            try {
                existing = findOrder(reference);
            } catch (RestClientResponseException lookupFailure) {
                throw new MercadoPagoCheckoutException("Mercado Pago order lookup failed with HTTP "
                        + lookupFailure.getStatusCode().value() + ".");
            } catch (RestClientException lookupFailure) {
                throw new MercadoPagoCheckoutException("Could not verify whether the original payment order exists.");
            }
            if (existing != null) {
                return existing;
            }
            throw new MercadoPagoCheckoutException("The original Mercado Pago order is still being reconciled.");
        }
    }

    private MercadoPagoOrderResponse postOrder(CreateMercadoPagoOrderRequest order, String key) {
        return client.post()
                .uri("/v1/orders")
                .headers(headers -> headers.setBearerAuth(accessToken))
                .header("X-Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(order)
                .retrieve()
                .body(MercadoPagoOrderResponse.class);
    }

    private MercadoPagoOrderResponse findOrder(String reference) {
        Instant now = Instant.now();
        MercadoPagoOrderSearchResponse search = client.get()
                .uri(builder -> builder.path("/v1/orders")
                        .queryParam("begin_date", now.minus(2, ChronoUnit.DAYS))
                        .queryParam("end_date", now)
                        .queryParam("external_reference", reference)
                        .build())
                .headers(headers -> headers.setBearerAuth(accessToken))
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(MercadoPagoOrderSearchResponse.class);
        if (search == null || search.getData() == null) {
            throw new MercadoPagoCheckoutException("Mercado Pago returned an invalid order search response.");
        }
        if (search.getData().isEmpty()) {
            return null;
        }
        MercadoPagoOrderResponse existing = search.getData().getFirst();
        if (search.getData().size() != 1 || existing == null || !reference.equals(existing.getExternalReference())
                || !"created".equals(existing.getStatus()) || existing.getId() == null || existing.getId().isBlank()) {
            throw new MercadoPagoCheckoutException("Existing Mercado Pago orders require reconciliation.");
        }
        if (existing.getCheckoutUrl() != null) {
            return existing;
        }
        MercadoPagoOrderResponse details = client.get()
                .uri("/v1/orders/{orderId}", existing.getId())
                .headers(headers -> headers.setBearerAuth(accessToken))
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(MercadoPagoOrderResponse.class);
        if (details == null || !existing.getId().equals(details.getId()) || !"created".equals(details.getStatus())) {
            throw new MercadoPagoCheckoutException("Existing Mercado Pago order could not be recovered.");
        }
        return details;
    }

    public MercadoPagoOrderResponse getOrder(String gatewayOrderId) {
        try {
            MercadoPagoOrderResponse order = client.get()
                    .uri("/v1/orders/{orderId}", gatewayOrderId)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve().body(MercadoPagoOrderResponse.class);
            if (order != null && gatewayOrderId.equals(order.getId())) {
                return order;
            }
        } catch (RestClientException exception) {
            throw new MercadoPagoCheckoutException("Could not consult Mercado Pago order.");
        }
        throw new MercadoPagoCheckoutException("Invalid Mercado Pago order response.");
    }

    public Optional<MercadoPagoOrderResponse> findOrderByReference(UUID reference, Instant createdAt) {
        Instant endDate = createdAt.plus(2, ChronoUnit.DAYS);
        Instant now = Instant.now();
        try {
            MercadoPagoOrderSearchResponse result = client.get()
                    .uri(builder -> builder.path("/v1/orders")
                            .queryParam("external_reference", reference)
                            .queryParam("begin_date", createdAt.minus(1, ChronoUnit.HOURS))
                            .queryParam("end_date", endDate.isAfter(now) ? now : endDate)
                            .build())
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve().body(MercadoPagoOrderSearchResponse.class);
            if (result != null && result.getData() != null) {
                if (result.getData().isEmpty()) {
                    return Optional.empty();
                }
                if (result.getData().size() == 1) {
                    MercadoPagoOrderResponse order = result.getData().getFirst();
                    if (order != null && reference.toString().equals(order.getExternalReference())
                            && order.getId() != null && !order.getId().isBlank()) {
                        return Optional.of(getOrder(order.getId()));
                    }
                }
            }
        } catch (RestClientException exception) {
            throw new MercadoPagoCheckoutException("Could not search Mercado Pago orders.");
        }
        throw new MercadoPagoCheckoutException("Ambiguous Mercado Pago order search response.");
    }

    public MercadoPagoOrderResponse cancelOrder(String gatewayOrderId) {
        UUID key = UUID.nameUUIDFromBytes(("mercado-pago-cancel:" + gatewayOrderId).getBytes(StandardCharsets.UTF_8));
        try {
            MercadoPagoOrderResponse canceled = client.post().uri("/v1/orders/{orderId}/cancel", gatewayOrderId)
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .header("X-Idempotency-Key", key.toString())
                    .retrieve().body(MercadoPagoOrderResponse.class);
            if (canceled != null && gatewayOrderId.equals(canceled.getId()) && "canceled".equals(canceled.getStatus())
                    && canceled.getExternalReference() != null && canceled.getTotalAmount() != null) {
                return canceled;
            }
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() != 409) {
                throw new MercadoPagoCheckoutException("Mercado Pago rejected order cancellation.");
            }
        } catch (RestClientException exception) {
            throw new MercadoPagoCheckoutException("Could not confirm Mercado Pago order cancellation.");
        }
        return getOrder(gatewayOrderId);
    }

    private ProviderError safeError(RestClientResponseException exception) {
        try {
            JsonNode body = exception.getResponseBodyAs(JsonNode.class);
            if (body != null) {
                for (JsonNode error : body.path("errors")) {
                    String code = error.path("code").asString("");
                    if (LOGGABLE_ERROR_CODES.contains(code)) {
                        String reason = error.path("message").asString("");
                        return new ProviderError(code, INVALID_INSTALLMENT_TYPE.equals(reason) ? reason : null);
                    }
                }
                String code = body.path("code").asString(body.path("error").asString(""));
                if (LOGGABLE_ERROR_CODES.contains(code)) {
                    return new ProviderError(code, null);
                }
            }
        } catch (RestClientException | IllegalStateException ignored) {
            // Preserve the HTTP status when the provider returns a non-JSON response.
        }
        return new ProviderError("unavailable", null);
    }

    private String safeRequestId(RestClientResponseException exception) {
        var headers = exception.getResponseHeaders();
        String requestId = headers == null ? null : headers.getFirst("X-Request-Id");
        return requestId != null && requestId.matches("[a-zA-Z0-9_-]{1,128}") ? requestId : null;
    }

    @Getter
    @AllArgsConstructor
    private static final class ProviderError {
        private final String code;
        private final String reason;
    }

    private MercadoPagoCheckoutConfig paymentConfig(GiftPaymentMethod method) {
        List<String> excluded = switch (method) {
            case PIX -> List.of("credit_card", "debit_card", "prepaid_card", "ticket", "atm", "account_money",
                    "digital_currency");
            case CREDIT_CARD -> List.of("bank_transfer", "debit_card", "prepaid_card", "ticket", "atm", "account_money",
                    "digital_currency");
        };
        if (excludeWallet) {
            excluded = new ArrayList<>(excluded);
            excluded.add("wallet");
        }
        var paymentMethod = MercadoPagoCheckoutConfig.PaymentMethod.builder().excludedTypes(excluded);
        if (method == GiftPaymentMethod.CREDIT_CARD) {
            paymentMethod.maxInstallments(12);
        }
        return MercadoPagoCheckoutConfig.builder().paymentMethod(paymentMethod.build()).build();
    }

    private boolean isBrazilianCheckoutUrl(URI url) {
        return url != null && "https".equalsIgnoreCase(url.getScheme())
                && ("www.mercadopago.com.br".equalsIgnoreCase(url.getHost())
                        || "mercadopago.com.br".equalsIgnoreCase(url.getHost()))
                && url.getUserInfo() == null && (url.getPort() == -1 || url.getPort() == 443);
    }
}
