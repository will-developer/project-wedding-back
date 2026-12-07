package br.com.wedding.api.payment.mercadopago;

import java.io.Serial;

public class MercadoPagoCheckoutException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public MercadoPagoCheckoutException(String message) {
        super(message);
    }

    public static class Rejected extends MercadoPagoCheckoutException {
        @Serial
        private static final long serialVersionUID = 1L;

        public Rejected() {
            super("Mercado Pago rejected the checkout request with HTTP 400.");
        }
    }
}
