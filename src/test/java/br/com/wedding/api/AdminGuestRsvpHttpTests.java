package br.com.wedding.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.core.authority.AuthorityUtils.createAuthorityList;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import br.com.wedding.api.admin.AdminAccount;
import br.com.wedding.api.admin.AdminAccountRepository;
import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.guest.Guest;
import br.com.wedding.api.guest.GuestRepository;
import br.com.wedding.api.guest.InviteGroup;
import br.com.wedding.api.guest.InviteGroupRepository;
import br.com.wedding.api.guest.RsvpStatus;
import br.com.wedding.api.guest.access.GuestIdentity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@Transactional
@WithMockUser(username = "will", roles = "ADMIN")
class AdminGuestRsvpHttpTests {

    private static final String ROUTE = "/api/admin/events/{eventId}/guests/{guestId}/rsvp";
    private static final String SUPPLIER_ROUTE = "/api/admin/events/{eventId}/guests/{guestId}/supplier";
    private static final Instant NOW = Instant.parse("2027-10-24T15:00:00Z");
    private static final Instant PREVIOUS_RESPONSE = Instant.parse("2027-10-23T15:00:00Z");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AdminAccountRepository accounts;
    @Autowired
    private EventRepository events;
    @Autowired
    private InviteGroupRepository groups;
    @Autowired
    private GuestRepository guests;
    @Autowired
    private EntityManager entityManager;
    @MockitoBean
    private Clock clock;

    private UUID eventId;
    private Guest guest;
    private Guest otherGuest;

    @BeforeEach
    void prepareAdminAndInvitation() {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneId.of("America/Sao_Paulo"));
        accounts.saveAndFlush(new AdminAccount("will", "test-hash-placeholder", NOW));
        Event event = saveEvent();
        eventId = event.getId();
        InviteGroup family = saveGroup(event, "A1B2C3");
        guest = saveGuest(family, "Test child", true);
        otherGuest = saveGuest(family, "Other guest", false);
    }

    @Test
    void changesSupplierWithoutChangingRsvpOrExposingTheFlagToGuests() throws Exception {
        guest.setRsvpStatus(RsvpStatus.CONFIRMED);
        guest.setRespondedAt(PREVIOUS_RESPONSE);
        guests.flush();

        mvc.perform(put(SUPPLIER_ROUTE, eventId, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isSupplier\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests[1].isSupplier").value(true))
                .andExpect(jsonPath("$.guests[1].rsvpStatus").value("confirmed"))
                .andExpect(jsonPath("$.guests[1].respondedAt").value(PREVIOUS_RESPONSE.toString()));

        guests.flush();
        entityManager.clear();
        Guest saved = guests.findById(guest.getId()).orElseThrow();
        assertThat(saved.isSupplier()).isTrue();
        var guestSession = UsernamePasswordAuthenticationToken.authenticated(
                new GuestIdentity(saved.getGroup().getId(), eventId, 0), null, createAuthorityList("ROLE_GUEST"));
        mvc.perform(get("/api/guest/invitation").with(authentication(guestSession)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests[1].isSupplier").doesNotExist());
        mvc.perform(put(SUPPLIER_ROUTE, eventId, guest.getId()).with(authentication(guestSession)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isSupplier\":false}"))
                .andExpect(status().isForbidden());

        mvc.perform(put(SUPPLIER_ROUTE, UUID.randomUUID(), guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isSupplier\":false}"))
                .andExpect(status().isNotFound());
        mvc.perform(put(SUPPLIER_ROUTE, eventId, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isSupplier\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests[1].isSupplier").value(false));
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED,false,declined", "DECLINED,true,confirmed", "PENDING,true,confirmed", "PENDING,false,declined"})
    void adminChangesAnswerAfterDeadlineAndPreservesGuestDetails(RsvpStatus previous, boolean attending,
            String expected) throws Exception {
        guest.setRsvpStatus(previous);
        guest.setRespondedAt(previous == RsvpStatus.PENDING ? null : PREVIOUS_RESPONSE);
        guests.flush();

        mvc.perform(put(ROUTE, eventId, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":" + attending + "}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.id").value(guest.getId().toString()))
                .andExpect(jsonPath("$.name").value("Test child"))
                .andExpect(jsonPath("$.isChild").value(true))
                .andExpect(jsonPath("$.rsvpStatus").value(expected))
                .andExpect(jsonPath("$.respondedAt").value(NOW.toString()));

        guests.flush();
        entityManager.clear();
        Guest saved = guests.findById(guest.getId()).orElseThrow();
        assertThat(saved.getRsvpStatus().getDatabaseValue()).isEqualTo(expected);
        assertThat(saved.getRespondedAt()).isEqualTo(NOW);
        assertThat(saved.getGroup().getId()).isEqualTo(guest.getGroup().getId());
        assertThat(guests.findById(otherGuest.getId()).orElseThrow().getRsvpStatus()).isEqualTo(RsvpStatus.PENDING);
        assertThat(guests.count()).isEqualTo(2);

        mvc.perform(get("/api/admin/events/{eventId}/invite-groups", eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].guests[1].rsvpStatus").value(expected));
        var guestSession = UsernamePasswordAuthenticationToken.authenticated(
                new GuestIdentity(saved.getGroup().getId(), eventId, 0), null, createAuthorityList("ROLE_GUEST"));
        mvc.perform(get("/api/guest/invitation").with(authentication(guestSession)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests[1].rsvpStatus").value(expected))
                .andExpect(jsonPath("$.guests[1].respondedAt").value(NOW.toString()));
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED,true", "DECLINED,false"})
    void repeatingSameAnswerPreservesOriginalResponseTime(RsvpStatus previous, boolean attending) throws Exception {
        guest.setRsvpStatus(previous);
        guest.setRespondedAt(PREVIOUS_RESPONSE);
        guests.flush();
        mvc.perform(put(ROUTE, eventId, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":" + attending + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.respondedAt").value(PREVIOUS_RESPONSE.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"attending\":null}", "{"})
    void rejectsMissingAnswerAndMalformedJson(String body) throws Exception {
        mvc.perform(put(ROUTE, eventId, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        assertUnchanged();
    }

    @Test
    void cannotUpdateGuestThroughAnotherEvent() throws Exception {
        UUID anotherEvent = UUID.randomUUID();
        mvc.perform(put(ROUTE, anotherEvent, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isNotFound());
        assertUnchanged();
    }

    @Test
    void unknownGuestIsNotFound() throws Exception {
        mvc.perform(put(ROUTE, eventId, UUID.randomUUID()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isNotFound());
        assertUnchanged();
    }

    @Test
    void rejectsMalformedIdentifiers() throws Exception {
        mvc.perform(put(ROUTE, "invalid", guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(ROUTE, eventId, "invalid").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isBadRequest());
        assertUnchanged();
    }

    @Test
    void rejectsMissingAndInvalidCsrf() throws Exception {
        mvc.perform(put(ROUTE, eventId, guest.getId())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(ROUTE, eventId, guest.getId()).with(csrf().useInvalidToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isForbidden());
        assertUnchanged();
    }

    @Test
    @WithAnonymousUser
    void requiresAuthentication() throws Exception {
        mvc.perform(put(ROUTE, eventId, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isUnauthorized());
        assertUnchanged();
    }

    @Test
    @WithMockUser(username = "guest", roles = "GUEST")
    void guestCannotUseAdminEndpoint() throws Exception {
        mvc.perform(put(ROUTE, eventId, guest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isForbidden());
        assertUnchanged();
    }

    private void assertUnchanged() {
        assertThat(guest.getRsvpStatus()).isEqualTo(RsvpStatus.PENDING);
        assertThat(guest.getRespondedAt()).isNull();
    }

    private Event saveEvent() {
        return events.saveAndFlush(Event.builder().id(UUID.randomUUID()).title("Test wedding")
                .eventDate(Instant.parse("2027-11-20T18:00:00Z")).ceremonyLocation("Venue")
                .ceremonyMapsUrl("https://www.google.com/maps")
                .rsvpDeadline(LocalDate.of(2027, 10, 23)).createdAt(PREVIOUS_RESPONSE).build());
    }

    private InviteGroup saveGroup(Event event, String code) {
        return groups.saveAndFlush(InviteGroup.builder().id(UUID.randomUUID()).event(event)
                .groupName("Test family").inviteCode(code).createdAt(PREVIOUS_RESPONSE).build());
    }

    private Guest saveGuest(InviteGroup group, String name, boolean child) {
        return guests.saveAndFlush(Guest.builder().id(UUID.randomUUID()).group(group).name(name).child(child)
                .rsvpStatus(RsvpStatus.PENDING).build());
    }
}
