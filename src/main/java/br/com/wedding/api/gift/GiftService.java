package br.com.wedding.api.gift;

import static org.springframework.util.StringUtils.hasText;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.EventNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCategoryNotFoundException;
import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.gift.category.GiftCategoryRepository;
import br.com.wedding.api.gift.category.GiftCategory;
import br.com.wedding.api.gift.category.dto.GiftCategoryResponse;
import br.com.wedding.api.gift.dto.CreateGiftRequest;
import br.com.wedding.api.gift.dto.GiftResponse;
import br.com.wedding.api.gift.dto.GuestGiftResponse;
import br.com.wedding.api.gift.dto.UpdateGiftRequest;
import br.com.wedding.api.gift.order.GiftCheckoutReconciliation;
import br.com.wedding.api.gift.order.GiftCheckoutPricing;
import br.com.wedding.api.guest.InviteGroupRepository;
import br.com.wedding.api.guest.access.GuestIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GiftService {

    private final GiftRepository gifts;
    private final EventRepository events;
    private final InviteGroupRepository groups;
    private final GiftCategoryRepository categories;
    private final GiftCheckoutReconciliation checkout;
    private final GiftCheckoutPricing pricing;

    public List<GuestGiftResponse> listForGuest(GuestIdentity identity) {
        if (!groups.existsByIdAndEventId(identity.getGroupId(), identity.getEventId())) {
            throw new BadCredentialsException("Invalid invitation session.");
        }
        UUID eventId = identity.getEventId();
        checkout.reconcileDue(eventId, identity.getGroupId());
        Set<UUID> received = checkout.receivedGiftIds(eventId);
        return gifts.findAllByEventIdAndActiveTrueOrderByNameAscIdAsc(eventId).stream()
                .map(gift -> GuestGiftResponse.builder()
                        .id(gift.getId())
                        .category(toCategoryResponse(gift.getCategory()))
                        .name(gift.getName())
                        .description(gift.getDescription())
                        .imageUrl(gift.getImageUrl())
                        .checkoutOptions(gift.getAvailableQuantity() > 0 ? pricing.quotes(gift.getPrice()) : List.of())
                        .price(gift.getPrice())
                        .availableQuantity(gift.getAvailableQuantity())
                        .received(received.contains(gift.getId()))
                        .build())
                .toList();
    }

    public List<GiftResponse> list(UUID eventId) {
        if (!events.existsById(eventId)) {
            throw new EventNotFoundException();
        }
        checkout.reconcileDue(eventId, null);
        return gifts.findAllByEventIdOrderByNameAscIdAsc(eventId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public GiftResponse create(UUID eventId, CreateGiftRequest request) {
        Event event = events.findById(eventId).orElseThrow(EventNotFoundException::new);
        Gift gift = Gift.builder()
                .id(UUID.randomUUID())
                .event(event)
                .category(categories.findByIdAndEventId(request.getCategoryId(), eventId)
                        .orElseThrow(GiftCategoryNotFoundException::new))
                .name(request.getName().strip())
                .description(request.getDescription())
                .imageUrl(hasText(request.getImageUrl()) ? request.getImageUrl() : null)
                .price(request.getPrice())
                .totalQuantity(request.getTotalQuantity())
                .availableQuantity(request.getTotalQuantity())
                .active(true)
                .build();
        gifts.saveAndFlush(gift);
        return toResponse(gift);
    }

    @Transactional
    public GiftResponse update(UUID eventId, UUID giftId, UpdateGiftRequest request) {
        Gift gift = gifts.findByIdAndEventId(giftId, eventId).orElseThrow(GiftNotFoundException::new);
        gift.setCategory(categories.findByIdAndEventId(request.getCategoryId(), eventId)
                .orElseThrow(GiftCategoryNotFoundException::new));
        gift.setName(request.getName().strip());
        gift.setDescription(request.getDescription());
        gift.setImageUrl(hasText(request.getImageUrl()) ? request.getImageUrl() : null);
        gift.setPrice(request.getPrice());
        gifts.saveAndFlush(gift);
        return toResponse(gift);
    }

    @Transactional
    public GiftResponse setActive(UUID eventId, UUID giftId, boolean active) {
        Gift gift = gifts.findByIdAndEventId(giftId, eventId).orElseThrow(GiftNotFoundException::new);
        gift.setActive(active);
        gifts.saveAndFlush(gift);
        return toResponse(gift);
    }

    private GiftResponse toResponse(Gift gift) {
        return GiftResponse.builder()
                .id(gift.getId())
                .eventId(gift.getEvent().getId())
                .category(toCategoryResponse(gift.getCategory()))
                .name(gift.getName())
                .description(gift.getDescription())
                .imageUrl(gift.getImageUrl())
                .price(gift.getPrice())
                .totalQuantity(gift.getTotalQuantity())
                .availableQuantity(gift.getAvailableQuantity())
                .active(gift.isActive())
                .build();
    }

    private GiftCategoryResponse toCategoryResponse(GiftCategory category) {
        return GiftCategoryResponse.builder()
                .id(category.getId())
                .name(category.getName())
                .displayOrder(category.getDisplayOrder())
                .build();
    }
}
