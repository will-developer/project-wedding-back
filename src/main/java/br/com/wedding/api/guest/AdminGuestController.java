package br.com.wedding.api.guest;

import java.util.UUID;

import br.com.wedding.api.guest.dto.GuestResponse;
import br.com.wedding.api.guest.dto.UpdateGuestRsvpRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/events/{eventId}/guests")
public class AdminGuestController {

    private final GuestService guestService;

    public AdminGuestController(GuestService guestService) {
        this.guestService = guestService;
    }

    @PutMapping("/{guestId}/rsvp")
    public ResponseEntity<GuestResponse> respond(@PathVariable UUID eventId, @PathVariable UUID guestId,
            @Valid @RequestBody UpdateGuestRsvpRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(guestService.respondAsAdmin(eventId, guestId, request.getAttending()));
    }
}
