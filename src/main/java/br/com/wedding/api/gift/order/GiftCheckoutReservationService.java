package br.com.wedding.api.gift.order;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutConflictException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GuestNotFoundException;
import br.com.wedding.api.gift.Gift;
import br.com.wedding.api.gift.GiftRepository;
import br.com.wedding.api.gift.order.dto.CreateGiftCheckoutRequest;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuote;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuotesResponse;
import br.com.wedding.api.guest.GuestRepository;
import br.com.wedding.api.guest.InviteGroupRepository;
import br.com.wedding.api.guest.access.GuestIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class GiftCheckoutReservationService {

    private static final Duration RESERVATION_DURATION = Duration.ofHours(1);
    private static final int MAX_OPEN_CHECKOUTS = 3;
    private static final int MAX_ALIASES_PER_ORDER = 5;
    private static final int MAX_ALIASES_PER_GROUP_PER_HOUR = 12;
    private static final PageRequest FIRST_ORDER = PageRequest.ofSize(1);

    private final InviteGroupRepository groups;
    private final GuestRepository guests;
    private final GiftRepository gifts;
    private final GiftOrderRepository orders;
    private final PaymentRepository payments;
    private final GiftCheckoutPricing pricing;
    private final Clock clock;

    public void requireInvitation(GuestIdentity identity) {
        if (!groups.existsByIdAndEventIdAndCredentialVersionAndInviteCodeIsNotNull(
                identity.getGroupId(), identity.getEventId(), identity.getCredentialVersion())) {
            throw new BadCredentialsException("Invalid invitation session.");
        }
    }

    @Transactional(readOnly = true)
    public boolean hasPaymentUnderReview(GuestIdentity identity) {
        requireInvitation(identity);
        return orders.existsByGroupIdAndLatePaymentDetectedAtIsNotNullAndLatePaymentRefundedAtIsNull(
                identity.getGroupId());
    }

    @Transactional(readOnly = true)
    public GiftCheckoutQuotesResponse quotes(GuestIdentity identity, UUID giftId, boolean checkoutConfigured) {
        Gift gift = findActiveGift(giftId, identity.getEventId());
        boolean resumable = orders.findOpenForGift(identity.getGroupId(), giftId, FIRST_ORDER).stream()
                .anyMatch(order -> clock.instant().isBefore(order.getExpiresAt()));
        return GiftCheckoutQuotesResponse.builder()
                .available(gift.getAvailableQuantity() > 0 || resumable)
                .options(checkoutConfigured ? pricing.quotes(gift.getPrice()) : List.of())
                .build();
    }

    @Transactional
    public UUID reserve(GuestIdentity identity, UUID requestId, CreateGiftCheckoutRequest request) {
        UUID groupId = identity.getGroupId();
        lockInvitation(identity);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

        GiftOrder boundOrder = orders.findByGroupIdAndRequestId(groupId, requestId).orElse(null);
        if (boundOrder != null) {
            return reuseBoundOrder(boundOrder, request, now);
        }

        validateDonor(identity, request.getDonorGuestId());
        List<GiftOrder> openOrders = orders.findOpenForGift(groupId, request.getGiftId(), FIRST_ORDER);
        if (!openOrders.isEmpty()) {
            return resumeOpenOrder(openOrders.getFirst(), requestId, request, now);
        }

        return createReservation(identity, requestId, request, now);
    }

    private void lockInvitation(GuestIdentity identity) {
        groups.lockByIdAndEventId(identity.getGroupId(), identity.getEventId())
                .filter(group -> group.acceptsCredential(identity.getCredentialVersion()))
                .orElseThrow(() -> new BadCredentialsException("Invalid invitation session."));
    }

    private UUID reuseBoundOrder(GiftOrder order, CreateGiftCheckoutRequest request, Instant now) {
        if (!order.getItems().getFirst().getGiftId().equals(request.getGiftId()) || !matchesQuote(order, request)) {
            throw new GiftCheckoutConflictException("This checkout request already belongs to a different quote.");
        }
        if (!now.isBefore(order.getExpiresAt())) {
            throw new GiftCheckoutConflictException("This checkout request has expired.");
        }
        return order.getId();
    }

    private void validateDonor(GuestIdentity identity, UUID donorGuestId) {
        if (donorGuestId != null) {
            guests.findByIdAndGroupIdAndGroupEventId(donorGuestId, identity.getGroupId(), identity.getEventId())
                    .orElseThrow(GuestNotFoundException::new);
        }
    }

    private UUID resumeOpenOrder(GiftOrder order, UUID requestId, CreateGiftCheckoutRequest request, Instant now) {
        if (!now.isBefore(order.getExpiresAt()) || !matchesQuote(order, request)) {
            throw new GiftCheckoutConflictException("This group already has an open checkout for this gift.",
                    "gift_checkout_already_open");
        }
        if (orders.countOrderAliases(order.getId(), MAX_ALIASES_PER_ORDER) >= MAX_ALIASES_PER_ORDER
                || orders.countRecentGroupAliases(order.getGroupId(), now.minus(Duration.ofHours(1)),
                        MAX_ALIASES_PER_GROUP_PER_HOUR) >= MAX_ALIASES_PER_GROUP_PER_HOUR) {
            throw new GiftCheckoutConflictException("This group has reached the checkout retry limit.",
                    "gift_checkout_retry_limit");
        }
        orders.bindResumedRequest(order.getGroupId(), requestId, order.getId(), now);
        return order.getId();
    }

    private boolean matchesQuote(GiftOrder order, CreateGiftCheckoutRequest request) {
        return order.getPaymentMethod() == request.getMethod()
                && order.getTotalAmount().compareTo(request.getExpectedTotal()) == 0
                && Objects.equals(order.getDonorGuestId(), request.getDonorGuestId());
    }

    private UUID createReservation(GuestIdentity identity, UUID requestId, CreateGiftCheckoutRequest request, Instant now) {
        UUID groupId = identity.getGroupId();
        if (orders.countByGroupIdAndStatus(groupId, GiftOrderStatus.AWAITING_PAYMENT) >= MAX_OPEN_CHECKOUTS) {
            throw new GiftCheckoutConflictException("This group has reached the open checkout limit.",
                    "gift_checkout_limit");
        }

        UUID giftId = request.getGiftId();
        int reserved = gifts.reserveOne(giftId, identity.getEventId());
        Gift gift = findActiveGift(giftId, identity.getEventId());
        if (reserved == 0) {
            throw new GiftCheckoutConflictException("This gift is no longer available.");
        }

        GiftCheckoutQuote quote = pricing.quote(gift.getPrice(), request.getMethod());
        if (quote.getTotalAmount().compareTo(request.getExpectedTotal()) != 0) {
            throw new GiftCheckoutConflictException("The checkout price changed. Request a new quote.");
        }
        GiftOrder newOrder = orders.save(new GiftOrder(groupId, request.getDonorGuestId(), requestId, giftId,
                gift.getName(), quote, now, now.plus(RESERVATION_DURATION)));
        payments.save(new Payment(newOrder, now));
        return newOrder.getId();
    }

    private Gift findActiveGift(UUID giftId, UUID eventId) {
        return gifts.findByIdAndEventId(giftId, eventId).filter(Gift::isActive).orElseThrow(GiftNotFoundException::new);
    }

}
