package br.com.wedding.api.gift.order.dto;

import java.util.List;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftCheckoutQuotesResponse {

    private final boolean available;
    private final List<GiftCheckoutQuote> options;
}
