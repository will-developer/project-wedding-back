package br.com.wedding.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.hasItems;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import br.com.wedding.api.admin.AdminAccount;
import br.com.wedding.api.admin.AdminAccountRepository;
import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.gift.Gift;
import br.com.wedding.api.gift.GiftRepository;
import br.com.wedding.api.gift.category.GiftCategory;
import br.com.wedding.api.gift.category.GiftCategoryRepository;
import br.com.wedding.api.guest.Guest;
import br.com.wedding.api.guest.GuestRepository;
import br.com.wedding.api.guest.InviteGroup;
import br.com.wedding.api.guest.InviteGroupRepository;
import br.com.wedding.api.guest.RsvpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@Transactional
class AdminOverviewHttpTests {

    @Autowired private MockMvc mvc;
    @Autowired private AdminAccountRepository accounts;
    @Autowired private EventRepository events;
    @Autowired private InviteGroupRepository families;
    @Autowired private GuestRepository guests;
    @Autowired private GiftCategoryRepository categories;
    @Autowired private GiftRepository gifts;
    @Autowired private JdbcClient jdbc;

    private Event event;
    private InviteGroup family;
    private Gift gift;

    @BeforeEach
    void prepare() {
        accounts.saveAndFlush(new AdminAccount("overview-admin", "test-hash-placeholder", Instant.now()));
        event = event("Principal");
        family = family(event, "Família Silva", "A1B2C3");
        var category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Casa", 0));
        gift = gifts.saveAndFlush(Gift.builder().id(UUID.randomUUID()).event(event).category(category)
                 .name("Cafeteira").price(new BigDecimal("40.00")).totalQuantity(5)
                .availableQuantity(0).active(true).build());
    }

    @Test
    void requiresAnAdminSession() throws Exception {
        mvc.perform(get(route())).andExpect(status().isUnauthorized());
        mvc.perform(get(route() + "/report")).andExpect(status().isUnauthorized());
        mvc.perform(get(route() + "/payment-reviews")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "GUEST")
    void deniesGuests() throws Exception {
        mvc.perform(get(route())).andExpect(status().isForbidden());
        mvc.perform(get(route() + "/report")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "overview-admin", roles = "ADMIN")
    void paymentReviewQueueIncludesCasesBeyondTheOverviewPreview() throws Exception {
        for (int index = 0; index < 8; index++) {
            order(family, "CANCELED", true);
        }
        jdbc.sql("""
                update gift_order set late_payment_detected_at = created_at
                where group_id = :groupId
                """).param("groupId", family.getId()).update();

        mvc.perform(get(route() + "/payment-reviews").param("page", "1").param("size", "6"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.total").value(8))
                .andExpect(jsonPath("$.reviews.length()").value(2))
                .andExpect(jsonPath("$.reviews[0].familyName").value("Família Silva"))
                .andExpect(jsonPath("$.reviews[0].orderId").isNotEmpty());
    }

    @Test
    @WithMockUser(username = "overview-admin", roles = "ADMIN")
    void countsFamiliesWithoutMultiplyingOrdersByTheirMembers() throws Exception {
        UUID donor = member(family, "Ana", false, true, RsvpStatus.CONFIRMED);
        member(family, "Bia", true, false, RsvpStatus.PENDING);
        var pendingFamily = family(event, "Família Andrade", "A4B5C6");
        family(event, "Família sem pedido", "D1E2F3");
        order(family, "PAID", false, donor);
        order(family, "PAID", false, donor);
        order(family, "PAID", false);
        order(family, "AWAITING_PAYMENT", false);
        order(pendingFamily, "AWAITING_PAYMENT", true);
        order(pendingFamily, "REFUNDED", false);

        mvc.perform(get(route()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.attendance.invited").value(2))
                .andExpect(jsonPath("$.attendance.suppliers").value(1))
                .andExpect(jsonPath("$.attendance.confirmedSuppliers").value(1))
                .andExpect(jsonPath("$.attendance.families").value(3))
                .andExpect(jsonPath("$.attendance.partialReplies").value(1))
                .andExpect(jsonPath("$.contributions.familiesWithGift").value(1))
                .andExpect(jsonPath("$.contributions.familiesWithPendingOrder").value(1))
                .andExpect(jsonPath("$.contributions.paidOrders").value(3))
                .andExpect(jsonPath("$.contributions.identifiedDonors").value(1))
                .andExpect(jsonPath("$.contributions.paidOrdersWithoutDonor").value(1))
                .andExpect(jsonPath("$.contributions.paidOrderAmount").value(120))
                .andExpect(jsonPath("$.contributions.expiredReservations").value(1))
                .andExpect(jsonPath("$.inventory.reservedUnits").value(2))
                .andExpect(jsonPath("$.lowStock[0].available").value(0))
                .andExpect(jsonPath("$.attention[0].familyId").value(pendingFamily.getId().toString()));

        mvc.perform(get(route() + "/families").param("gift", "RECEIVED").param("rsvp", "PENDING")
                        .param("size", "1").param("search", "silva").param("supplierOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.families[0].paidOrderAmount").value(120))
                .andExpect(jsonPath("$.families[0].receivedUnits").value(3))
                .andExpect(jsonPath("$.families[0].suppliers").value(1))
                .andExpect(jsonPath("$.families[0].members").value(2));

        mvc.perform(get(route() + "/families").param("supplierOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));

        mvc.perform(get(route() + "/families/" + family.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders.length()").value(4))
                .andExpect(jsonPath("$.orders[*].donorName", hasItems("Ana")))
                .andExpect(jsonPath("$.orders[0].checkoutUrl").doesNotExist())
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.members[0].supplier").value(true))
                .andExpect(jsonPath("$.members[1].supplier").value(false));

        mvc.perform(get(route() + "/families/" + UUID.randomUUID()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/events/" + UUID.randomUUID() + "/overview"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "overview-admin", roles = "ADMIN")
    void protectsGiftOrdersAndDonorAttributionWhenRemovingInvitations() throws Exception {
        UUID donor = member(family, "Ana", false, true, RsvpStatus.CONFIRMED);
        member(family, "Bia", false, false, RsvpStatus.PENDING);
        order(family, "PAID", false, donor);
        String adminEvent = "/api/admin/events/" + event.getId();

        mvc.perform(delete(adminEvent + "/guests/" + donor).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITE_GUEST_HAS_ORDERS"));
        mvc.perform(delete(adminEvent + "/invite-groups/" + family.getId()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITE_GROUP_HAS_ORDERS"));
        mvc.perform(get(route() + "/families/" + family.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members.length()").value(2))
                .andExpect(jsonPath("$.orders[0].donorName").value("Ana"));
    }

    @Test
    @WithMockUser(username = "overview-admin", roles = "ADMIN")
    void exportsAllMatchingGroupsAndKeepsCollectiveGiftsSeparateFromDonors() throws Exception {
        UUID donor = member(family, "Ana", false, false, RsvpStatus.CONFIRMED);
        member(family, "Bia", false, true, RsvpStatus.PENDING);
        order(family, "PAID", false, donor);
        order(family, "PAID", false);
        order(family, "AWAITING_PAYMENT", false, donor);
        for (int index = 0; index < 12; index++) {
            family(event, "Grupo " + index, "GR%04d".formatted(index));
        }
        mvc.perform(get("/api/admin/events/" + UUID.randomUUID() + "/overview/report"))
                .andExpect(status().isNotFound());

        mvc.perform(get(route() + "/report"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.eventTitle").value("Principal"))
                .andExpect(jsonPath("$.families.length()").value(13))
                .andExpect(jsonPath("$.families[0].paidOrdersWithoutDonor").value(1))
                .andExpect(jsonPath("$.families[0].inviteCode").doesNotExist())
                .andExpect(jsonPath("$.people.length()").value(2))
                .andExpect(jsonPath("$.people[0].name").value("Ana"))
                .andExpect(jsonPath("$.people[0].rsvpStatus").value("confirmed"))
                .andExpect(jsonPath("$.people[0].paidOrders").value(1))
                .andExpect(jsonPath("$.people[1].paidOrders").value(0))
                .andExpect(jsonPath("$.people[1].supplier").value(true));

        mvc.perform(get(route() + "/report").param("supplierOnly", "true").param("rsvp", "PENDING").param("gift", "RECEIVED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.families.length()").value(1))
                .andExpect(jsonPath("$.people.length()").value(2));

        mvc.perform(get(route() + "/report").param("search", "sem resultados"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.families").isEmpty())
                .andExpect(jsonPath("$.people").isEmpty());
    }

    private String route() {
        return "/api/admin/events/" + event.getId() + "/overview";
    }

    private Event event(String title) {
        return events.saveAndFlush(Event.builder().id(UUID.randomUUID()).title(title)
                .eventDate(Instant.parse("2027-11-20T18:00:00Z"))
                .ceremonyLocation("Cerimônia").ceremonyMapsUrl("https://www.google.com/maps")
                .rsvpDeadline(LocalDate.of(2027, 10, 23)).createdAt(Instant.now()).build());
    }

    private InviteGroup family(Event owner, String name, String code) {
        return families.saveAndFlush(InviteGroup.builder().id(UUID.randomUUID()).event(owner)
                .groupName(name).inviteCode(code).createdAt(Instant.now()).build());
    }

    private UUID member(InviteGroup owner, String name, boolean child, boolean supplier, RsvpStatus status) {
        return guests.saveAndFlush(Guest.builder().id(UUID.randomUUID()).group(owner).name(name)
                .child(child).supplier(supplier).rsvpStatus(status).build()).getId();
    }

    private void order(InviteGroup owner, String status, boolean expired) {
        order(owner, status, expired, null);
    }

    private void order(InviteGroup owner, String status, boolean expired, UUID donorGuestId) {
        UUID id = UUID.randomUUID();
        OffsetDateTime created = OffsetDateTime.now().minusHours(2);
        jdbc.sql("""
                insert into gift_order (id, group_id, request_id, total_amount, status, payment_method, created_at, expires_at, donor_guest_id)
                values (:id, :groupId, :requestId, 40, :status, 'PIX', :created, :expires, :donor)
                """).param("id", id).param("groupId", owner.getId()).param("requestId", UUID.randomUUID())
                .param("status", status).param("created", created)
                .param("donor", donorGuestId)
                .param("expires", expired ? created.plusHours(1) : created.plusHours(3)).update();
        jdbc.sql("""
                insert into gift_order_item (id, order_id, gift_id, gift_name, quantity, unit_price)
                values (:id, :orderId, :giftId, 'Cafeteira', 1, 40)
                """).param("id", UUID.randomUUID()).param("orderId", id).param("giftId", gift.getId()).update();
    }
}
