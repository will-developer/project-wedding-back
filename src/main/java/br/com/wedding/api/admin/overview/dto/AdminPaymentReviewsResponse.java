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
public class AdminPaymentReviewsResponse {

    private final List<Review> reviews;
    private final int page;
    private final int size;
    private final long total;

    @Getter
    @AllArgsConstructor
    public static class Review {
        private final UUID orderId;
        private final UUID familyId;
        private final String familyName;
        private final String gatewayOrderId;
        private final BigDecimal orderAmount;
        private final OffsetDateTime detectedAt;
        private final String paymentAdjustment;
    }
}
