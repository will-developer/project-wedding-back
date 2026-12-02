package br.com.wedding.api.gift.category.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftCategoryDeletionResponse {
    private final long giftCount;
}
