package br.com.wedding.api.guest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CreateGuestRequest {

    @NotBlank
    @Size(max = 160)
    private String name;

    @NotNull
    private Boolean isChild;

    private Boolean isSupplier;

    public String getName() { return name; }

    public void setName(String name) { this.name = name; }

    public Boolean getIsChild() { return isChild; }

    public void setIsChild(Boolean isChild) { this.isChild = isChild; }

    public Boolean getIsSupplier() { return isSupplier; }

    public void setIsSupplier(Boolean isSupplier) { this.isSupplier = isSupplier; }
}
