package br.com.wedding.api.guest;

import java.util.UUID;

import br.com.wedding.api.guest.dto.AdminGuestResponse;
import br.com.wedding.api.guest.dto.InviteGroupResponse;
import br.com.wedding.api.guest.dto.UpdateGuestRsvpRequest;
import br.com.wedding.api.guest.dto.UpdateGuestSupplierRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/events/{eventId}/guests")
public class AdminGuestController {

    private final GuestService guestService;
    private final InviteGroupService inviteGroups;

    public AdminGuestController(GuestService guestService, InviteGroupService inviteGroups) {
        this.guestService = guestService;
        this.inviteGroups = inviteGroups;
    }

    @PutMapping("/{guestId}/rsvp")
    public ResponseEntity<AdminGuestResponse> respond(@PathVariable UUID eventId, @PathVariable UUID guestId,
            @Valid @RequestBody UpdateGuestRsvpRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(guestService.respondAsAdmin(eventId, guestId, request.getAttending()));
    }

    @PutMapping("/{guestId}/supplier")
    public ResponseEntity<InviteGroupResponse> updateSupplier(@PathVariable UUID eventId, @PathVariable UUID guestId,
            @Valid @RequestBody UpdateGuestSupplierRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(inviteGroups.updateSupplier(eventId, guestId, request.getIsSupplier()));
    }

    @DeleteMapping("/{guestId}")
    public ResponseEntity<InviteGroupResponse> delete(@PathVariable UUID eventId, @PathVariable UUID guestId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(inviteGroups.deleteGuest(eventId, guestId));
    }
}
