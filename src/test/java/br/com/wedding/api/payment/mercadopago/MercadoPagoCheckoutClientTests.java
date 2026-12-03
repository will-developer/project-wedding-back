package br.com.wedding.api.payment.mercadopago;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.net.URI;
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
        checkout = new MercadoPagoCheckoutClient(restClient, "example-test-token");
    }

    @Test
    void createsCheckoutProOrderWithStableIdempotencyKey() {
        server.expect(requestTo(ORDERS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer example-test-token"))
                .andExpect(header("X-Idempotency-Key", ATTEMPT_ID.toString()))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.config.payment_method.not_allowed_types").value(contains(
                        "credit_card", "debit_card", "prepaid_card", "ticket", "account_money", "digital_currency")))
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
        server.expect(requestTo(ORDERS_URL))
                .andExpect(jsonPath("$.config.payment_method.not_allowed_types").value(contains(
                        "bank_transfer", "debit_card", "prepaid_card", "ticket", "account_money", "digital_currency")))
                .andExpect(jsonPath("$.config.payment_method.max_installments").value(12))
                .andRespond(withSuccess("""
                        {"id":"ORDTST123","checkout_url":"%s"}
                        """.formatted(CHECKOUT_URL), MediaType.APPLICATION_JSON));

        checkout.createCheckout(ATTEMPT_ID, "Presente de teste", BigDecimal.TEN, GiftPaymentMethod.CREDIT_CARD);
        server.verify();
    }

    @Test
    void missingTokenDoesNotCallGateway() {
        var unconfigured = new MercadoPagoCheckoutClient(restClient, "");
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
