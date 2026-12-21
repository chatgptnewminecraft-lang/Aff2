package ru.terramine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AhPricingTest {
    @Test
    void chargesDoubleBasePriceForOneItem() {
        assertEquals(100_000L, AhPricing.totalPrice(50_000L, 1));
    }

    @Test
    void chargesEveryUnitInAStackOfSixtyFour() {
        assertEquals(6_400_000L, AhPricing.totalPrice(50_000L, 64));
    }

    @Test
    void chargesEveryUnitInAStackOfSixtyFive() {
        assertEquals(6_500_000L, AhPricing.totalPrice(50_000L, 65));
    }

    @Test
    void rejectsZeroOrNegativePriceAndAmount() {
        assertEquals(-1L, AhPricing.totalPrice(0L, 1));
        assertEquals(-1L, AhPricing.totalPrice(-1L, 1));
        assertEquals(-1L, AhPricing.totalPrice(50_000L, 0));
        assertEquals(-1L, AhPricing.totalPrice(50_000L, -1));
    }

    @Test
    void rejectsPerUnitPriceOverflow() {
        assertEquals(-1L, AhPricing.totalPrice(Long.MAX_VALUE, 1));
    }

    @Test
    void rejectsWholeStackPriceOverflow() {
        assertEquals(-1L, AhPricing.totalPrice(Long.MAX_VALUE / 4L, 3));
    }

    @Test
    void acceptsLargestRepresentableEvenPerUnitPriceForOneItem() {
        assertEquals(Long.MAX_VALUE - 1L, AhPricing.totalPrice((Long.MAX_VALUE - 1L) / 2L, 1));
    }
}
