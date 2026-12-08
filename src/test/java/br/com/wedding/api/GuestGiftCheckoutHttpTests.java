package br.com.wedding.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.core.authority.AuthorityUtils.createAuthorityList;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.gift.Gift;
import br.com.wedding.api.gift.GiftRepository;
import br.com.wedding.api.gift.category.GiftCategory;
import br.com.wedding.api.gift.category.GiftCategoryRepository;
import br.com.wedding.api.guest.InviteGroup;
import br.com.wedding.api.guest.InviteGroupRepository;
import br.com.wedding.api.guest.access.GuestIdentity;
import br.com.wedding.api.payment.GiftPaymentMethod;
import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutClient;
import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutException;
import br.com.wedding.api.payment.mercadopago.dto.MercadoPagoOrderResponse;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"spring.flyway.enabled=true", "app.mercado-pago.pix-enabled=true",
    "app.mercado-pago.pix-fee-percent=1", "app.mercado-pago.credit-card-interest-free-installments=0",
    "app.mercado-pago.scheduling-enabled=false", "app.mercado-pago.reconciliation-token=checkout-worker-test-token",
    "app.mercado-pago.credit-card-fee-percent=5", "app.mercado-pago.webhook-secret=checkout-test-secret"})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GuestGiftCheckoutHttpTests {

    private static final String ROUTE = "/api/guest/gift-orders";
    private static final String CHECKOUT_URL = "https://www.mercadopago.com.br/checkout/example";
    private static final String WEBHOOK = "/api/webhooks/mercado-pago";
    private static final String RECONCILE = "/api/internal/checkout/reconcile";
    private static final BigDecimal PRICE = new BigDecimal("149.90");
    private static final BigDecimal CARD_TOTAL = new BigDecimal("157.79");
    private static final BigDecimal PIX_TOTAL = new BigDecimal("151.42");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EventRepository events;
    @Autowired
    private InviteGroupRepository groups;
    @Autowired
    private GiftRepository gifts;
    @Autowired
    private GiftCategoryRepository categories;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private br.com.wedding.api.gift.order.GiftCheckoutReconciliation reconciliation;
    @MockitoBean
    private MercadoPagoCheckoutClient mercadoPago;

    private Event event;
    private GiftCategory category;
    private Authentication guest;

    @BeforeAll
    void prepareInvitation() {
        event = events.saveAndFlush(Event.builder().id(UUID.randomUUID()).title("Test wedding")
                .eventDate(Instant.parse("2027-11-20T18:00:00Z"))
                .ceremonyLocation("Venue").ceremonyMapsUrl("https://www.google.com/maps")
                .rsvpDeadline(LocalDate.of(2027, 10, 23)).createdAt(Instant.now()).build());
        category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
    }

    @BeforeEach
    void prepareGroup() {
        jdbc.update("update gift_order set next_reconcile_at = now() + interval '1 day'");
        String code = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        InviteGroup group = groups.saveAndFlush(InviteGroup.builder().id(UUID.randomUUID()).event(event)
                .groupName("Family").inviteCode(code).createdAt(Instant.now()).build());
        guest = UsernamePasswordAuthenticationToken.authenticated(
                new GuestIdentity(group.getId(), event.getId(), 0), null, createAuthorityList("ROLE_GUEST"));
    }

    @Test
    void quotesFeesAndRejectsUnacceptedTotalWithoutReservingStock() throws Exception {
        Gift gift = saveGift(true, 1);
        when(mercadoPago.isConfigured()).thenReturn(true);

        mvc.perform(get(ROUTE + "/quotes").with(authentication(guest)).param("giftId", gift.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.options.length()").value(2))
                .andExpect(jsonPath("$.options[?(@.method == 'CREDIT_CARD')].giftAmount").value(149.90))
                .andExpect(jsonPath("$.options[?(@.method == 'CREDIT_CARD')].totalAmount").value(157.79))
                .andExpect(jsonPath("$.options[?(@.method == 'PIX')].feeAmount").value(1.52))
                .andExpect(jsonPath("$.options[?(@.method == 'PIX')].totalAmount").value(151.42));

        mvc.perform(post(ROUTE).with(authentication(guest)).with(csrf())
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content(body(gift.getId()).replace("157.79", "149.90")))
                .andExpect(status().isConflict());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void reservesOnceAndReusesCheckoutOnRetry() throws Exception {
        Gift gift = saveGift(true, 1);
        UUID key = UUID.randomUUID();
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(UUID.class), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD))).thenReturn(gatewayOrder());

        String firstResponse = checkout(gift.getId(), key).andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.orderId").isString())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.checkoutUrl").value(CHECKOUT_URL))
                .andExpect(jsonPath("$.expiresAt").isString())
                .andReturn().getResponse().getContentAsString();
        assertThat(jdbc.queryForObject("""
                select extract(epoch from (o.expires_at - o.created_at))::bigint
                from gift_order o join gift_order_item i on i.order_id = o.id
                where i.gift_id = ?
                """, Long.class, gift.getId())).isEqualTo(3600L);
        String retryResponse = checkout(gift.getId(), key).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertThat(retryResponse).isEqualTo(firstResponse);
        assertThat(checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).isEqualTo(firstResponse);
        checkout(saveGift(true, 1).getId(), key).andExpect(status().isConflict());
        verify(mercadoPago).createCheckout(any(UUID.class), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD));
    }

    @Test
    void limitsNewRetryKeysPerOrderAndFamilyAndPreservesPreviouslyAcceptedKeys() throws Exception {
        Gift gift = saveGift(true, 2);
        openGift(gift);
        UUID first = UUID.randomUUID();
        checkout(gift.getId(), first).andExpect(status().isCreated());
        for (int index = 0; index < 4; index++) {
            checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isCreated());
        }
        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("gift_checkout_retry_limit"));
        checkout(gift.getId(), first).andExpect(status().isCreated());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);

        Gift secondGift = saveGift(true, 1);
        openGift(secondGift);
        for (int index = 0; index < 4; index++) {
            checkout(secondGift.getId(), UUID.randomUUID()).andExpect(status().isCreated());
        }
        Gift thirdGift = saveGift(true, 1);
        openGift(thirdGift);
        for (int index = 0; index < 3; index++) {
            checkout(thirdGift.getId(), UUID.randomUUID()).andExpect(status().isCreated());
        }
        checkout(thirdGift.getId(), UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("gift_checkout_retry_limit"));
    }

    @Test
    void resumedCheckoutKeyStaysBoundAfterOrderIsPaid() throws Exception {
        Gift gift = saveGift(true, 2);
        MercadoPagoOrderResponse remote = openGift(gift);
        UUID resumedKey = UUID.randomUUID();
        checkout(gift.getId(), resumedKey).andExpect(status().isCreated());

        remote.setStatus("processed");
        remote.setStatusDetail("accredited");
        when(mercadoPago.getOrder(remote.getId())).thenReturn(remote);
        jdbc.update("update gift_order set next_reconcile_at = now() where id = "
                + "(select order_id from payment where id = ?)", UUID.fromString(remote.getExternalReference()));
        mvc.perform(get("/api/guest/gifts").with(authentication(guest))).andExpect(status().isOk());
        assertThat(localStatus(gift)).isEqualTo("PAID");

        checkout(gift.getId(), resumedKey).andExpect(status().isConflict());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
        verify(mercadoPago).createCheckout(any(UUID.class), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD));
    }

    @Test
    void attributesCheckoutOnlyToMembersOfTheSignedInFamily() throws Exception {
        Gift gift = saveGift(true, 1);
        UUID key = UUID.randomUUID();
        UUID groupId = ((GuestIdentity) guest.getPrincipal()).getGroupId();
        UUID donorId = UUID.randomUUID();
        UUID foreignDonorId = UUID.randomUUID();
        InviteGroup other = groups.saveAndFlush(InviteGroup.builder().id(UUID.randomUUID()).event(event)
                .groupName("Other family").inviteCode("R7T8Y9").createdAt(Instant.now()).build());
        jdbc.update("insert into guest (id, group_id, name, is_child, rsvp_status) values (?, ?, ?, false, 'pending')",
                donorId, groupId, "Donor");
        jdbc.update("insert into guest (id, group_id, name, is_child, rsvp_status) values (?, ?, ?, false, 'pending')",
                foreignDonorId, other.getId(), "Other donor");
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(UUID.class), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenReturn(gatewayOrder());

        checkout(gift.getId(), key, foreignDonorId).andExpect(status().isNotFound());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
        checkout(gift.getId(), key, donorId).andExpect(status().isCreated());
        checkout(gift.getId(), key, donorId).andExpect(status().isCreated());
        checkout(gift.getId(), key).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("select donor_guest_id from gift_order where group_id = ? and request_id = ?",
                UUID.class, groupId, key)).isEqualTo(donorId);
        verify(mercadoPago).createCheckout(any(UUID.class), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD));
    }

    @Test
    void releasesStockAfterProviderRejectionAndAllowsANewAttempt() throws Exception {
        Gift gift = saveGift(true, 1);
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(UUID.class), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenThrow(new MercadoPagoCheckoutException.Rejected())
                .thenReturn(gatewayOrder());

        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("checkout_rejected"));
        assertThat(localStatus(gift)).isEqualTo("CANCELED");
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isCreated());
    }

    @Test
    void retriesProviderFailureWithSamePaymentReference() throws Exception {
        Gift gift = saveGift(true, 2);
        UUID key = UUID.randomUUID();
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(UUID.class), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenThrow(new MercadoPagoCheckoutException("Temporary failure"))
                .thenReturn(gatewayOrder());

        checkout(gift.getId(), key).andExpect(status().isBadGateway());
        checkout(gift.getId(), key).andExpect(status().isCreated());

        ArgumentCaptor<UUID> reference = ArgumentCaptor.forClass(UUID.class);
        verify(mercadoPago, times(2)).createCheckout(reference.capture(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD));
        assertThat(reference.getAllValues()).hasSize(2).containsOnly(reference.getValue());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void refusesInactiveGiftAndDoesNotReserveWhenCheckoutIsUnconfigured() throws Exception {
        Gift inactive = saveGift(false, 1);
        Gift active = saveGift(true, 1);
        when(mercadoPago.isConfigured()).thenReturn(true);

        checkout(inactive.getId(), UUID.randomUUID()).andExpect(status().isNotFound());
        when(mercadoPago.isConfigured()).thenReturn(false);
        checkout(active.getId(), UUID.randomUUID()).andExpect(status().isServiceUnavailable());
        assertThat(gifts.findById(active.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void requiresGuestSessionCsrfAndIdempotencyKey() throws Exception {
        Gift gift = saveGift(true, 1);
        mvc.perform(post(ROUTE).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(ROUTE).with(authentication(guest))).andExpect(status().isForbidden());
        mvc.perform(post(ROUTE).with(authentication(guest)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body(gift.getId())))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mercadoPago);
    }

    @Test
    void opensPixCheckoutUsingTheQuotedAmount() throws Exception {
        Gift gift = saveGift(true, 1);
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(), eq(gift.getName()), eq(PIX_TOTAL), eq(GiftPaymentMethod.PIX)))
                .thenReturn(gatewayOrder());

        String pix = body(gift.getId()).replace("CREDIT_CARD", "PIX");
        mvc.perform(post(ROUTE).with(authentication(guest)).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                        .content(pix))
                .andExpect(status().isConflict());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);

        mvc.perform(post(ROUTE).with(authentication(guest)).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                        .content(pix.replace("157.79", "151.42")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.checkoutUrl").value(CHECKOUT_URL));
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void reconcilesApprovedOrderAndListsTheGiftAsReceived(int quantity) throws Exception {
        Gift gift = saveGift(true, quantity);
        MercadoPagoOrderResponse remote = openGift(gift);
        remote.setStatus("processed");
        remote.setStatusDetail("accredited");
        when(mercadoPago.getOrder(remote.getId())).thenReturn(remote);
        jdbc.update("update gift_order set next_reconcile_at = now() + interval '1 day' "
                + "where id not in (select order_id from gift_order_item where gift_id = ?)", gift.getId());

        mvc.perform(get("/api/guest/gifts").with(authentication(guest))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + gift.getId() + "')].received").value(true))
                .andExpect(jsonPath("$[?(@.id == '" + gift.getId() + "')].availableQuantity").value(quantity - 1));
        assertThat(localStatus(gift)).isEqualTo("PAID");
    }

    @Test
    void keepsExpiredReservationDuringProcessingOrGatewayFailure() throws Exception {
        Gift gift = saveGift(true, 1);
        MercadoPagoOrderResponse remote = openGift(gift);
        expire(gift);
        remote.setStatus("processing");
        when(mercadoPago.getOrder(remote.getId())).thenReturn(remote)
                .thenThrow(new MercadoPagoCheckoutException("Temporary failure"));

        quotes(gift).andExpect(jsonPath("$.available").value(false));
        expire(gift);
        quotes(gift).andExpect(jsonPath("$.available").value(false));
        assertThat(localStatus(gift)).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void restoresExpiredReservationWithoutCheckoutOnlyAfterSearchingItsReference() throws Exception {
        Gift gift = saveGift(true, 1);
        when(mercadoPago.isConfigured()).thenReturn(true);
        MercadoPagoOrderResponse remote = gatewayOrder();
        when(mercadoPago.createCheckout(any(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenAnswer(call -> {
                    remote.setExternalReference(call.getArgument(0, UUID.class).toString());
                    throw new MercadoPagoCheckoutException("Temporary failure");
                });
        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isBadGateway());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isZero();
        expire(gift);
        when(mercadoPago.findOrderByReference(any(), any())).thenReturn(Optional.empty());

        quotes(gift).andExpect(jsonPath("$.available").value(true));
        assertThat(localStatus(gift)).isEqualTo("CANCELED");
        verify(mercadoPago).findOrderByReference(any(), any());

        remote.setTotalAmount(CARD_TOTAL);
        remote.setStatus("processed");
        remote.setStatusDetail("accredited");
        when(mercadoPago.findOrderByReference(any(), any())).thenReturn(Optional.of(remote));
        jdbc.update("update gift_order set next_reconcile_at = now() where id = "
                + "(select order_id from payment where id = ?)", UUID.fromString(remote.getExternalReference()));
        assertThat(reconciliation.runBackground()).isTrue();
        mvc.perform(get(ROUTE + "/payment-review").with(authentication(guest)))
                .andExpect(jsonPath("$.paymentUnderReview").value(true));
        assertThat(localStatus(gift)).isEqualTo("CANCELED");
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void externalReconciliationReportsUnavailableWhenProviderIsNotConfigured() throws Exception {
        mvc.perform(post(RECONCILE).header("X-Reconciliation-Token", "checkout-worker-test-token"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void externalWorkerRecordsLatePaymentAndClearsReviewOnRefundWithoutRestoringStockAgain() throws Exception {
        Gift gift = saveGift(true, 1);
        MercadoPagoOrderResponse remote = openGift(gift);
        when(mercadoPago.getOrder(remote.getId())).thenReturn(remote);
        expire(gift);
        remote.setStatus("canceled");
        quotes(gift);
        assertThat(localStatus(gift)).isEqualTo("CANCELED");

        remote.setStatus("processed");
        remote.setStatusDetail("accredited");
        notifyOrder(remote.getId(), "late-payment").andExpect(status().isOk());
        mvc.perform(post(RECONCILE)).andExpect(status().isUnauthorized());
        mvc.perform(get(ROUTE + "/payment-review").with(authentication(guest)))
                .andExpect(jsonPath("$.paymentUnderReview").value(false));

        mvc.perform(post(RECONCILE).header("X-Reconciliation-Token", "checkout-worker-test-token"))
                .andExpect(status().isNoContent());
        mvc.perform(get(ROUTE + "/payment-review").with(authentication(guest)))
                .andExpect(jsonPath("$.paymentUnderReview").value(true));
        assertThat(localStatus(gift)).isEqualTo("CANCELED");
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);

        remote.setStatus("refunded");
        jdbc.update("update gift_order set next_reconcile_at = null where id = "
                + "(select order_id from payment where id = ?)", UUID.fromString(remote.getExternalReference()));
        mvc.perform(post(RECONCILE).header("X-Reconciliation-Token", "checkout-worker-test-token"))
                .andExpect(status().isNoContent());
        mvc.perform(get(ROUTE + "/payment-review").with(authentication(guest)))
                .andExpect(jsonPath("$.paymentUnderReview").value(false));
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void signedNotificationReconcilesApprovalAndOnlyAFullRefundRestoresStock() throws Exception {
        Gift gift = saveGift(true, 1);
        MercadoPagoOrderResponse remote = openGift(gift);
        remote.setStatus("processed");
        remote.setStatusDetail("accredited");
        when(mercadoPago.getOrder(remote.getId())).thenReturn(remote);
        mvc.perform(post(WEBHOOK).param("data.id", remote.getId()).header("x-request-id", "request-1")
                        .header("x-signature", "ts=1796356800,v1=" + "0".repeat(64)))
                .andExpect(status().isUnauthorized());
        assertThat(localStatus(gift)).isEqualTo("AWAITING_PAYMENT");

        notifyOrder(remote.getId(), "approval").andExpect(status().isOk());
        notifyOrder(remote.getId(), "approval").andExpect(status().isOk());
        assertThat(localStatus(gift)).isEqualTo("AWAITING_PAYMENT");
        assertThat(jdbc.queryForObject("select count(*) from mercado_pago_notification where gateway_order_id = ?",
                Integer.class, remote.getId())).isEqualTo(1);
        reconciliation.runBackground();
        assertThat(localStatus(gift)).isEqualTo("PAID");

        remote.setStatusDetail("partially_refunded");
        var refund = new MercadoPagoOrderResponse.Refund();
        refund.setId("partial-refund-1");
        refund.setStatus("processed");
        refund.setAmount(new BigDecimal("12.34"));
        var transactions = new MercadoPagoOrderResponse.Transactions();
        transactions.setRefunds(java.util.List.of(refund, refund));
        remote.setTransactions(transactions);
        notifyOrder(remote.getId(), "partial-refund").andExpect(status().isOk());
        reconciliation.runBackground();
        assertThat(localStatus(gift)).isEqualTo("PAID");
        UUID paymentId = UUID.fromString(remote.getExternalReference());
        assertThat(jdbc.queryForObject("select partial_refund_amount from gift_order where id = "
                + "(select order_id from payment where id = ?)", BigDecimal.class, paymentId))
                .isEqualByComparingTo("12.34");
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isZero();

        remote.setStatus("charged_back");
        remote.setStatusDetail("in_process");
        notifyOrder(remote.getId(), "chargeback").andExpect(status().isOk());
        reconciliation.runBackground();
        assertThat(jdbc.queryForObject("select payment_adjustment from gift_order where id = "
                + "(select order_id from payment where id = ?)", String.class, paymentId))
                .isEqualTo("CHARGEBACK_REVIEW");
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isZero();

        remote.setStatus("refunded");
        notifyOrder(remote.getId(), "refund").andExpect(status().isOk());
        notifyOrder(remote.getId(), "refund").andExpect(status().isOk());
        reconciliation.runBackground();
        assertThat(localStatus(gift)).isEqualTo("REFUNDED");
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
        mvc.perform(get("/api/guest/gifts").with(authentication(guest))).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + gift.getId() + "')].received").value(false));
    }

    @Test
    void recoveredPaymentKeepsItsRemoteIdAndProcessesTheRefund() throws Exception {
        Gift gift = saveGift(true, 1);
        MercadoPagoOrderResponse remote = gatewayOrder();
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenAnswer(call -> {
                    remote.setExternalReference(call.getArgument(0, UUID.class).toString());
                    throw new MercadoPagoCheckoutException("Temporary failure");
                });
        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isBadGateway());
        expire(gift);
        remote.setCheckoutUrl(null);
        remote.setTotalAmount(CARD_TOTAL);
        remote.setStatus("processed");
        remote.setStatusDetail("accredited");
        when(mercadoPago.findOrderByReference(any(), any())).thenReturn(Optional.of(remote));

        quotes(gift);
        assertThat(localStatus(gift)).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("select gateway_order_id from payment where id = ?", String.class,
                UUID.fromString(remote.getExternalReference()))).isEqualTo(remote.getId());

        remote.setStatus("refunded");
        when(mercadoPago.getOrder(remote.getId())).thenReturn(remote);
        notifyOrder(remote.getId(), "recovered-refund").andExpect(status().isOk());
        reconciliation.runBackground();
        assertThat(localStatus(gift)).isEqualTo("REFUNDED");
    }

    @Test
    void retainsAnEarlyNotificationUntilTheRemoteOrderCanBeLinked() throws Exception {
        Gift gift = saveGift(true, 1);
        MercadoPagoOrderResponse remote = openGift(gift);
        UUID paymentId = UUID.fromString(remote.getExternalReference());
        jdbc.update("update payment set gateway_order_id = null, checkout_url = null where id = ?", paymentId);
        remote.setStatus("processed");
        remote.setStatusDetail("accredited");
        when(mercadoPago.getOrder(remote.getId()))
                .thenThrow(new MercadoPagoCheckoutException("Temporary failure"))
                .thenReturn(remote);

        notifyOrder(remote.getId(), "early-approval").andExpect(status().isOk());
        reconciliation.runBackground();
        assertThat(localStatus(gift)).isEqualTo("AWAITING_PAYMENT");
        assertThat(jdbc.queryForObject("""
                select count(*) from mercado_pago_notification
                where gateway_order_id = ? and processed_at is null and attempts = 1
                """, Integer.class, remote.getId())).isEqualTo(1);
        jdbc.update("update mercado_pago_notification set next_attempt_at = now() where gateway_order_id = ?",
                remote.getId());

        reconciliation.runBackground();
        assertThat(localStatus(gift)).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("select gateway_order_id from payment where id = ?", String.class, paymentId))
                .isEqualTo(remote.getId());
    }

    @Test
    void keepsTheReservationWhenAnAlreadyLinkedCheckoutUrlCannotBeRecovered() throws Exception {
        Gift gift = saveGift(true, 1);
        MercadoPagoOrderResponse remote = openGift(gift);
        UUID paymentId = UUID.fromString(remote.getExternalReference());
        jdbc.update("update payment set checkout_url = null where id = ?", paymentId);
        when(mercadoPago.createCheckout(eq(paymentId), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenThrow(new MercadoPagoCheckoutException.Rejected());

        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").doesNotExist());
        assertThat(localStatus(gift)).isEqualTo("AWAITING_PAYMENT");
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isZero();
    }

    @Test
    void limitsOpenCheckoutsAcrossDifferentGifts() throws Exception {
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(), any(), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenAnswer(call -> gatewayOrder());
        for (int count = 0; count < 3; count++) {
            checkout(saveGift(true, 1).getId(), UUID.randomUUID()).andExpect(status().isCreated());
        }
        Gift extra = saveGift(true, 1);
        checkout(extra.getId(), UUID.randomUUID()).andExpect(status().isConflict());
        assertThat(gifts.findById(extra.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void twoConcurrentRetriesWithTheSameKeyOpenOnlyOneGatewayCheckout() throws Exception {
        Gift gift = saveGift(true, 1);
        UUID key = UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenReturn(gatewayOrder());

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<String> retry = () -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return checkout(gift.getId(), key).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            };
            var first = pool.submit(retry);
            var second = pool.submit(retry);
            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(second.get(10, TimeUnit.SECONDS));
        }
        verify(mercadoPago).createCheckout(any(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD));
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isZero();
    }

    @Test
    void cancelsExpiredRetryableOrderBeforeRestoringStockOnlyOnce() throws Exception {
        Gift gift = saveGift(true, 1);
        MercadoPagoOrderResponse remote = openGift(gift);
        expire(gift);
        remote.setStatus("action_required");
        MercadoPagoOrderResponse canceled = new MercadoPagoOrderResponse();
        canceled.setId(remote.getId());
        canceled.setExternalReference(remote.getExternalReference());
        canceled.setTotalAmount(CARD_TOTAL);
        canceled.setStatus("canceled");
        when(mercadoPago.getOrder(remote.getId())).thenReturn(remote);
        when(mercadoPago.cancelOrder(remote.getId())).thenReturn(canceled);

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> quotes(gift).andReturn().getResponse().getStatus());
            var second = pool.submit(() -> quotes(gift).andReturn().getResponse().getStatus());
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        }
        quotes(gift).andExpect(jsonPath("$.available").value(true));
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
        assertThat(localStatus(gift)).isEqualTo("CANCELED");
        verify(mercadoPago).cancelOrder(remote.getId());
    }

    @Test
    void differentInviteGroupsCannotBuyTheSameLastUnitConcurrently() throws Exception {
        Gift gift = saveGift(true, 1);
        InviteGroup otherGroup = groups.saveAndFlush(InviteGroup.builder().id(UUID.randomUUID()).event(event)
                .groupName("Other family").inviteCode("A1B2D4").createdAt(Instant.now()).build());
        Authentication otherGuest = UsernamePasswordAuthenticationToken.authenticated(
                new GuestIdentity(otherGroup.getId(), event.getId(), 0), null, createAuthorityList("ROLE_GUEST"));
        CountDownLatch providerStarted = new CountDownLatch(1);
        CountDownLatch finishProvider = new CountDownLatch(1);
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenAnswer(call -> {
                    providerStarted.countDown();
                    assertThat(finishProvider.await(10, TimeUnit.SECONDS)).isTrue();
                    return gatewayOrder();
                });

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> checkout(gift.getId(), UUID.randomUUID()).andReturn().getResponse().getStatus());
            try {
                assertThat(providerStarted.await(10, TimeUnit.SECONDS)).isTrue();
                var second = pool.submit(() -> mvc.perform(post(ROUTE).with(authentication(otherGuest)).with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(gift.getId()))).andReturn().getResponse().getStatus());
                assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(409);
            } finally {
                finishProvider.countDown();
            }
            assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo(201);
        }
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isZero();
        verify(mercadoPago).createCheckout(any(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD));
    }

    private MercadoPagoOrderResponse openGift(Gift gift) throws Exception {
        MercadoPagoOrderResponse remote = gatewayOrder();
        AtomicReference<UUID> reference = new AtomicReference<>();
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(), eq(gift.getName()), eq(CARD_TOTAL), eq(GiftPaymentMethod.CREDIT_CARD)))
                .thenAnswer(call -> {
                    reference.set(call.getArgument(0));
                    return remote;
                });
        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isCreated());
        remote.setExternalReference(reference.get().toString());
        remote.setTotalAmount(CARD_TOTAL);
        return remote;
    }

    private void expire(Gift gift) {
        jdbc.update("update gift_order set created_at = now() - interval '2 days', "
                + "expires_at = now() - interval '1 day', next_reconcile_at = null "
                + "where id in (select order_id from gift_order_item where gift_id = ?)", gift.getId());
    }

    private String localStatus(Gift gift) {
        return jdbc.queryForObject("select status from gift_order where id in "
                + "(select order_id from gift_order_item where gift_id = ?)", String.class, gift.getId());
    }

    private ResultActions quotes(Gift gift) throws Exception {
        return mvc.perform(get(ROUTE + "/quotes").with(authentication(guest)).param("giftId", gift.getId().toString()))
                .andExpect(status().isOk());
    }

    private ResultActions notifyOrder(String orderId, String requestId) throws Exception {
        String timestamp = "1796356800";
        String manifest = "id:" + orderId.toLowerCase(Locale.ROOT) + ";request-id:" + requestId + ";ts:" + timestamp + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("checkout-test-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hash = HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));
        return mvc.perform(post(WEBHOOK).param("data.id", orderId).header("x-request-id", requestId)
                .header("x-signature", "ts=" + timestamp + ",v1=" + hash));
    }

    private ResultActions checkout(UUID giftId, UUID key) throws Exception {
        return checkout(giftId, key, null);
    }

    private ResultActions checkout(UUID giftId, UUID key, UUID donorId) throws Exception {
        String request = donorId == null ? body(giftId) : body(giftId).replace("}", ",\"donorGuestId\":\"" + donorId + "\"}");
        return mvc.perform(post(ROUTE).with(authentication(guest)).with(csrf())
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(request));
    }

    private String body(UUID giftId) {
        return """
                {"giftId":"%s","method":"CREDIT_CARD","expectedTotal":157.79}
                """.formatted(giftId);
    }

    private Gift saveGift(boolean active, int quantity) {
        UUID id = UUID.randomUUID();
        return gifts.saveAndFlush(Gift.builder().id(id).event(event).category(category).name("Gift " + id)
                .price(PRICE).active(active).availableQuantity(quantity).totalQuantity(quantity).build());
    }

    private MercadoPagoOrderResponse gatewayOrder() {
        MercadoPagoOrderResponse response = new MercadoPagoOrderResponse();
        response.setId("ORDTST" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT));
        response.setCheckoutUrl(URI.create(CHECKOUT_URL));
        return response;
    }
}
