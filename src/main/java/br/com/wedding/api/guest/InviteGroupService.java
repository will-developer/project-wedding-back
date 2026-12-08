package br.com.wedding.api.guest;

import static java.util.stream.Collectors.groupingBy;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.EventNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GuestNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.InviteGroupNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.InviteRemovalConflictException;
import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.guest.dto.CreateGuestRequest;
import br.com.wedding.api.guest.dto.CreateInviteGroupRequest;
import br.com.wedding.api.guest.dto.InviteGroupResponse;
import br.com.wedding.api.guest.dto.UpdateInviteGroupRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

@Service
@Validated
@RequiredArgsConstructor
public class InviteGroupService {

    private final EventRepository events;
    private final InviteGroupRepository groups;
    private final GuestRepository guests;
    private final InviteCodeGenerator codeGenerator;
    private final GuestResponseMapper guestResponses;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<InviteGroupResponse> list(@NotNull UUID eventId) {
        if (!events.existsById(eventId)) {
            throw new EventNotFoundException();
        }

        List<InviteGroup> eventGroups = groups.findAllByEventIdOrderByGroupNameAscIdAsc(eventId);
        if (eventGroups.isEmpty()) {
            return List.of();
        }

        Map<UUID, List<Guest>> guestsByGroup = guests.findAllByGroupEventIdOrderByNameAscIdAsc(eventId)
                .stream()
                .collect(groupingBy(guest -> guest.getGroup().getId()));

        return eventGroups.stream()
                .map(group -> toResponse(group, guestsByGroup.getOrDefault(group.getId(), List.of())))
                .toList();
    }

    @Transactional
    public InviteGroupResponse create(@NotNull UUID eventId, @NotNull @Valid CreateInviteGroupRequest request) {
        Event event = events.findById(eventId).orElseThrow(EventNotFoundException::new);
        InviteGroup group = createGroup(event, request);
        List<Guest> newGuests = request.getGuests().stream()
                .map(input -> toGuest(input, group, group.getCreatedAt()))
                .toList();
        List<Guest> savedGuests = guests.saveAll(newGuests);
        guests.flush();

        return toResponse(group, savedGuests);
    }

    @Transactional
    public InviteGroupResponse update(@NotNull UUID eventId, @NotNull UUID groupId,
            @NotNull @Valid UpdateInviteGroupRequest request) {
        InviteGroup group = groups.lockByIdAndEventId(groupId, eventId)
                .orElseThrow(InviteGroupNotFoundException::new);
        String notes = request.getNotes();
        group.updateDetails(request.getGroupName().strip(), notes == null || notes.isBlank() ? null : notes.strip());
        return toResponse(group, guests.findAllByGroupIdOrderByNameAscIdAsc(groupId));
    }

    @Transactional
    public InviteGroupResponse updateSupplier(@NotNull UUID eventId, @NotNull UUID guestId, boolean supplier) {
        InviteGroup group = lockGroupForGuest(eventId, guestId);
        List<Guest> members = guests.findAllByGroupIdOrderByNameAscIdAsc(group.getId());
        Guest guest = requireMember(members, guestId);
        guest.setSupplier(supplier);
        synchronizeInviteCode(group, members);
        return toResponse(group, members);
    }

    @Transactional
    public InviteGroupResponse rotateCode(@NotNull UUID eventId, @NotNull UUID groupId) {
        InviteGroup group = groups.lockByIdAndEventId(groupId, eventId).orElseThrow(InviteGroupNotFoundException::new);
        List<Guest> members = guests.findAllByGroupIdOrderByNameAscIdAsc(groupId);
        if (members.stream().anyMatch(member -> !member.isSupplier())) {
            retainRevokedCode(group);
            group.assignInviteCode(generateAvailableCode());
        }
        return toResponse(group, members);
    }

    @Transactional
    public void deleteGroup(@NotNull UUID eventId, @NotNull UUID groupId) {
        InviteGroup group = groups.lockByIdAndEventId(groupId, eventId)
                .orElseThrow(InviteGroupNotFoundException::new);
        if (groups.hasGiftOrders(groupId)) {
            throw new InviteRemovalConflictException("INVITE_GROUP_HAS_ORDERS",
                    "The invitation group has gift orders.");
        }
        guests.deleteAll(guests.findAllByGroupIdOrderByNameAscIdAsc(groupId));
        retainRevokedCode(group);
        groups.delete(group);
    }

    @Transactional
    public InviteGroupResponse deleteGuest(@NotNull UUID eventId, @NotNull UUID guestId) {
        InviteGroup group = lockGroupForGuest(eventId, guestId);
        List<Guest> members = guests.findAllByGroupIdOrderByNameAscIdAsc(group.getId());
        Guest guest = requireMember(members, guestId);
        if (members.size() == 1) {
            throw new InviteRemovalConflictException("INVITE_GROUP_LAST_MEMBER",
                    "Delete the entire invitation group to remove its last member.");
        }
        if (groups.hasGuestGiftOrders(guestId)) {
            throw new InviteRemovalConflictException("INVITE_GUEST_HAS_ORDERS",
                    "The guest is linked to gift orders.");
        }
        guests.delete(guest);
        List<Guest> remaining = members.stream().filter(member -> !member.getId().equals(guestId)).toList();
        synchronizeInviteCode(group, remaining);
        return toResponse(group, remaining);
    }

    private void synchronizeInviteCode(InviteGroup group, List<Guest> members) {
        boolean hasGuests = members.stream().anyMatch(member -> !member.isSupplier());
        if (hasGuests && group.getInviteCode() == null) {
            group.assignInviteCode(generateAvailableCode());
        } else if (!hasGuests && group.getInviteCode() != null) {
            retainRevokedCode(group);
            group.assignInviteCode(null);
        }
    }

    private void retainRevokedCode(InviteGroup group) {
        if (group.getInviteCode() != null) {
            groups.revokeCode(group.getInviteCode());
        }
    }

    private InviteGroup lockGroupForGuest(UUID eventId, UUID guestId) {
        UUID groupId = guests.findGroupIdByGuestAndEvent(guestId, eventId)
                .orElseThrow(GuestNotFoundException::new);
        return groups.lockByIdAndEventId(groupId, eventId).orElseThrow(GuestNotFoundException::new);
    }

    private Guest requireMember(List<Guest> members, UUID guestId) {
        return members.stream().filter(member -> member.getId().equals(guestId)).findFirst()
                .orElseThrow(GuestNotFoundException::new);
    }

    private InviteGroup createGroup(Event event, CreateInviteGroupRequest request) {
        boolean requiresInvite = request.getGuests().stream().anyMatch(input -> !Boolean.TRUE.equals(input.getIsSupplier()));
        InviteGroup group = InviteGroup.builder()
                .id(UUID.randomUUID())
                .event(event)
                .groupName(request.getGroupName().strip())
                .inviteCode(requiresInvite ? generateAvailableCode() : null)
                .notes(request.getNotes())
                .createdAt(clock.instant())
                .build();
        return groups.saveAndFlush(group);
    }

    private String generateAvailableCode() {
        String code;
        do {
            code = codeGenerator.generate();
        } while (groups.existsByInviteCode(code) || groups.isRevokedCode(code));
        return code;
    }

    private Guest toGuest(CreateGuestRequest input, InviteGroup group, Instant createdAt) {
        boolean supplier = Boolean.TRUE.equals(input.getIsSupplier());
        return Guest.builder()
                .id(UUID.randomUUID())
                .group(group)
                .name(input.getName().strip())
                .child(input.getIsChild())
                .supplier(supplier)
                .rsvpStatus(supplier ? RsvpStatus.CONFIRMED : RsvpStatus.PENDING)
                .respondedAt(supplier ? createdAt : null)
                .build();
    }

    private InviteGroupResponse toResponse(InviteGroup group, List<Guest> savedGuests) {
        return InviteGroupResponse.builder()
                .id(group.getId())
                .eventId(group.getEvent().getId())
                .groupName(group.getGroupName())
                .inviteCode(savedGuests.stream().anyMatch(guest -> !guest.isSupplier()) ? group.getInviteCode() : null)
                .notes(group.getNotes())
                .createdAt(group.getCreatedAt())
                .guests(savedGuests.stream().map(guestResponses::toAdminResponse).toList())
                .build();
    }
}
