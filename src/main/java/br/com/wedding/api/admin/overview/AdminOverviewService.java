package br.com.wedding.api.admin.overview;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import br.com.wedding.api.admin.overview.AdminOverviewRepository.FamilyFilter;
import br.com.wedding.api.admin.overview.dto.AdminFamiliesResponse;
import br.com.wedding.api.admin.overview.dto.AdminOverviewReportResponse;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse;
import br.com.wedding.api.admin.overview.dto.AdminPaymentReviewsResponse;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.EventNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.InviteGroupNotFoundException;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.guest.InviteGroupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminOverviewService {

    public enum GiftFilter { ALL, RECEIVED, PENDING, NONE, WITHOUT_CONFIRMED }
    public enum RsvpFilter { ALL, CONFIRMED, PENDING, DECLINED, EXPIRED }

    private static final int ORDER_PREVIEW_LIMIT = 30;

    private final EventRepository events;
    private final InviteGroupRepository groups;
    private final AdminOverviewRepository overview;
    private final Clock clock;

    public AdminOverviewResponse overview(UUID eventId) {
        requireEvent(eventId);
        Instant now = clock.instant();
        OffsetDateTime timestamp = now.atOffset(ZoneOffset.UTC);
        return AdminOverviewResponse.builder()
                .updatedAt(now)
                .attendance(overview.attendance(eventId))
                .contributions(overview.contributions(eventId, timestamp))
                .inventory(overview.inventory(eventId))
                .lowStock(overview.lowStock(eventId))
                .attention(overview.attention(eventId, timestamp))
                .build();
    }

    public AdminPaymentReviewsResponse paymentReviews(UUID eventId, int page, int size) {
        requireEvent(eventId);
        return AdminPaymentReviewsResponse.builder()
                .reviews(overview.paymentReviews(eventId, size, (long) page * size))
                .page(page)
                .size(size)
                .total(overview.countPaymentReviews(eventId))
                .build();
    }

    public AdminFamiliesResponse families(UUID eventId, String search, GiftFilter gift, RsvpFilter rsvp,
            boolean supplierOnly, int page, int size) {
        requireEvent(eventId);
        FamilyFilter filter = new FamilyFilter(eventId, search.strip(), gift.name(), rsvp.name(), supplierOnly);
        return AdminFamiliesResponse.builder()
                .families(overview.families(filter, size, (long) page * size))
                .page(page)
                .size(size)
                .total(overview.countFamilies(filter))
                .build();
    }

    public AdminFamiliesResponse.Details family(UUID eventId, UUID groupId) {
        requireEvent(eventId);
        if (!groups.existsByIdAndEventId(groupId, eventId)) {
            throw new InviteGroupNotFoundException();
        }
        var orders = overview.orders(groupId, ORDER_PREVIEW_LIMIT + 1);
        return AdminFamiliesResponse.Details.builder()
                .members(overview.members(groupId))
                .orders(orders.stream().limit(ORDER_PREVIEW_LIMIT).toList())
                .moreOrders(orders.size() > ORDER_PREVIEW_LIMIT)
                .build();
    }

    public AdminOverviewReportResponse report(UUID eventId, String search, GiftFilter gift, RsvpFilter rsvp,
            boolean supplierOnly) {
        var event = events.findById(eventId).orElseThrow(EventNotFoundException::new);
        FamilyFilter filter = new FamilyFilter(eventId, search.strip(), gift.name(), rsvp.name(), supplierOnly);
        return AdminOverviewReportResponse.builder()
                .eventTitle(event.getTitle())
                .generatedAt(clock.instant())
                .families(overview.reportFamilies(filter))
                .people(overview.reportPeople(filter))
                .build();
    }

    private void requireEvent(UUID eventId) {
        if (!events.existsById(eventId)) {
            throw new EventNotFoundException();
        }
    }
}
