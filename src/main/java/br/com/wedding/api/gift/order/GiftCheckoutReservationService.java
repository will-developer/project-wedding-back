package br.com.wedding.api.gift.order;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutConflictException;
import br.com.wedding.api.gift.Gift;
import br.com.wedding.api.gift.GiftRepository;
import br.com.wedding.api.gift.order.dto.CreateGiftCheckoutRequest;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuote;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuotesResponse;
import br.com.wedding.api.guest.InviteGroupRepository;
import br.com.wedding.api.guest.access.GuestIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class GiftCheckoutReservationService {

    private static final Duration RESERVATION_DURATION = Duration.ofDays(1);

    private final InviteGroupRepository groups;
    private final GiftRepository gifts;
    private final GiftOrderRepository orders;
    private final PaymentRepository payments;
    private final GiftCheckoutPricing pricing;
    private final Clock clock;

    @Transactional(readOnly = true)
    public GiftCheckoutQuotesResponse quotes(GuestIdentity identity, UUID giftId, boolean checkoutConfigured) {
        if (!groups.existsByIdAndEventId(identity.getGroupId(), identity.getEventId())) {
            throw new BadCredentialsException("Invalid invitation session.");
        }
        Gift gift = findActiveGift(giftId, identity.getEventId());
        return GiftCheckoutQuotesResponse.builder()
                .available(gift.getAvailableQuantity() > 0)
                .options(checkoutConfigured ? pricing.quotes(gift.getPrice()) : List.of())
                .build();
    }

    @Transactional
    public ReservedGiftCheckout reserve(GuestIdentity identity, UUID requestId, CreateGiftCheckoutRequest request) {
        UUID groupId = identity.getGroupId();
        UUID eventId = identity.getEventId();
        UUID giftId = request.getGiftId();
        groups.lockByIdAndEventId(groupId, eventId)
                .orElseThrow(() -> new BadCredentialsException("Invalid invitation session."));
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);

        GiftOrder order = orders.findByGroupIdAndRequestId(groupId, requestId).orElse(null);
        if (order != null) {
            GiftOrderItem item = order.getItems().getFirst();
            if (!item.getGiftId().equals(giftId) || order.getPaymentMethod() != request.getMethod()
                    || order.getTotalAmount().compareTo(request.getExpectedTotal()) != 0) {
                throw new GiftCheckoutConflictException("This checkout request already belongs to a different quote.");
            }
            if (!now.isBefore(order.getExpiresAt())) {
                throw new GiftCheckoutConflictException("This checkout request has expired.");
            }

            Payment payment = payments.findFirstByOrderIdOrderByCreatedAtDescIdDesc(order.getId()).orElseThrow();
            return toReservation(order, item, payment);
        }

        int reserved = gifts.reserveOne(giftId, eventId);
        Gift gift = findActiveGift(giftId, eventId);
        if (reserved == 0) {
            throw new GiftCheckoutConflictException("This gift is no longer available.");
        }

        GiftCheckoutQuote quote = pricing.quote(gift.getPrice(), request.getMethod());
        if (quote.getTotalAmount().compareTo(request.getExpectedTotal()) != 0) {
            throw new GiftCheckoutConflictException("The checkout price changed. Request a new quote.");
        }
        GiftOrder newOrder = orders.save(new GiftOrder(groupId, requestId, giftId, gift.getName(), quote,
                now, now.plus(RESERVATION_DURATION)));
        Payment payment = payments.save(new Payment(newOrder, now));
        return toReservation(newOrder, newOrder.getItems().getFirst(), payment);
    }

    private Gift findActiveGift(UUID giftId, UUID eventId) {
        return gifts.findByIdAndEventId(giftId, eventId).filter(Gift::isActive).orElseThrow(GiftNotFoundException::new);
    }

    private ReservedGiftCheckout toReservation(GiftOrder order, GiftOrderItem item, Payment payment) {
        String checkoutUrl = payment.getCheckoutUrl();
        return ReservedGiftCheckout.builder()
                .orderId(order.getId())
                .paymentId(payment.getId())
                .giftName(item.getGiftName())
                .amount(order.getTotalAmount())
                .method(order.getPaymentMethod())
                .status(order.getStatus())
                .expiresAt(order.getExpiresAt())
                .checkoutUrl(checkoutUrl == null ? null : URI.create(checkoutUrl))
                .build();
    }
}
