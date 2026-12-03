package br.com.wedding.api.payment.mercadopago;

import java.io.Serial;

public class MercadoPagoCheckoutException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public MercadoPagoCheckoutException(String message) {
        super(message);
    }
}
