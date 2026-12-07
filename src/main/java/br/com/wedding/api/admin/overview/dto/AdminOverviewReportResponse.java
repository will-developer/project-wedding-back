package br.com.wedding.api.admin.overview.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class AdminOverviewReportResponse {
    private final String eventTitle;
    private final Instant generatedAt;
    private final List<AdminFamiliesResponse.Family> families;
    private final List<Person> people;

    public AdminOverviewReportResponse(String eventTitle, Instant generatedAt,
            List<AdminFamiliesResponse.Family> families, List<Person> people) {
        this.eventTitle = eventTitle;
        this.generatedAt = generatedAt;
        this.families = families;
        this.people = people;
    }

    public String getEventTitle() { return eventTitle; }
    public Instant getGeneratedAt() { return generatedAt; }
    public List<AdminFamiliesResponse.Family> getFamilies() { return families; }
    public List<Person> getPeople() { return people; }

    public static class Person {
        private final UUID familyId;
        private final String name;
        private final String rsvpStatus;
        private final boolean child;
        private final boolean supplier;
        private final long paidOrders;

        public Person(UUID familyId, String name, String rsvpStatus, boolean child, boolean supplier, long paidOrders) {
            this.familyId = familyId;
            this.name = name;
            this.rsvpStatus = rsvpStatus;
            this.child = child;
            this.supplier = supplier;
            this.paidOrders = paidOrders;
        }

        public UUID getFamilyId() { return familyId; }
        public String getName() { return name; }
        public String getRsvpStatus() { return rsvpStatus; }
        public boolean isChild() { return child; }
        public boolean isSupplier() { return supplier; }
        public long getPaidOrders() { return paidOrders; }
    }
}
