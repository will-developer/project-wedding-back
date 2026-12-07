package br.com.wedding.api.payment.mercadopago;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import br.com.wedding.api.config.MercadoPagoConfig;
import br.com.wedding.api.payment.GiftPaymentMethod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

class MercadoPagoCheckoutClientTests {

    private static final String ORDERS_URL = "https://api.mercadopago.com/v1/orders";
    private static final String CHECKOUT_URL = "https://www.mercadopago.com.br/checkout/v1/redirect?order_id=ORDTST123";
    private static final UUID ATTEMPT_ID = UUID.fromString("3f6bd87d-ad54-41a6-beac-f9a8ba50a426");

    private MockRestServiceServer server;
    private RestClient restClient;
    private MercadoPagoCheckoutClient checkout;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.mercadopago.com");
        server = MockRestServiceServer.bindTo(builder).build();
        restClient = builder.build();
        checkout = new MercadoPagoCheckoutClient(restClient, "example-test-token", false);
    }

    @Test
    void createsCheckoutProOrderWithStableIdempotencyKey() {
        server.expect(requestTo(ORDERS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer example-test-token"))
                .andExpect(header("X-Idempotency-Key", ATTEMPT_ID.toString()))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.config.payment_method.not_allowed_types").value(contains(
                        "credit_card", "debit_card", "prepaid_card", "ticket", "atm", "account_money", "digital_currency")))
                .andExpect(content().json("""
                        {
                          "type": "online",
                          "processing_mode": "manual",
                          "external_reference": "%s",
                          "total_amount": "50.00",
                          "items": [{"title": "Presente de teste", "unit_price": "50.00", "quantity": 1}]
                        }
                        """.formatted(ATTEMPT_ID)))
                .andRespond(withSuccess("""
                        {"id":"ORDTST123","status":"created","checkout_url":"%s","currency":"BRL"}
                        """.formatted(CHECKOUT_URL), MediaType.APPLICATION_JSON));

        var result = checkout.createCheckout(ATTEMPT_ID, "Presente de teste", new BigDecimal("50"), GiftPaymentMethod.PIX);

        assertThat(result.getId()).isEqualTo("ORDTST123");
        assertThat(result.getCheckoutUrl()).isEqualTo(URI.create(CHECKOUT_URL));
        server.verify();
    }

    @Test
    void configuresCardCheckoutAndLeavesPixOut() {
        var checkoutWithoutWallet = new MercadoPagoCheckoutClient(restClient, "example-test-token", true);
        server.expect(requestTo(ORDERS_URL))
                .andExpect(jsonPath("$.config.payment_method.not_allowed_types").value(contains(
                        "bank_transfer", "debit_card", "prepaid_card", "ticket", "atm", "account_money", "digital_currency", "wallet")))
                .andExpect(jsonPath("$.config.payment_method.max_installments").value(12))
                .andExpect(jsonPath("$.config.payment_method.installments").doesNotExist())
                .andRespond(withSuccess("""
                        {"id":"ORDTST123","checkout_url":"%s"}
                        """.formatted(CHECKOUT_URL), MediaType.APPLICATION_JSON));

        checkoutWithoutWallet.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.CREDIT_CARD);
        server.verify();
    }

    @Test
    void leavesTheInterestFreeOfferToTheSellerAccount() {
        server.expect(requestTo(ORDERS_URL))
                .andExpect(jsonPath("$.total_amount").value("432.11"))
                .andExpect(jsonPath("$.items[0].unit_price").value("432.11"))
                .andExpect(jsonPath("$.config.payment_method.max_installments").value(12))
                .andExpect(jsonPath("$.config.payment_method.installments").doesNotHaveJsonPath())
                .andRespond(withSuccess("""
                        {"id":"ORDTST123","checkout_url":"%s"}
                        """.formatted(CHECKOUT_URL), MediaType.APPLICATION_JSON));
        server.expect(requestTo(ORDERS_URL))
                .andExpect(jsonPath("$.config.payment_method.max_installments").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.config.payment_method.installments").doesNotExist())
                .andRespond(withSuccess("""
                        {"id":"ORDTST124","checkout_url":"%s"}
                        """.formatted(CHECKOUT_URL), MediaType.APPLICATION_JSON));

        checkout.createCheckout(ATTEMPT_ID, "Presente de teste", new BigDecimal("432.11"), GiftPaymentMethod.CREDIT_CARD);
        checkout.createCheckout(UUID.randomUUID(), "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.PIX);
        server.verify();
    }

    @Test
    void retriesARejectedKeyWithOneStableRecoveryKeyWhenNoOrderExists() {
        String reference = ATTEMPT_ID.toString();
        String recoveryKey = UUID.nameUUIDFromBytes(
                ("mercado-pago-checkout-recovery:" + reference).getBytes(StandardCharsets.UTF_8)).toString();

        server.expect(requestTo(ORDERS_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Idempotency-Key", reference)).andRespond(reusedKey());
        server.expect(requestTo(startsWith(ORDERS_URL + "?"))).andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("external_reference", reference))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ORDERS_URL)).andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Idempotency-Key", recoveryKey))
                .andExpect(jsonPath("$.external_reference").value(reference))
                .andRespond(withSuccess("""
                        {"id":"ORDTST123","checkout_url":"%s"}
                        """.formatted(CHECKOUT_URL), MediaType.APPLICATION_JSON));

        assertThat(checkout.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.CREDIT_CARD)
                .getCheckoutUrl()).isEqualTo(URI.create(CHECKOUT_URL));
        server.verify();
    }

    @Test
    void reusesTheExistingOrderInsteadOfIssuingAnotherCheckout() {
        String reference = ATTEMPT_ID.toString();
        server.expect(requestTo(ORDERS_URL)).andExpect(method(HttpMethod.POST)).andRespond(reusedKey());
        server.expect(requestTo(startsWith(ORDERS_URL + "?"))).andExpect(queryParam("external_reference", reference))
                .andRespond(withSuccess("""
                        {"data":[{"id":"ORDTST123","status":"created","external_reference":"%s"}]}
                        """.formatted(reference), MediaType.APPLICATION_JSON));
        server.expect(requestTo(ORDERS_URL + "/ORDTST123")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":"ORDTST123","status":"created","checkout_url":"%s"}
                        """.formatted(CHECKOUT_URL), MediaType.APPLICATION_JSON));

        assertThat(checkout.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.CREDIT_CARD)
                .getCheckoutUrl()).isEqualTo(URI.create(CHECKOUT_URL));
        server.verify();
    }

    @Test
    void doesNotCreateAnotherOrderWhenRecoverySearchFails() {
        server.expect(requestTo(ORDERS_URL)).andExpect(method(HttpMethod.POST)).andRespond(reusedKey());
        server.expect(requestTo(startsWith(ORDERS_URL + "?"))).andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> checkout.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN,
                GiftPaymentMethod.CREDIT_CARD)).isInstanceOf(MercadoPagoCheckoutException.class)
                .hasMessageContaining("HTTP 503");
        server.verify();
    }

    private ResponseCreator reusedKey() {
        return withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"errors\":[{\"code\":\"idempotency_key_already_used\"}]}");
    }

    @Test
    void resolvesCancellationConflictUsingTheVerifiedOrderRatherThanAssumingCancellation() {
        String cancelKey = UUID.nameUUIDFromBytes("mercado-pago-cancel:ORDTST123".getBytes(StandardCharsets.UTF_8)).toString();
        server.expect(requestTo(ORDERS_URL + "/ORDTST123/cancel"))
                .andExpect(method(HttpMethod.POST)).andExpect(header("X-Idempotency-Key", cancelKey))
                .andRespond(withStatus(HttpStatus.CONFLICT));
        server.expect(requestTo(ORDERS_URL + "/ORDTST123"))
                .andExpect(method(HttpMethod.GET)).andExpect(header("Authorization", "Bearer example-test-token"))
                .andRespond(withSuccess("""
                        {"id":"ORDTST123","status":"processed","status_detail":"accredited",
                         "total_amount":"105.14","total_paid_amount":"128.39","external_reference":"%s"}
                        """.formatted(ATTEMPT_ID), MediaType.APPLICATION_JSON));

        var result = checkout.cancelOrder("ORDTST123");
        assertThat(result.getStatus()).isEqualTo("processed");
        assertThat(result.getStatusDetail()).isEqualTo("accredited");
        assertThat(result.getTotalAmount()).isEqualByComparingTo("105.14");
        server.verify();
    }

    @Test
    void missingTokenDoesNotCallGateway() {
        var unconfigured = new MercadoPagoCheckoutClient(restClient, "", false);
        assertThatThrownBy(() -> unconfigured.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.PIX))
                .isInstanceOf(IllegalStateException.class);

        server.verify();
    }

    @Test
    void loadsCheckoutConfigurationFromSpringProperties() {
        try (var context = new AnnotationConfigApplicationContext()) {
            new ConfigDataApplicationContextInitializer().initialize(context);
            TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                    "MERCADO_PAGO_BASE_URL=https://gateway.example.test",
                    "MERCADO_PAGO_ACCESS_TOKEN=");
            context.register(MercadoPagoConfig.class);
            context.refresh();

            assertThat(context.getEnvironment().getRequiredProperty("app.mercado-pago.base-url"))
                    .isEqualTo("https://gateway.example.test");
            var unconfigured = context.getBean(MercadoPagoCheckoutClient.class);
            assertThatThrownBy(() -> unconfigured.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.PIX))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("access token is not configured");
        }
    }

    @Test
    void recognizesDefinitiveInstallmentRejection() {
        server.expect(requestTo(ORDERS_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .body("""
                        {"errors":[{"code":"bad_request","message":"invalid installment_type"}]}
                        """).contentType(MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> checkout.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.CREDIT_CARD))
                .isInstanceOf(MercadoPagoCheckoutException.Rejected.class);
        server.verify();
    }

    @Test
    void doesNotExposeProviderResponseBodyOnHttpErrors() {
        server.expect(requestTo(ORDERS_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .body("{\"detail\":\"gateway details\"}").contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> checkout.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.PIX))
                .isInstanceOf(MercadoPagoCheckoutException.class)
                .hasMessageContaining("HTTP 401")
                .hasMessageNotContaining("gateway details");

        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"id\":\"ORDTST123\"}",
            "{\"id\":\"ORDTST123\",\"checkout_url\":\"http://www.mercadopago.com.br/checkout\"}",
            "{\"id\":\"ORDTST123\",\"checkout_url\":\"https://www.mercadopago.com.br.example.com/checkout\"}"
    })
    void rejectsMissingOrUnexpectedCheckoutUrls(String body) {
        server.expect(requestTo(ORDERS_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> checkout.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.PIX))
                .isInstanceOf(MercadoPagoCheckoutException.class)
                .hasMessageContaining("invalid order or checkout URL");

        server.verify();
    }
}
