package br.com.wedding.api.gift.order.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftPaymentReviewResponse {

    private final boolean paymentUnderReview;
}
