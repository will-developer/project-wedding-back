package br.com.wedding.api.guest;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.type.SqlTypes;

@Entity
@DynamicUpdate
@Table(name = "guest")
public class Guest {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private InviteGroup group;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "is_child", nullable = false)
    private boolean child;

    @Column(name = "is_supplier", nullable = false)
    private boolean supplier;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "rsvp_status", nullable = false, columnDefinition = "rsvp_status")
    private RsvpStatus rsvpStatus;

    @Column(name = "responded_at")
    private Instant respondedAt;

    protected Guest() {
    }

    public Guest(UUID id, InviteGroup group, String name, boolean child, boolean supplier,
            RsvpStatus rsvpStatus, Instant respondedAt) {
        this.id = id;
        this.group = group;
        this.name = name;
        this.child = child;
        this.supplier = supplier;
        this.rsvpStatus = rsvpStatus;
        this.respondedAt = respondedAt;
    }

    public UUID getId() { return id; }
    public InviteGroup getGroup() { return group; }
    public String getName() { return name; }
    public boolean isChild() { return child; }
    public boolean isSupplier() { return supplier; }
    public RsvpStatus getRsvpStatus() { return rsvpStatus; }
    public Instant getRespondedAt() { return respondedAt; }

    void updateSupplier(boolean supplier) {
        this.supplier = supplier;
    }

    public void updateRsvp(RsvpStatus status, Instant respondedAt) {
        this.rsvpStatus = status;
        this.respondedAt = respondedAt;
    }
}
