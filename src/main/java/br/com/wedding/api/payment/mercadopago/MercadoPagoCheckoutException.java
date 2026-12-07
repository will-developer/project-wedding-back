package br.com.wedding.api.payment.mercadopago;

import java.io.Serial;

import lombok.Getter;

public class MercadoPagoCheckoutException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    @Getter
    private final boolean rejected;

    public MercadoPagoCheckoutException(String message) {
        this(message, false);
    }

    MercadoPagoCheckoutException(String message, boolean rejected) {
        super(message);
        this.rejected = rejected;
    }
}
