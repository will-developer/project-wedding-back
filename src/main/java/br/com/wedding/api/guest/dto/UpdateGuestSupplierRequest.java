package br.com.wedding.api.guest.dto;

import jakarta.validation.constraints.NotNull;

public class UpdateGuestSupplierRequest {
    @NotNull
    private Boolean isSupplier;

    public Boolean getIsSupplier() { return isSupplier; }

    public void setIsSupplier(Boolean isSupplier) { this.isSupplier = isSupplier; }
}
