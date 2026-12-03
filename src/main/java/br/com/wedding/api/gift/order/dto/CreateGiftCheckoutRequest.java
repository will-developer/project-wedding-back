package br.com.wedding.api.gift.order.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateGiftCheckoutRequest {

    @NotNull
    private UUID giftId;
}
