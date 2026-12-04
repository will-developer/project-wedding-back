package br.com.wedding.api.gift.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import br.com.wedding.api.gift.order.dto.GiftCheckoutQuote;
import br.com.wedding.api.payment.GiftPaymentMethod;
import org.junit.jupiter.api.Test;

class GiftCheckoutPricingTests {

    @Test
    void quotesFinalTotalsAndPublishesInstallmentsOnlyForCreditCard() {
        GiftCheckoutPricing pricing = new GiftCheckoutPricing(true, "0.99", "3.98", "8.61", 3);

        GiftCheckoutQuote pix = pricing.quote(new BigDecimal("390.00"), GiftPaymentMethod.PIX);
        GiftCheckoutQuote card = pricing.quote(new BigDecimal("390.00"), GiftPaymentMethod.CREDIT_CARD);

        assertThat(pix.getTotalAmount()).isEqualByComparingTo("393.90");
        assertThat(pix.getInterestFreeInstallments()).isZero();
        assertThat(card.getTotalAmount()).isEqualByComparingTo("426.75");
        assertThat(card.getInterestFreeInstallments()).isEqualTo(3);
    }

    @Test
    void keepsStandardCardRateUntilInterestFreeInstallmentsAreEnabled() {
        GiftCheckoutPricing pricing = new GiftCheckoutPricing(true, "0.99", "3.98", "8.61", 0);

        GiftCheckoutQuote card = pricing.quote(new BigDecimal("390.00"), GiftPaymentMethod.CREDIT_CARD);

        assertThat(card.getTotalAmount()).isEqualByComparingTo("406.17");
        assertThat(card.getInterestFreeInstallments()).isZero();
    }

    @Test
    void skipsPixWhenDisabledDespiteHavingARate() {
        GiftCheckoutPricing pricing = new GiftCheckoutPricing(false, "0.99", "4.98", "8.61", 0);

        assertThat(pricing.supports(GiftPaymentMethod.PIX)).isFalse();
        assertThat(pricing.quotes(BigDecimal.TEN)).extracting(GiftCheckoutQuote::getMethod)
                .containsExactly(GiftPaymentMethod.CREDIT_CARD);
    }
}
