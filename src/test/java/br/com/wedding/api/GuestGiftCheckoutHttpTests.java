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
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"spring.flyway.enabled=true", "app.mercado-pago.pix-fee-percent=1", "app.mercado-pago.credit-card-fee-percent=5"})
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GuestGiftCheckoutHttpTests {

    private static final String ROUTE = "/api/guest/gift-orders";
    private static final String CHECKOUT_URL = "https://www.mercadopago.com.br/checkout/example";
    private static final BigDecimal PRICE = new BigDecimal("149.90");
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
        InviteGroup group = groups.saveAndFlush(InviteGroup.builder().id(UUID.randomUUID()).event(event)
                .groupName("Family").inviteCode("A1B2C3").createdAt(Instant.now()).build());
        guest = UsernamePasswordAuthenticationToken.authenticated(
                new GuestIdentity(group.getId(), event.getId()), null, createAuthorityList("ROLE_GUEST"));
    }

    @Test
    void quotesFeesAndRejectsUnacceptedTotalWithoutReservingStock() throws Exception {
        Gift gift = saveGift(true, 1);
        when(mercadoPago.isConfigured()).thenReturn(true);

        mvc.perform(get(ROUTE + "/quotes").with(authentication(guest)).param("giftId", gift.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.options[0].method").value("PIX"))
                .andExpect(jsonPath("$.options[0].giftAmount").value(149.90))
                .andExpect(jsonPath("$.options[0].feeAmount").value(1.52))
                .andExpect(jsonPath("$.options[0].totalAmount").value(151.42))
                .andExpect(jsonPath("$.options[1].method").value("CREDIT_CARD"))
                .andExpect(jsonPath("$.options[1].totalAmount").value(157.79));

        mvc.perform(post(ROUTE).with(authentication(guest)).with(csrf())
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content(body(gift.getId()).replace("151.42", "149.90")))
                .andExpect(status().isConflict());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void reservesOnceAndReusesCheckoutOnRetry() throws Exception {
        Gift gift = saveGift(true, 1);
        UUID key = UUID.randomUUID();
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(UUID.class), eq(gift.getName()), eq(PIX_TOTAL), eq(GiftPaymentMethod.PIX))).thenReturn(gatewayOrder());

        String firstResponse = checkout(gift.getId(), key).andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.orderId").isString())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.checkoutUrl").value(CHECKOUT_URL))
                .andExpect(jsonPath("$.expiresAt").isString())
                .andReturn().getResponse().getContentAsString();
        String retryResponse = checkout(gift.getId(), key).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertThat(retryResponse).isEqualTo(firstResponse);
        checkout(gift.getId(), UUID.randomUUID()).andExpect(status().isConflict());
        checkout(saveGift(true, 1).getId(), key).andExpect(status().isConflict());
        verify(mercadoPago).createCheckout(any(UUID.class), eq(gift.getName()), eq(PIX_TOTAL), eq(GiftPaymentMethod.PIX));
    }

    @Test
    void retriesProviderFailureWithSamePaymentReference() throws Exception {
        Gift gift = saveGift(true, 2);
        UUID key = UUID.randomUUID();
        when(mercadoPago.isConfigured()).thenReturn(true);
        when(mercadoPago.createCheckout(any(UUID.class), eq(gift.getName()), eq(PIX_TOTAL), eq(GiftPaymentMethod.PIX)))
                .thenThrow(new MercadoPagoCheckoutException("Temporary failure"))
                .thenReturn(gatewayOrder());

        checkout(gift.getId(), key).andExpect(status().isBadGateway());
        checkout(gift.getId(), key).andExpect(status().isCreated());

        ArgumentCaptor<UUID> reference = ArgumentCaptor.forClass(UUID.class);
        verify(mercadoPago, times(2)).createCheckout(reference.capture(), eq(gift.getName()), eq(PIX_TOTAL), eq(GiftPaymentMethod.PIX));
        assertThat(reference.getAllValues()).hasSize(2).containsOnly(reference.getValue());
        assertThat(gifts.findById(gift.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(1);
    }

    @Test
    void refusesInactiveGiftAndDoesNotReserveWhenCheckoutIsUnconfigured() throws Exception {
        Gift inactive = saveGift(false, 1);
        Gift active = saveGift(true, 1);
        when(mercadoPago.isConfigured()).thenReturn(true, false);

        checkout(inactive.getId(), UUID.randomUUID()).andExpect(status().isNotFound());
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

    private ResultActions checkout(UUID giftId, UUID key) throws Exception {
        return mvc.perform(post(ROUTE).with(authentication(guest)).with(csrf())
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body(giftId)));
    }

    private String body(UUID giftId) {
        return """
                {"giftId":"%s","method":"PIX","expectedTotal":151.42}
                """.formatted(giftId);
    }

    private Gift saveGift(boolean active, int quantity) {
        UUID id = UUID.randomUUID();
        return gifts.saveAndFlush(Gift.builder().id(id).event(event).category(category).name("Gift " + id)
                .price(PRICE).active(active).availableQuantity(quantity).totalQuantity(quantity).build());
    }

    private MercadoPagoOrderResponse gatewayOrder() {
        MercadoPagoOrderResponse response = new MercadoPagoOrderResponse();
        response.setId("ORDTST" + UUID.randomUUID());
        response.setCheckoutUrl(URI.create(CHECKOUT_URL));
        return response;
    }
}
