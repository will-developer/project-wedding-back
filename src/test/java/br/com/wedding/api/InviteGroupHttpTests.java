package br.com.wedding.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.core.authority.AuthorityUtils.createAuthorityList;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import br.com.wedding.api.admin.AdminAccount;
import br.com.wedding.api.admin.AdminAccountRepository;
import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.guest.GuestRepository;
import br.com.wedding.api.guest.InviteGroupRepository;
import br.com.wedding.api.guest.access.GuestIdentity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.flyway.enabled=true")
@AutoConfigureMockMvc
@Transactional
class InviteGroupHttpTests {

    private static final String ROUTE = "/api/admin/events/{eventId}/invite-groups";
    private static final String UPDATE_ROUTE = ROUTE + "/{groupId}";
    private static final String UPDATE_REQUEST = """
            {"groupName":"  Updated family  ","notes":"  New note  "}
            """;
    private static final String REQUEST = """
            {
              "groupName": "  Test family  ",
              "notes": "One adult and one child",
              "guests": [
                {"name": "  Test adult  ", "isChild": false, "isSupplier": true},
                {"name": "Test child", "isChild": true}
              ]
            }
            """;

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

    private UUID eventId;

    @BeforeEach
    void prepareAdminAndEvent() {
        accounts.saveAndFlush(new AdminAccount("will", "test-hash-placeholder", Instant.now()));
        eventId = events.saveAndFlush(Event.builder()
                .id(UUID.randomUUID())
                .title("Test wedding")
                .eventDate(Instant.parse("2027-11-20T18:00:00Z"))
                .ceremonyLocation("Venue")
                .receptionLocation("Venue")
                .ceremonyMapsUrl("https://www.google.com/maps")
                .receptionMapsUrl("https://www.google.com/maps")
                .rsvpDeadline(LocalDate.of(2027, 10, 23))
                .createdAt(Instant.now())
                .build()).getId();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void listsFamiliesAndTheirGuestsInNameOrder() throws Exception {
        String zuluFamily = REQUEST.replace("Test family", "Zulu family")
                .replace("Test adult", "Zulu adult").replace("Test child", "Zulu child");
        String alphaFamily = REQUEST.replace("Test family", "Alpha family")
                .replace("Test adult", "Zoe adult").replace("Test child", "Ana child");
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(zuluFamily))
                .andExpect(status().isCreated());
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(alphaFamily))
                .andExpect(status().isCreated());

        mvc.perform(get(ROUTE, eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].groupName").value("Alpha family"))
                .andExpect(jsonPath("$[0].eventId").value(eventId.toString()))
                .andExpect(jsonPath("$[0].inviteCode").value(matchesPattern("[A-Z0-9]{6}")))
                .andExpect(jsonPath("$[0].guests.length()").value(2))
                .andExpect(jsonPath("$[0].guests[0].name").value("Ana child"))
                .andExpect(jsonPath("$[0].guests[0].isChild").value(true))
                .andExpect(jsonPath("$[0].guests[0].rsvpStatus").value("pending"))
                .andExpect(jsonPath("$[0].guests[1].name").value("Zoe adult"))
                .andExpect(jsonPath("$[1].groupName").value("Zulu family"))
                .andExpect(jsonPath("$[1].guests.length()").value(2))
                .andExpect(jsonPath("$[1].guests[0].name").value("Zulu adult"))
                .andExpect(jsonPath("$[1].guests[1].name").value("Zulu child"));
        assertThat(groups.count()).isEqualTo(2);
        assertThat(guests.count()).isEqualTo(4);
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void returnsEmptyListForEventWithoutFamilies() throws Exception {
        mvc.perform(get(ROUTE, eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void doesNotListFamiliesForMissingEvent() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isCreated());
        mvc.perform(get(ROUTE, UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("The event was not found."));
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsMalformedEventIdOnListing() throws Exception {
        mvc.perform(get(ROUTE, "invalid-id"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void requiresAuthenticationToList() throws Exception {
        mvc.perform(get(ROUTE, eventId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "will", roles = "GUEST")
    void requiresAdminRoleToList() throws Exception {
        mvc.perform(get(ROUTE, eventId))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void createsFamilyWithGuestsAndGeneratedCode() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.groupName").value("Test family"))
                .andExpect(jsonPath("$.inviteCode").value(matchesPattern("[A-Z0-9]{6}")))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.guests.length()").value(2))
                .andExpect(jsonPath("$.guests[0].name").value("Test adult"))
                .andExpect(jsonPath("$.guests[0].isChild").value(false))
                .andExpect(jsonPath("$.guests[0].isSupplier").value(true))
                .andExpect(jsonPath("$.guests[1].isChild").value(true))
                .andExpect(jsonPath("$.guests[1].isSupplier").value(false))
                .andExpect(jsonPath("$.guests[0].rsvpStatus").value("confirmed"))
                .andExpect(jsonPath("$.guests[0].respondedAt").isNotEmpty())
                .andExpect(jsonPath("$.guests[1].rsvpStatus").value("pending"));
        assertThat(groups.count()).isEqualTo(1);
        assertThat(guests.count()).isEqualTo(2);
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void createsSuppliersWithoutCodeAndKeepsTheirAttendanceEditable() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"groupName":"Fotografia","guests":[
                                  {"name":"Ana","isChild":false,"isSupplier":true},
                                  {"name":"Beatriz","isChild":false,"isSupplier":true}
                                ]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inviteCode").doesNotExist())
                .andExpect(jsonPath("$.guests[0].rsvpStatus").value("confirmed"))
                .andExpect(jsonPath("$.guests[1].rsvpStatus").value("confirmed"));

        var group = groups.findAllByEventIdOrderByGroupNameAscIdAsc(eventId).getFirst();
        assertThat(group.getInviteCode()).isNull();
        var member = guests.findAllByGroupIdOrderByNameAscIdAsc(group.getId()).getFirst();
        String guestRoute = "/api/admin/events/{eventId}/guests/{guestId}";
        mvc.perform(put(guestRoute + "/rsvp", eventId, member.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"attending\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rsvpStatus").value("declined"));
        mvc.perform(put(guestRoute + "/supplier", eventId, member.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isSupplier\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inviteCode").value(matchesPattern("[A-Z0-9]{6}")))
                .andExpect(jsonPath("$.guests[0].rsvpStatus").value("declined"));
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void revokesPreviousGuestSessionsAndCodeAfterSupplierConversion() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isCreated());
        var group = groups.findAllByEventIdOrderByGroupNameAscIdAsc(eventId).getFirst();
        String formerCode = group.getInviteCode();
        var regularGuest = guests.findAllByGroupIdOrderByNameAscIdAsc(group.getId()).stream()
                .filter(member -> !member.isSupplier()).findFirst().orElseThrow();
        var session = UsernamePasswordAuthenticationToken.authenticated(
                new GuestIdentity(group.getId(), eventId, group.getCredentialVersion()), null, createAuthorityList("ROLE_GUEST"));
        mvc.perform(get("/api/guest/invitation").with(authentication(session))).andExpect(status().isOk());

        String supplier = "/api/admin/events/{eventId}/guests/{guestId}/supplier";
        mvc.perform(put(supplier, eventId, regularGuest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isSupplier\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inviteCode").doesNotExist());
        assertThat(groups.findByInviteCode(formerCode)).isEmpty();
        assertThat(groups.isRevokedCode(formerCode)).isTrue();
        mvc.perform(get("/api/guest/invitation").with(authentication(session))).andExpect(status().isUnauthorized());

        mvc.perform(put(supplier, eventId, regularGuest.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"isSupplier\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.inviteCode").isNotEmpty());
        mvc.perform(get("/api/guest/invitation").with(authentication(session))).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void removesAnIndividualAndThenTheWholeGroup() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isCreated());
        var group = groups.findAllByEventIdOrderByGroupNameAscIdAsc(eventId).getFirst();
        var members = guests.findAllByGroupIdOrderByNameAscIdAsc(group.getId());
        String guestRoute = "/api/admin/events/{eventId}/guests/{guestId}";
        mvc.perform(delete(guestRoute, eventId, members.getLast().getId())).andExpect(status().isForbidden());
        mvc.perform(delete(guestRoute, UUID.randomUUID(), members.getLast().getId()).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(delete(guestRoute, eventId, members.getLast().getId()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests.length()").value(1))
                .andExpect(jsonPath("$.guests[0].isSupplier").value(true))
                .andExpect(jsonPath("$.inviteCode").doesNotExist());
        assertThat(guests.existsById(members.getLast().getId())).isFalse();
        mvc.perform(delete(guestRoute, eventId, members.getFirst().getId()).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITE_GROUP_LAST_MEMBER"));

        mvc.perform(delete(ROUTE + "/{groupId}", eventId, group.getId()).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(groups.existsById(group.getId())).isFalse();
        assertThat(guests.existsById(members.getFirst().getId())).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "'{\"groupName\":\" \",\"guests\":[{\"name\":\"Adult\",\"isChild\":false}]}',groupName",
            "'{\"groupName\":\"Family\",\"guests\":[]}',guests",
            "'{\"groupName\":\"Family\",\"guests\":[{\"name\":\"Adult\"}]}',guests[0].isChild",
            "'{\"groupName\":\"Family\",\"guests\":[{\"name\":\" \",\"isChild\":false}]}',guests[0].name"
    })
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsInvalidInputWithoutSaving(String body, String field) throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['" + field + "']").exists());
        assertThat(groups.count()).isZero();
        assertThat(guests.count()).isZero();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void updatesGroupDetailsWithoutChangingCodeOrGuestResponses() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isCreated());
        var group = groups.findAllByEventIdOrderByGroupNameAscIdAsc(eventId).getFirst();
        var guest = guests.findAllByGroupIdOrderByNameAscIdAsc(group.getId()).getFirst();
        mvc.perform(put("/api/admin/events/{eventId}/guests/{guestId}/rsvp", eventId, guest.getId())
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"attending\":true}"))
                .andExpect(status().isOk());

        mvc.perform(put(UPDATE_ROUTE, eventId, group.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupName").value("Updated family"))
                .andExpect(jsonPath("$.notes").value("New note"))
                .andExpect(jsonPath("$.inviteCode").value(group.getInviteCode()))
                .andExpect(jsonPath("$.guests.length()").value(2))
                .andExpect(jsonPath("$.guests[0].id").value(guest.getId().toString()))
                .andExpect(jsonPath("$.guests[0].rsvpStatus").value("confirmed"));

        mvc.perform(get(ROUTE, eventId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].groupName").value("Updated family"));
        assertThat(guests.count()).isEqualTo(2);
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsEditingGroupOutsideEventAndInvalidDetails() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isCreated());
        var group = groups.findAllByEventIdOrderByGroupNameAscIdAsc(eventId).getFirst();

        mvc.perform(put(UPDATE_ROUTE, UUID.randomUUID(), group.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_REQUEST))
                .andExpect(status().isNotFound());
        mvc.perform(put(UPDATE_ROUTE, eventId, group.getId()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"groupName\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.groupName").exists());
        assertThat(group.getGroupName()).isEqualTo("Test family");
    }

    @Test
    @WithMockUser(username = "will", roles = "GUEST")
    void requiresAdminRoleToEdit() throws Exception {
        mvc.perform(put(UPDATE_ROUTE, eventId, UUID.randomUUID()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_REQUEST))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsMissingEvent() throws Exception {
        mvc.perform(post(ROUTE, UUID.randomUUID()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("The event was not found."));
        assertThat(groups.count()).isZero();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void rejectsMalformedUuidAndJson() throws Exception {
        mvc.perform(post(ROUTE, "invalid-id").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isBadRequest());
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
        assertThat(groups.count()).isZero();
    }

    @Test
    void requiresAuthentication() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isUnauthorized());
        assertThat(groups.count()).isZero();
    }

    @Test
    @WithMockUser(username = "will", roles = "GUEST")
    void requiresAdminRole() throws Exception {
        mvc.perform(post(ROUTE, eventId).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isForbidden());
        assertThat(groups.count()).isZero();
    }

    @Test
    @WithMockUser(username = "will", roles = "ADMIN")
    void requiresCsrf() throws Exception {
        mvc.perform(post(ROUTE, eventId).contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isForbidden());
        assertThat(groups.count()).isZero();
    }
}
