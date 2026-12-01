package br.com.wedding.api.gift.category;

import java.util.List;
import java.util.UUID;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.EventNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCategoryNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCategoryInUseException;
import br.com.wedding.api.event.Event;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.gift.GiftRepository;
import br.com.wedding.api.gift.category.dto.GiftCategoryRequest;
import br.com.wedding.api.gift.category.dto.GiftCategoryResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GiftCategoryService {
    private final GiftCategoryRepository categories;
    private final EventRepository events;
    private final GiftRepository gifts;

    public GiftCategoryService(GiftCategoryRepository categories, EventRepository events, GiftRepository gifts) {
        this.categories = categories;
        this.events = events;
        this.gifts = gifts;
    }

    @Transactional(readOnly = true)
    public List<GiftCategoryResponse> list(UUID eventId) {
        if (!events.existsById(eventId)) throw new EventNotFoundException();
        return categories.findAllByEventIdOrderByDisplayOrderAscNameAscIdAsc(eventId).stream()
                .map(this::toResponse).toList();
    }

    @Transactional
    public GiftCategoryResponse create(UUID eventId, GiftCategoryRequest request) {
        Event event = events.findById(eventId).orElseThrow(EventNotFoundException::new);
        GiftCategory category = new GiftCategory(UUID.randomUUID(), event, request.getName().strip(), request.getDisplayOrder());
        categories.saveAndFlush(category);
        return toResponse(category);
    }

    @Transactional
    public GiftCategoryResponse update(UUID eventId, UUID categoryId, GiftCategoryRequest request) {
        GiftCategory category = categories.findByIdAndEventId(categoryId, eventId)
                .orElseThrow(GiftCategoryNotFoundException::new);
        category.update(request.getName().strip(), request.getDisplayOrder());
        categories.saveAndFlush(category);
        return toResponse(category);
    }

    @Transactional
    public void delete(UUID eventId, UUID categoryId) {
        GiftCategory category = categories.findByIdAndEventId(categoryId, eventId)
                .orElseThrow(GiftCategoryNotFoundException::new);
        if (gifts.existsByCategoryIdAndEventId(categoryId, eventId)) throw new GiftCategoryInUseException();
        categories.delete(category);
        categories.flush();
    }

    private GiftCategoryResponse toResponse(GiftCategory category) {
        return GiftCategoryResponse.builder()
                .id(category.getId())
                .name(category.getName())
                .displayOrder(category.getDisplayOrder())
                .build();
    }
}
