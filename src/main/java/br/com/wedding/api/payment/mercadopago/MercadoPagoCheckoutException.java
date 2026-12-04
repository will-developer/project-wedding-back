package br.com.wedding.api.payment.mercadopago;

import java.io.Serial;

public class MercadoPagoCheckoutException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final boolean rejected;

    public MercadoPagoCheckoutException(String message) {
        this(message, false);
    }

    MercadoPagoCheckoutException(String message, boolean rejected) {
        super(message);
        this.rejected = rejected;
    }

    public boolean isRejected() {
        return rejected;
    }
}
