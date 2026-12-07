package br.com.wedding.api.guest.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class InviteGroupResponse {

    private final UUID id;

    private final UUID eventId;

    private final String groupName;

    private final String inviteCode;

    private final String notes;

    private final Instant createdAt;

    private final List<AdminGuestResponse> guests;

    public InviteGroupResponse(UUID id, UUID eventId, String groupName, String inviteCode, String notes,
            Instant createdAt, List<AdminGuestResponse> guests) {
        this.id = id;
        this.eventId = eventId;
        this.groupName = groupName;
        this.inviteCode = inviteCode;
        this.notes = notes;
        this.createdAt = createdAt;
        this.guests = guests;
    }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public String getGroupName() { return groupName; }
    public String getInviteCode() { return inviteCode; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }
    public List<AdminGuestResponse> getGuests() { return guests; }
}
