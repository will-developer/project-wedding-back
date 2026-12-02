package br.com.wedding.api.gift.dto;

import java.math.BigDecimal;
import java.util.UUID;

import br.com.wedding.api.gift.category.dto.GiftCategoryResponse;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftResponse {

    private final UUID id;

    private final UUID eventId;

    private final GiftCategoryResponse category;

    private final String name;

    private final String description;

    private final String imageUrl;

    private final BigDecimal price;

    private final Integer totalQuantity;

    private final Integer availableQuantity;

    private final boolean active;
}
