package br.com.wedding.api.gift.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import br.com.wedding.api.gift.order.dto.GiftCheckoutQuote;
import br.com.wedding.api.payment.GiftPaymentMethod;
import org.junit.jupiter.api.Test;

class GiftCheckoutPricingTests {

    @Test
    void skipsPixWhenDisabledDespiteHavingARate() {
        GiftCheckoutPricing pricing = new GiftCheckoutPricing(false, "0.99", "4.98");

        assertThat(pricing.supports(GiftPaymentMethod.PIX)).isFalse();
        assertThat(pricing.quotes(BigDecimal.TEN)).extracting(GiftCheckoutQuote::getMethod)
                .containsExactly(GiftPaymentMethod.CREDIT_CARD);
    }
}
