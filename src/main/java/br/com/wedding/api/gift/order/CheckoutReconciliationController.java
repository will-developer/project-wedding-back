package br.com.wedding.api.gift.order;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CheckoutReconciliationController {
    private final GiftCheckoutReconciliation reconciliation;
    private final String token;

    CheckoutReconciliationController(GiftCheckoutReconciliation reconciliation,
            @Value("${app.mercado-pago.reconciliation-token:}") String token) {
        this.reconciliation = reconciliation;
        this.token = token;
    }

    @PostMapping("/api/internal/checkout/reconcile")
    ResponseEntity<Void> reconcile(@RequestHeader(name = "X-Reconciliation-Token", defaultValue = "") String provided) {
        if (token.isBlank()) {
            return ResponseEntity.notFound().build();
        }
        if (!MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return reconciliation.runBackground()
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
}
