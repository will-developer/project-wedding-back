package br.com.wedding.api.gift.order;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MercadoPagoOrderWebhookController {

    private final MercadoPagoNotificationService notifications;
    private final String secret;

    MercadoPagoOrderWebhookController(MercadoPagoNotificationService notifications,
            @Value("${app.mercado-pago.webhook-secret}") String secret) {
        this.notifications = notifications;
        this.secret = secret;
    }

    @PostMapping("/api/webhooks/mercado-pago")
    ResponseEntity<Void> receive(@RequestParam(name = "data.id", required = false) String gatewayId,
            @RequestHeader(name = "x-request-id", required = false) String requestId,
            @RequestHeader(name = "x-signature", required = false) String signature) {
        if (secret.isBlank()) {
            return ResponseEntity.notFound().build();
        }
        if (gatewayId == null || !gatewayId.matches("(?i)ORD[A-Z0-9]{1,77}")
                || requestId == null || !requestId.matches("[a-zA-Z0-9-]{1,128}")
                || !isValid(gatewayId, requestId, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        notifications.enqueue(gatewayId.toUpperCase(Locale.ROOT), requestId);
        return ResponseEntity.ok().build();
    }

    private boolean isValid(String orderId, String requestId, String signature) {
        if (signature == null) {
            return false;
        }
        String timestamp = "";
        String hash = "";
        for (String item : signature.split(",")) {
            String[] parts = item.strip().split("=", 2);
            if (parts.length == 2 && "ts".equals(parts[0])) {
                timestamp = parts[1];
            } else if (parts.length == 2 && "v1".equals(parts[0])) {
                hash = parts[1];
            }
        }
        if (!timestamp.matches("[0-9]{1,16}") || !hash.matches("[a-fA-F0-9]{64}")) {
            return false;
        }
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String suffix = ";request-id:" + requestId + ";ts:" + timestamp + ";";
            byte[] received = HexFormat.of().parseHex(hash);
            String manifest = "id:" + orderId.toLowerCase(Locale.ROOT) + suffix;
            if (MessageDigest.isEqual(received, hmac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)))) {
                return true;
            }
            String originalCase = "id:" + orderId + suffix;
            return MessageDigest.isEqual(received, hmac.doFinal(originalCase.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Webhook signature verification is unavailable.", exception);
        }
    }
}
