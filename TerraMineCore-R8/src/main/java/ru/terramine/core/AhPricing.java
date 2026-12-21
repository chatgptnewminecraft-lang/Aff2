package ru.terramine.core;

/**
 * Pure price calculation for TerraMine's private /ah buyback.
 * The base price is per one item; every unit is bought back for 2x.
 */
final class AhPricing {
    private AhPricing() {}

    static long unitPrice(long basePrice) {
        if (basePrice <= 0L) return -1L;
        try {
            return Math.multiplyExact(basePrice, 2L);
        } catch (ArithmeticException ex) {
            return -1L;
        }
    }

    static long totalPrice(long basePrice, int amount) {
        if (amount <= 0) return -1L;
        long perUnit = unitPrice(basePrice);
        if (perUnit <= 0L) return -1L;
        try {
            return Math.multiplyExact(perUnit, (long) amount);
        } catch (ArithmeticException ex) {
            return -1L;
        }
    }
}
