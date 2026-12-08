package br.com.wedding.api.gift.category.dto;

import java.util.UUID;

import br.com.wedding.api.gift.category.GiftCategory;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class GiftCategoryResponse {

    private final UUID id;

    private final String name;

    private final int displayOrder;

    public static GiftCategoryResponse from(GiftCategory category) {
        return builder()
                .id(category.getId())
                .name(category.getName())
                .displayOrder(category.getDisplayOrder())
                .build();
    }
}
