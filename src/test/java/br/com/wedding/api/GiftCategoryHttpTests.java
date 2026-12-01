package br.com.wedding.api;

import static org.hamcrest.Matchers.hasSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import br.com.wedding.api.admin.AdminAccount;
import br.com.wedding.api.admin.AdminAccountRepository;
import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.gift.Gift;
import br.com.wedding.api.gift.GiftRepository;
import br.com.wedding.api.gift.category.GiftCategory;
import br.com.wedding.api.gift.category.GiftCategoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@Transactional
class GiftCategoryHttpTests {
    private static final String ROUTE = "/api/admin/events/{eventId}/gift-categories";
    private static final String REQUEST = """
            {"name":"  Kitchen  ","displayOrder":2}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private EventRepository events;
    @Autowired private AdminAccountRepository accounts;
    @Autowired private GiftCategoryRepository categories;
    @Autowired private GiftRepository gifts;
    private Event event;

    @BeforeEach
    void prepareEvent() {
        accounts.saveAndFlush(new AdminAccount("will", "test-hash-placeholder", Instant.now()));
        event = events.saveAndFlush(Event.builder().id(UUID.randomUUID()).title("Test wedding")
                .eventDate(Instant.parse("2027-11-20T18:00:00Z"))
                .ceremonyLocation("Venue").ceremonyMapsUrl("https://www.google.com/maps")
                .rsvpDeadline(LocalDate.of(2027, 10, 23)).createdAt(Instant.now()).build());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void createsAndListsCategoriesInDisplayOrder() throws Exception {
        categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Table", 1));
        mvc.perform(post(ROUTE, event.getId()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Kitchen"))
                .andExpect(jsonPath("$.displayOrder").value(2));
        mvc.perform(get(ROUTE, event.getId()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Table"))
                .andExpect(jsonPath("$[1].name").value("Kitchen"));
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void renamesAndReordersCategory() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Old", 0));
        mvc.perform(put(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(category.getId().toString()))
                .andExpect(jsonPath("$.name").value("Kitchen"))
                .andExpect(jsonPath("$.displayOrder").value(2));
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void duplicateNameIsCaseInsensitiveConflict() throws Exception {
        categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "kitchen", 0));
        mvc.perform(post(ROUTE, event.getId()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A gift category with this name already exists in this event."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"name\":\" \",\"displayOrder\":0}",
            "{\"name\":\"Kitchen\",\"displayOrder\":-1}"})
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsInvalidCategory(String payload) throws Exception {
        mvc.perform(post(ROUTE, event.getId()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsCategoryOutsideTheRequestedEvent() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        mvc.perform(put(ROUTE + "/{categoryId}", UUID.randomUUID(), category.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isNotFound());
        mvc.perform(get(ROUTE, UUID.randomUUID())).andExpect(status().isNotFound());
    }

    @Test
    void requiresAuthentication() throws Exception {
        mvc.perform(get(ROUTE, event.getId())).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "GUEST")
    void guestCannotManageCategories() throws Exception {
        mvc.perform(get(ROUTE, event.getId())).andExpect(status().isForbidden());
        mvc.perform(post(ROUTE, event.getId()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void requiresCsrfForWrites() throws Exception {
        mvc.perform(post(ROUTE, event.getId()).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void deletesOnlyTheRequestedEmptyCategory() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        GiftCategory other = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Table", 1));
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(categories.existsById(category.getId())).isFalse();
        assertThat(categories.existsById(other.getId())).isTrue();
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsDeletionWithLinkedGiftsEvenWhenInactiveOrUnavailable(boolean active) throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        Gift gift = gifts.saveAndFlush(Gift.builder().id(UUID.randomUUID()).event(event).category(category)
                .name("Stove").price(new BigDecimal("900.00"))
                .totalQuantity(1).availableQuantity(0).active(active).build());
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("The gifts in this category changed. Review the gift count before confirming deletion again."));
        assertThat(categories.existsById(category.getId())).isTrue();
        assertThat(gifts.findById(gift.getId())).get().extracting(item -> item.getCategory().getId())
                .isEqualTo(category.getId());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void cannotDeleteCategoryOutsideRequestedEvent() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        mvc.perform(delete(ROUTE + "/{categoryId}", UUID.randomUUID(), category.getId()).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(categories.existsById(category.getId())).isTrue();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void deletionRequiresCsrf() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()))
                .andExpect(status().isForbidden());
        assertThat(categories.existsById(category.getId())).isTrue();
    }

    @Test
    void deletionRequiresAuthentication() throws Exception {
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), UUID.randomUUID()).with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "GUEST")
    void guestCannotDeleteCategory() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf()))
                .andExpect(status().isForbidden());
        assertThat(categories.existsById(category.getId())).isTrue();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void previewsAndDeletesConfirmedGiftsOnlyInTheRequestedCategory() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        GiftCategory other = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Table", 1));
        Gift first = gift(category, true);
        Gift second = gift(category, false);
        Gift retained = gift(other, true);
        mvc.perform(get(ROUTE + "/{categoryId}/deletion-preview", event.getId(), category.getId()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.giftCount").value(2));
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf())
                        .param("expectedGiftCount", "2"))
                .andExpect(status().isNoContent());
        assertThat(categories.existsById(category.getId())).isFalse();
        assertThat(gifts.existsById(first.getId())).isFalse();
        assertThat(gifts.existsById(second.getId())).isFalse();
        assertThat(gifts.existsById(retained.getId())).isTrue();
        assertThat(categories.existsById(other.getId())).isTrue();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void requiresNewConfirmationWhenGiftCountChanges() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        gift(category, true);
        gift(category, false);
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf())
                        .param("expectedGiftCount", "1"))
                .andExpect(status().isConflict());
        assertThat(gifts.countByCategoryIdAndEventId(category.getId(), event.getId())).isEqualTo(2);
        assertThat(categories.existsById(category.getId())).isTrue();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void previewValidatesEventAndHandlesEmptyCategory() throws Exception {
        GiftCategory category = categories.saveAndFlush(new GiftCategory(UUID.randomUUID(), event, "Kitchen", 0));
        mvc.perform(get(ROUTE + "/{categoryId}/deletion-preview", event.getId(), category.getId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.giftCount").value(0));
        mvc.perform(get(ROUTE + "/{categoryId}/deletion-preview", UUID.randomUUID(), category.getId()))
                .andExpect(status().isNotFound());
        mvc.perform(delete(ROUTE + "/{categoryId}", event.getId(), category.getId()).with(csrf())
                        .param("expectedGiftCount", "-1"))
                .andExpect(status().isBadRequest());
        assertThat(categories.existsById(category.getId())).isTrue();
    }

    @Test
    @WithMockUser(roles = "GUEST")
    void guestCannotPreviewDeletion() throws Exception {
        mvc.perform(get(ROUTE + "/{categoryId}/deletion-preview", event.getId(), UUID.randomUUID()))
                .andExpect(status().isForbidden());
    }

    private Gift gift(GiftCategory category, boolean active) {
        return gifts.saveAndFlush(Gift.builder().id(UUID.randomUUID()).event(event).category(category)
                .name("Test gift").price(new BigDecimal("90.00"))
                .totalQuantity(1).availableQuantity(1).active(active).build());
    }
}
