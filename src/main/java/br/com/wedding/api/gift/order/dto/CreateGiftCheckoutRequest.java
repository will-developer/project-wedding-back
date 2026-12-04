package br.com.wedding.api.gift.order.dto;

import java.math.BigDecimal;
import java.util.UUID;

import br.com.wedding.api.payment.GiftPaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateGiftCheckoutRequest {

    @NotNull
    private UUID giftId;

    @NotNull
    private GiftPaymentMethod method;

    @NotNull
    @DecimalMin("0.01")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal expectedTotal;

    private UUID donorGuestId;
}
