package br.com.wedding.api.guest;

import java.time.Instant;
import java.util.UUID;

import br.com.wedding.api.event.Event;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "invite_group")
public class InviteGroup {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "group_name", nullable = false, length = 160)
    private String groupName;

    @Column(name = "invite_code", unique = true, length = 6)
    private String inviteCode;

    @Column(columnDefinition = "text")
    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InviteGroup() {
    }

    public InviteGroup(UUID id, Event event, String groupName, String inviteCode, String notes, Instant createdAt) {
        this.id = id;
        this.event = event;
        this.groupName = groupName;
        this.inviteCode = inviteCode;
        this.notes = notes;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public Event getEvent() { return event; }
    public String getGroupName() { return groupName; }
    public String getInviteCode() { return inviteCode; }
    public String getNotes() { return notes; }
    public Instant getCreatedAt() { return createdAt; }

    void assignInviteCode(String code) {
        this.inviteCode = code;
    }

    void updateDetails(String groupName, String notes) {
        this.groupName = groupName;
        this.notes = notes;
    }

}
