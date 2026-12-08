package br.com.wedding.api.admin.overview.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminFamiliesResponse {

    private final List<Family> families;
    private final int page;
    private final int size;
    private final long total;

    @Getter
    @AllArgsConstructor
    public static class Family {
        private final UUID id;
        private final String name;
        private final long members;
        private final long suppliers;
        private final long confirmed;
        private final long pending;
        private final long declined;
        private final long expired;
        private final long paidOrders;
        private final long pendingOrders;
        private final long paidOrdersWithoutDonor;
        private final long receivedUnits;
        private final BigDecimal paidOrderAmount;
    }

    @Getter
    @Builder
    public static class Details {
        private final List<Member> members;
        private final List<OrderItem> orders;
        private final boolean moreOrders;
    }

    @Getter
    @AllArgsConstructor
    public static class Member {
        private final UUID id;
        private final String name;
        private final String rsvpStatus;
        private final boolean child;
        private final boolean supplier;
    }

    @Getter
    @AllArgsConstructor
    public static class OrderItem {
        private final UUID id;
        private final UUID itemId;
        private final String giftName;
        private final int quantity;
        private final String status;
        private final String method;
        private final BigDecimal amount;
        private final OffsetDateTime createdAt;
        private final String gatewayOrderId;
        private final String donorName;
        private final BigDecimal partialRefundAmount;
    }
}
