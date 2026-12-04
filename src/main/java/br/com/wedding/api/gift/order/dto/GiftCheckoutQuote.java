package br.com.wedding.api.gift.order.dto;

import java.math.BigDecimal;

import br.com.wedding.api.payment.GiftPaymentMethod;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftCheckoutQuote {

    private final GiftPaymentMethod method;
    private final BigDecimal giftAmount;
    private final BigDecimal feeAmount;
    private final BigDecimal totalAmount;
    private final int interestFreeInstallments;
}
