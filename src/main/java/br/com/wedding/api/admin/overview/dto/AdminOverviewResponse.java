package br.com.wedding.api.admin.overview.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AdminOverviewResponse {

    private final Instant updatedAt;
    private final Attendance attendance;
    private final Contributions contributions;
    private final Inventory inventory;
    private final List<StockItem> lowStock;
    private final List<AttentionOrder> attention;

    @Getter
    @AllArgsConstructor
    public static class Attendance {
        private final long invited;
        private final long confirmed;
        private final long confirmedAdults;
        private final long confirmedChildren;
        private final long suppliers;
        private final long confirmedSuppliers;
        private final long pending;
        private final long declined;
        private final long expired;
        private final long families;
        private final long familiesAwaitingReply;
        private final long partialReplies;
    }

    @Getter
    @AllArgsConstructor
    public static class Contributions {
        private final long familiesWithGift;
        private final long familiesWithPendingOrder;
        private final long paidOrders;
        private final long identifiedDonors;
        private final long paidOrdersWithoutDonor;
        private final long pendingOrders;
        private final long expiredReservations;
        private final long canceledOrders;
        private final long refundedOrders;
        private final long pixOrders;
        private final long cardOrders;
        private final BigDecimal paidOrderAmount;
        private final long partialRefundOrders;
        private final BigDecimal knownPartialRefundAmount;
        private final long chargebackOrders;
    }

    @Getter
    @AllArgsConstructor
    public static class Inventory {
        private final long activeGifts;
        private final long availableUnits;
        private final long reservedUnits;
        private final long soldOutGifts;
    }

    @Getter
    @AllArgsConstructor
    public static class StockItem {
        private final UUID id;
        private final String name;
        private final int available;
        private final long reserved;
    }

    @Getter
    @AllArgsConstructor
    public static class AttentionOrder {
        private final UUID id;
        private final UUID familyId;
        private final String familyName;
        private final String status;
        private final BigDecimal amount;
        private final OffsetDateTime createdAt;
        private final boolean reservationExpired;
    }
}
