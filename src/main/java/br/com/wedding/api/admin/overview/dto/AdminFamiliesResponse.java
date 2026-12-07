package br.com.wedding.api.admin.overview.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public class AdminFamiliesResponse {

    private final List<Family> families;
    private final int page;
    private final int size;
    private final long total;

    public AdminFamiliesResponse(List<Family> families, int page, int size, long total) {
        this.families = families;
        this.page = page;
        this.size = size;
        this.total = total;
    }

    public List<Family> getFamilies() { return families; }
    public int getPage() { return page; }
    public int getSize() { return size; }
    public long getTotal() { return total; }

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

        public Family(UUID id, String name, long members, long suppliers, long confirmed, long pending,
                long declined, long expired, long paidOrders, long pendingOrders, long paidOrdersWithoutDonor,
                long receivedUnits, BigDecimal paidOrderAmount) {
            this.id = id;
            this.name = name;
            this.members = members;
            this.suppliers = suppliers;
            this.confirmed = confirmed;
            this.pending = pending;
            this.declined = declined;
            this.expired = expired;
            this.paidOrders = paidOrders;
            this.pendingOrders = pendingOrders;
            this.paidOrdersWithoutDonor = paidOrdersWithoutDonor;
            this.receivedUnits = receivedUnits;
            this.paidOrderAmount = paidOrderAmount;
        }

        public UUID getId() { return id; }
        public String getName() { return name; }
        public long getMembers() { return members; }
        public long getSuppliers() { return suppliers; }
        public long getConfirmed() { return confirmed; }
        public long getPending() { return pending; }
        public long getDeclined() { return declined; }
        public long getExpired() { return expired; }
        public long getPaidOrders() { return paidOrders; }
        public long getPendingOrders() { return pendingOrders; }
        public long getPaidOrdersWithoutDonor() { return paidOrdersWithoutDonor; }
        public long getReceivedUnits() { return receivedUnits; }
        public BigDecimal getPaidOrderAmount() { return paidOrderAmount; }
    }

    public static class Details {
        private final List<Member> members;
        private final List<OrderItem> orders;
        private final boolean moreOrders;

        public Details(List<Member> members, List<OrderItem> orders, boolean moreOrders) {
            this.members = members;
            this.orders = orders;
            this.moreOrders = moreOrders;
        }

        public List<Member> getMembers() { return members; }
        public List<OrderItem> getOrders() { return orders; }
        public boolean isMoreOrders() { return moreOrders; }
    }

    public static class Member {
        private final UUID id;
        private final String name;
        private final String rsvpStatus;
        private final boolean child;
        private final boolean supplier;

        public Member(UUID id, String name, String rsvpStatus, boolean child, boolean supplier) {
            this.id = id;
            this.name = name;
            this.rsvpStatus = rsvpStatus;
            this.child = child;
            this.supplier = supplier;
        }

        public UUID getId() { return id; }
        public String getName() { return name; }
        public String getRsvpStatus() { return rsvpStatus; }
        public boolean isChild() { return child; }
        public boolean isSupplier() { return supplier; }
    }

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

        public OrderItem(UUID id, UUID itemId, String giftName, int quantity, String status, String method,
                BigDecimal amount, OffsetDateTime createdAt, String gatewayOrderId, String donorName) {
            this.id = id;
            this.itemId = itemId;
            this.giftName = giftName;
            this.quantity = quantity;
            this.status = status;
            this.method = method;
            this.amount = amount;
            this.createdAt = createdAt;
            this.gatewayOrderId = gatewayOrderId;
            this.donorName = donorName;
        }

        public UUID getId() { return id; }
        public UUID getItemId() { return itemId; }
        public String getGiftName() { return giftName; }
        public int getQuantity() { return quantity; }
        public String getStatus() { return status; }
        public String getMethod() { return method; }
        public BigDecimal getAmount() { return amount; }
        public OffsetDateTime getCreatedAt() { return createdAt; }
        public String getGatewayOrderId() { return gatewayOrderId; }
        public String getDonorName() { return donorName; }
    }
}
