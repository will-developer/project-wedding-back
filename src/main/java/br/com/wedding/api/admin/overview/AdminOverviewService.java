package br.com.wedding.api.admin.overview;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import br.com.wedding.api.admin.overview.dto.AdminFamiliesResponse;
import br.com.wedding.api.admin.overview.dto.AdminOverviewReportResponse;
import br.com.wedding.api.admin.overview.dto.AdminOverviewResponse;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.EventNotFoundException;
import br.com.wedding.api.common.exceptions.ApplicationExceptions.InviteGroupNotFoundException;
import br.com.wedding.api.event.EventRepository;
import br.com.wedding.api.guest.InviteGroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminOverviewService {

    public enum GiftFilter { ALL, RECEIVED, PENDING, NONE, WITHOUT_CONFIRMED }
    public enum RsvpFilter { ALL, CONFIRMED, PENDING, DECLINED, EXPIRED }

    private static final int ORDER_PREVIEW_LIMIT = 30;

    private final EventRepository events;
    private final InviteGroupRepository groups;
    private final AdminOverviewRepository overview;
    private final Clock clock;

    public AdminOverviewService(EventRepository events, InviteGroupRepository groups,
            AdminOverviewRepository overview, Clock clock) {
        this.events = events;
        this.groups = groups;
        this.overview = overview;
        this.clock = clock;
    }

    public AdminOverviewResponse overview(UUID eventId) {
        requireEvent(eventId);
        Instant now = clock.instant();
        OffsetDateTime timestamp = now.atOffset(ZoneOffset.UTC);
        return new AdminOverviewResponse(now, overview.attendance(eventId), overview.contributions(eventId, timestamp),
                overview.inventory(eventId), overview.lowStock(eventId), overview.attention(eventId, timestamp));
    }

    public AdminFamiliesResponse families(UUID eventId, String search, GiftFilter gift, RsvpFilter rsvp,
            boolean supplierOnly, int page, int size) {
        requireEvent(eventId);
        String query = search.strip();
        return new AdminFamiliesResponse(
                overview.families(eventId, query, gift.name(), rsvp.name(), supplierOnly, size, (long) page * size),
                page, size, overview.countFamilies(eventId, query, gift.name(), rsvp.name(), supplierOnly));
    }

    public AdminFamiliesResponse.Details family(UUID eventId, UUID groupId) {
        requireEvent(eventId);
        if (!groups.existsByIdAndEventId(groupId, eventId)) {
            throw new InviteGroupNotFoundException();
        }
        var orders = overview.orders(groupId, ORDER_PREVIEW_LIMIT + 1);
        return new AdminFamiliesResponse.Details(overview.members(groupId),
                orders.stream().limit(ORDER_PREVIEW_LIMIT).toList(), orders.size() > ORDER_PREVIEW_LIMIT);
    }

    public AdminOverviewReportResponse report(UUID eventId, String search, GiftFilter gift, RsvpFilter rsvp,
            boolean supplierOnly) {
        var event = events.findById(eventId).orElseThrow(EventNotFoundException::new);
        String query = search.strip();
        return new AdminOverviewReportResponse(event.getTitle(), clock.instant(),
                overview.reportFamilies(eventId, query, gift.name(), rsvp.name(), supplierOnly),
                overview.reportPeople(eventId, query, gift.name(), rsvp.name(), supplierOnly));
    }

    private void requireEvent(UUID eventId) {
        if (!events.existsById(eventId)) {
            throw new EventNotFoundException();
        }
    }
}
