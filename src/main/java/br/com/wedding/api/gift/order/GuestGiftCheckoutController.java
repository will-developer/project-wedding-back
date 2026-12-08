package br.com.wedding.api.gift.order;

import java.util.UUID;

import br.com.wedding.api.gift.order.dto.CreateGiftCheckoutRequest;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuotesResponse;
import br.com.wedding.api.gift.order.dto.GiftCheckoutResponse;
import br.com.wedding.api.gift.order.dto.GiftPaymentReviewResponse;
import br.com.wedding.api.guest.access.GuestIdentity;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/guest/gift-orders")
@RequiredArgsConstructor
class GuestGiftCheckoutController {

    private final GiftCheckoutService checkout;

    @GetMapping("/payment-review")
    public ResponseEntity<GiftPaymentReviewResponse> paymentReview(@AuthenticationPrincipal GuestIdentity identity) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(GiftPaymentReviewResponse.builder()
                .paymentUnderReview(checkout.hasPaymentUnderReview(identity)).build());
    }

    @GetMapping("/quotes")
    public ResponseEntity<GiftCheckoutQuotesResponse> quotes(@AuthenticationPrincipal GuestIdentity identity,
            @RequestParam UUID giftId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(checkout.quotes(identity, giftId));
    }

    @PostMapping
    public ResponseEntity<GiftCheckoutResponse> create(@AuthenticationPrincipal GuestIdentity identity,
            @RequestHeader("Idempotency-Key") UUID requestId, @Valid @RequestBody CreateGiftCheckoutRequest request) {
        GiftCheckoutResponse response = checkout.create(identity, requestId, request);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(response);
    }
}
