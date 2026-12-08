package br.com.wedding.api.guest;

import java.time.Clock;
import java.time.LocalDate;

import br.com.wedding.api.guest.dto.AdminGuestResponse;
import br.com.wedding.api.guest.dto.GuestResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class GuestResponseMapper {

    private final Clock clock;

    AdminGuestResponse toAdminResponse(Guest guest) {
        return AdminGuestResponse.builder()
                .id(guest.getId())
                .name(guest.getName())
                .child(guest.isChild())
                .supplier(guest.isSupplier())
                .rsvpStatus(displayedRsvpStatus(guest).getDatabaseValue())
                .respondedAt(guest.getRespondedAt())
                .build();
    }

    GuestResponse toGuestResponse(Guest guest) {
        return GuestResponse.builder()
                .id(guest.getId())
                .name(guest.getName())
                .child(guest.isChild())
                .rsvpStatus(displayedRsvpStatus(guest).getDatabaseValue())
                .respondedAt(guest.getRespondedAt())
                .build();
    }

    private RsvpStatus displayedRsvpStatus(Guest guest) {
        RsvpStatus status = guest.getRsvpStatus();
        if (status == RsvpStatus.PENDING
                && LocalDate.now(clock).isAfter(guest.getGroup().getEvent().getRsvpDeadline())) {
            return RsvpStatus.EXPIRED;
        }
        return status;
    }
}
