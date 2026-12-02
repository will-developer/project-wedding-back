package br.com.wedding.api.gift.category.dto;

import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftCategoryResponse {

    private final UUID id;

    private final String name;

    private final int displayOrder;
}
