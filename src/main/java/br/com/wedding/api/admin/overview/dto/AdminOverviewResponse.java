package br.com.wedding.api.admin.overview.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class AdminOverviewResponse {

    private final Instant updatedAt;
    private final Attendance attendance;
    private final Contributions contributions;
    private final Inventory inventory;
    private final List<StockItem> lowStock;
    private final List<AttentionOrder> attention;

    public AdminOverviewResponse(Instant updatedAt, Attendance attendance, Contributions contributions,
            Inventory inventory, List<StockItem> lowStock, List<AttentionOrder> attention) {
        this.updatedAt = updatedAt;
        this.attendance = attendance;
        this.contributions = contributions;
        this.inventory = inventory;
        this.lowStock = lowStock;
        this.attention = attention;
    }

    public Instant getUpdatedAt() { return updatedAt; }
    public Attendance getAttendance() { return attendance; }
    public Contributions getContributions() { return contributions; }
    public Inventory getInventory() { return inventory; }
    public List<StockItem> getLowStock() { return lowStock; }
    public List<AttentionOrder> getAttention() { return attention; }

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

        public Attendance(long invited, long confirmed, long confirmedAdults, long confirmedChildren,
                long suppliers, long confirmedSuppliers, long pending, long declined, long expired, long families,
                long familiesAwaitingReply, long partialReplies) {
            this.invited = invited;
            this.confirmed = confirmed;
            this.confirmedAdults = confirmedAdults;
            this.confirmedChildren = confirmedChildren;
            this.suppliers = suppliers;
            this.confirmedSuppliers = confirmedSuppliers;
            this.pending = pending;
            this.declined = declined;
            this.expired = expired;
            this.families = families;
            this.familiesAwaitingReply = familiesAwaitingReply;
            this.partialReplies = partialReplies;
        }

        public long getInvited() { return invited; }
        public long getConfirmed() { return confirmed; }
        public long getConfirmedAdults() { return confirmedAdults; }
        public long getConfirmedChildren() { return confirmedChildren; }
        public long getSuppliers() { return suppliers; }
        public long getConfirmedSuppliers() { return confirmedSuppliers; }
        public long getPending() { return pending; }
        public long getDeclined() { return declined; }
        public long getExpired() { return expired; }
        public long getFamilies() { return families; }
        public long getFamiliesAwaitingReply() { return familiesAwaitingReply; }
        public long getPartialReplies() { return partialReplies; }
    }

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

        public Contributions(long familiesWithGift, long familiesWithPendingOrder, long paidOrders,
                long identifiedDonors, long paidOrdersWithoutDonor, long pendingOrders, long expiredReservations,
                long canceledOrders, long refundedOrders, long pixOrders, long cardOrders,
                BigDecimal paidOrderAmount) {
            this.familiesWithGift = familiesWithGift;
            this.familiesWithPendingOrder = familiesWithPendingOrder;
            this.paidOrders = paidOrders;
            this.identifiedDonors = identifiedDonors;
            this.paidOrdersWithoutDonor = paidOrdersWithoutDonor;
            this.pendingOrders = pendingOrders;
            this.expiredReservations = expiredReservations;
            this.canceledOrders = canceledOrders;
            this.refundedOrders = refundedOrders;
            this.pixOrders = pixOrders;
            this.cardOrders = cardOrders;
            this.paidOrderAmount = paidOrderAmount;
        }

        public long getFamiliesWithGift() { return familiesWithGift; }
        public long getFamiliesWithPendingOrder() { return familiesWithPendingOrder; }
        public long getPaidOrders() { return paidOrders; }
        public long getIdentifiedDonors() { return identifiedDonors; }
        public long getPaidOrdersWithoutDonor() { return paidOrdersWithoutDonor; }
        public long getPendingOrders() { return pendingOrders; }
        public long getExpiredReservations() { return expiredReservations; }
        public long getCanceledOrders() { return canceledOrders; }
        public long getRefundedOrders() { return refundedOrders; }
        public long getPixOrders() { return pixOrders; }
        public long getCardOrders() { return cardOrders; }
        public BigDecimal getPaidOrderAmount() { return paidOrderAmount; }
    }

    public static class Inventory {
        private final long activeGifts;
        private final long availableUnits;
        private final long reservedUnits;
        private final long soldOutGifts;

        public Inventory(long activeGifts, long availableUnits, long reservedUnits, long soldOutGifts) {
            this.activeGifts = activeGifts;
            this.availableUnits = availableUnits;
            this.reservedUnits = reservedUnits;
            this.soldOutGifts = soldOutGifts;
        }

        public long getActiveGifts() { return activeGifts; }
        public long getAvailableUnits() { return availableUnits; }
        public long getReservedUnits() { return reservedUnits; }
        public long getSoldOutGifts() { return soldOutGifts; }
    }

    public static class StockItem {
        private final UUID id;
        private final String name;
        private final int available;
        private final long reserved;

        public StockItem(UUID id, String name, int available, long reserved) {
            this.id = id;
            this.name = name;
            this.available = available;
            this.reserved = reserved;
        }

        public UUID getId() { return id; }
        public String getName() { return name; }
        public int getAvailable() { return available; }
        public long getReserved() { return reserved; }
    }

    public static class AttentionOrder {
        private final UUID id;
        private final UUID familyId;
        private final String familyName;
        private final String status;
        private final BigDecimal amount;
        private final OffsetDateTime createdAt;
        private final boolean reservationExpired;

        public AttentionOrder(UUID id, UUID familyId, String familyName, String status, BigDecimal amount,
                OffsetDateTime createdAt, boolean reservationExpired) {
            this.id = id;
            this.familyId = familyId;
            this.familyName = familyName;
            this.status = status;
            this.amount = amount;
            this.createdAt = createdAt;
            this.reservationExpired = reservationExpired;
        }

        public UUID getId() { return id; }
        public UUID getFamilyId() { return familyId; }
        public String getFamilyName() { return familyName; }
        public String getStatus() { return status; }
        public BigDecimal getAmount() { return amount; }
        public OffsetDateTime getCreatedAt() { return createdAt; }
        public boolean isReservationExpired() { return reservationExpired; }
    }
}
