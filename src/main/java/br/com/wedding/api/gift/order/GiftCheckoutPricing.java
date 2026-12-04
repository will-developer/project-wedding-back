package br.com.wedding.api.gift.order;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import br.com.wedding.api.common.exceptions.ApplicationExceptions.GiftCheckoutUnavailableException;
import br.com.wedding.api.gift.order.dto.GiftCheckoutQuote;
import br.com.wedding.api.payment.GiftPaymentMethod;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GiftCheckoutPricing {

    private final Map<GiftPaymentMethod, BigDecimal> rates = new EnumMap<>(GiftPaymentMethod.class);
    private final int creditCardInterestFreeInstallments;

    GiftCheckoutPricing(@Value("${app.mercado-pago.pix-enabled}") boolean pixEnabled,
            @Value("${app.mercado-pago.pix-fee-percent}") String pix,
            @Value("${app.mercado-pago.credit-card-fee-percent}") String creditCard,
            @Value("${app.mercado-pago.credit-card-three-installment-fee-percent}") String creditCardThreeInstallments,
            @Value("${app.mercado-pago.credit-card-interest-free-installments}") int creditCardInterestFreeInstallments) {
        if (creditCardInterestFreeInstallments < 0 || creditCardInterestFreeInstallments > 12) {
            throw new IllegalArgumentException("Invalid number of interest-free installments.");
        }
        this.creditCardInterestFreeInstallments = creditCardInterestFreeInstallments;
        if (pixEnabled) {
            register(GiftPaymentMethod.PIX, pix);
        }
        if (!creditCard.isBlank()) {
            String cardFee = creditCardInterestFreeInstallments == 3 && !creditCardThreeInstallments.isBlank()
                    ? creditCardThreeInstallments : creditCard;
            register(GiftPaymentMethod.CREDIT_CARD, cardFee);
        }
    }

    public List<GiftCheckoutQuote> quotes(BigDecimal price) {
        return rates.keySet().stream().map(method -> quote(price, method)).toList();
    }

    boolean supports(GiftPaymentMethod method) {
        return rates.containsKey(method);
    }

    GiftCheckoutQuote quote(BigDecimal price, GiftPaymentMethod method) {
        BigDecimal rate = rates.get(method);
        if (rate == null) {
            throw new GiftCheckoutUnavailableException();
        }
        BigDecimal total = price.divide(BigDecimal.ONE.subtract(rate), 2, RoundingMode.CEILING);
        return GiftCheckoutQuote.builder().method(method).giftAmount(price)
                .feeAmount(total.subtract(price)).totalAmount(total)
                .interestFreeInstallments(method == GiftPaymentMethod.CREDIT_CARD ? creditCardInterestFreeInstallments : 0)
                .build();
    }

    private void register(GiftPaymentMethod method, String percentage) {
        if (percentage.isBlank()) {
            return;
        }
        BigDecimal rate = new BigDecimal(percentage.strip()).stripTrailingZeros();
        if (rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) >= 0 || rate.scale() > 2) {
            throw new IllegalArgumentException("Invalid checkout fee for " + method);
        }
        rates.put(method, rate.movePointLeft(2));
    }
}
