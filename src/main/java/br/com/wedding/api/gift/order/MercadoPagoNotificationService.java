package br.com.wedding.api.gift.order;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutException;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
class MercadoPagoNotificationService {
    private final JdbcClient jdbc;
    private final GiftCheckoutLifecycleService lifecycle;
    private final Clock clock;

    @Transactional
    public void enqueue(String gatewayOrderId, String requestId) {
        jdbc.sql("""
                insert into mercado_pago_notification
                    (gateway_order_id, request_id, received_at, next_attempt_at, attempts)
                values (:gatewayId, :requestId, :now, :now, 0)
                on conflict (gateway_order_id, request_id) do nothing
                """).param("gatewayId", gatewayOrderId).param("requestId", requestId)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC)).update();
    }

    @Transactional
    public boolean processNext() {
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        Notification notification = jdbc.sql("""
                select gateway_order_id, request_id, attempts from mercado_pago_notification
                where processed_at is null and next_attempt_at <= :now
                order by next_attempt_at, received_at, gateway_order_id, request_id
                limit 1 for update skip locked
                """).param("now", now).query(Notification.class).optional().orElse(null);
        if (notification == null) {
            return false;
        }
        boolean processed;
        try {
            processed = lifecycle.reconcileNotification(notification.getGatewayOrderId());
        } catch (MercadoPagoCheckoutException e) {
            processed = false;
        }
        int attempts = notification.getAttempts() + 1;
        if (!processed && (attempts == 6 || attempts % 24 == 0)) {
            log.warn("Payment notification still pending after {} attempts: order={}", attempts,
                    notification.getGatewayOrderId());
        }
        jdbc.sql("""
                update mercado_pago_notification set processed_at = :processedAt,
                    next_attempt_at = :retryAt, attempts = :attempts
                where gateway_order_id = :gatewayId and request_id = :requestId
                """).param("processedAt", processed ? now : null)
                .param("retryAt", now.plus(Math.min(60, 1L << Math.min(attempts - 1, 6)), ChronoUnit.MINUTES))
                .param("attempts", attempts).param("gatewayId", notification.getGatewayOrderId())
                .param("requestId", notification.getRequestId()).update();
        return true;
    }

    @Getter
    @AllArgsConstructor
    static class Notification {
        private final String gatewayOrderId;
        private final String requestId;
        private final int attempts;
    }
}
