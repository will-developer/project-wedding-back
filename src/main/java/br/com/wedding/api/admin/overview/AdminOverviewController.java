package br.com.wedding.api.admin.overview;

import java.util.UUID;

import br.com.wedding.api.admin.overview.AdminOverviewService.GiftFilter;
import br.com.wedding.api.admin.overview.AdminOverviewService.RsvpFilter;
import br.com.wedding.api.admin.overview.dto.AdminFamiliesResponse;
import br.com.wedding.api.admin.overview.dto.AdminOverviewReportResponse;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse;
import br.com.wedding.api.admin.overview.dto.AdminPaymentReviewsResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/events/{eventId}/overview")
public class AdminOverviewController {

    private final AdminOverviewService overview;

    @GetMapping
    public ResponseEntity<AdminOverviewResponse> overview(@PathVariable UUID eventId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(overview.overview(eventId));
    }

    @GetMapping("/families")
    public ResponseEntity<AdminFamiliesResponse> families(@PathVariable UUID eventId,
            @RequestParam(defaultValue = "") @Size(max = 160) String search,
            @RequestParam(defaultValue = "ALL") GiftFilter gift, @RequestParam(defaultValue = "ALL") RsvpFilter rsvp,
            @RequestParam(defaultValue = "false") boolean supplierOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "12") @Min(1) @Max(50) int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(overview.families(eventId, search, gift, rsvp, supplierOnly, page, size));
    }

    @GetMapping("/payment-reviews")
    public ResponseEntity<AdminPaymentReviewsResponse> paymentReviews(@PathVariable UUID eventId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "12") @Min(1) @Max(50) int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(overview.paymentReviews(eventId, page, size));
    }

    @GetMapping("/families/{familyId}")
    public ResponseEntity<AdminFamiliesResponse.Details> family(@PathVariable UUID eventId, @PathVariable UUID familyId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(overview.family(eventId, familyId));
    }

    @GetMapping("/report")
    public ResponseEntity<AdminOverviewReportResponse> report(@PathVariable UUID eventId,
            @RequestParam(defaultValue = "") @Size(max = 160) String search,
            @RequestParam(defaultValue = "ALL") GiftFilter gift, @RequestParam(defaultValue = "ALL") RsvpFilter rsvp,
            @RequestParam(defaultValue = "false") boolean supplierOnly) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(overview.report(eventId, search, gift, rsvp, supplierOnly));
    }
}
