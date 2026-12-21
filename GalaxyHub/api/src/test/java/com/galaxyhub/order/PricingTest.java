package com.galaxyhub.order;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingTest {
    @Test
    void lineTotalIsUnitPriceTimesQuantityInPaise() {
        assertThat(Pricing.lineTotal(12999900, 2)).isEqualTo(25999800);
    }

    @Test
    void totalIsSumOfLinesWithNoTaxOrDelivery() {
        long total = Pricing.total(List.of(new Pricing.Line(12999900, 1), new Pricing.Line(7999900, 3), new Pricing.Line(100, 5)));
        assertThat(total).isEqualTo(12999900 + 3 * 7999900 + 500);
    }

    @Test
    void rejectsNonPositiveValuesAndOverflow() {
        assertThatThrownBy(() -> Pricing.lineTotal(0, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Pricing.lineTotal(100, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Pricing.lineTotal(Long.MAX_VALUE, 2)).isInstanceOf(ArithmeticException.class);
    }
}
