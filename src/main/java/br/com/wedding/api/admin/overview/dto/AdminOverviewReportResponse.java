package br.com.wedding.api.admin.overview.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminOverviewReportResponse {
    private final String eventTitle;
    private final Instant generatedAt;
    private final List<AdminFamiliesResponse.Family> families;
    private final List<Person> people;

    @Getter
    @AllArgsConstructor
    public static class Person {
        private final UUID familyId;
        private final String name;
        private final String rsvpStatus;
        private final boolean child;
        private final boolean supplier;
        private final long paidOrders;
    }
}
