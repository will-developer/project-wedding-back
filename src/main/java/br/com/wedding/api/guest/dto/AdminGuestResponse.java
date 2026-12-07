package br.com.wedding.api.guest.dto;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public class AdminGuestResponse {
    private final UUID id;
    private final String name;
    private final boolean child;
    private final boolean supplier;
    private final String rsvpStatus;
    private final Instant respondedAt;

    public AdminGuestResponse(UUID id, String name, boolean child, boolean supplier, String rsvpStatus,
            Instant respondedAt) {
        this.id = id;
        this.name = name;
        this.child = child;
        this.supplier = supplier;
        this.rsvpStatus = rsvpStatus;
        this.respondedAt = respondedAt;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    @JsonProperty("isChild")
    public boolean isChild() { return child; }
    @JsonProperty("isSupplier")
    public boolean isSupplier() { return supplier; }
    public String getRsvpStatus() { return rsvpStatus; }
    public Instant getRespondedAt() { return respondedAt; }
}
