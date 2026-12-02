package br.com.wedding.api.gift.category.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class GiftCategoryRequest {

    @NotBlank
    @Size(max = 80)
    private String name;

    @NotNull
    @Min(0)
    private Integer displayOrder;
}
