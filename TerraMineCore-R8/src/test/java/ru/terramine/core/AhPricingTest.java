package ru.terramine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AhPricingTest {
    @Test
    void chargesExactlyDoubleBasePriceForOneItem() {
        assertEquals(100_000L, AhPricing.totalPrice(50_000L, 1));
    }

    @Test
    void appliesProgressivePremiumToSixtyFourItemStack() {
        // Base=50,000; first unit=100,000; next units rise by 500 TM each.
        assertEquals(7_408_000L, AhPricing.totalPrice(50_000L, 64));
        assertTrue(AhPricing.totalPrice(50_000L, 64)>64L*100_000L);
    }

    @Test
    void appliesProgressivePremiumToSixtyFiveItemStack() {
        assertEquals(7_540_000L, AhPricing.totalPrice(50_000L, 65));
    }

    @Test
    void configurableZeroPremiumKeepsTheLinearTwoTimesPrice() {
        assertEquals(6_400_000L, AhPricing.totalPrice(50_000L, 64, 0.0));
    }

    @Test
    void customPremiumChangesBulkTotal() {
        assertEquals(8_416_000L, AhPricing.totalPrice(50_000L, 64, 2.0));
    }

    @Test void supportsConfigurableBaseMultiplier() {
        assertEquals(75_000L,AhPricing.totalPrice(50_000L,1,1.5,0.0));
        assertEquals(100_500L,AhPricing.totalPrice(50_000L,2,1.0,1.0));
    }
    @Test void rejectsInvalidBaseMultiplier() {
        assertEquals(-1L,AhPricing.totalPrice(50_000L,1,0.0,1.0));
        assertEquals(-1L,AhPricing.totalPrice(50_000L,1,Double.NaN,1.0));
    }
    @Test
    void mergesIdenticalItemsIntoAnExistingStack() {
        assertEquals(1,AhPricing.maxMergeAmount(50_000L,63,1,64,1.0));
        assertEquals(32,AhPricing.maxMergeAmount(50_000L,32,40,64,1.0));
    }

    @Test
    void sixtyFourSingleBlockOverflowItemsBecomeOneProgressiveStack() {
        int stackAmount=1;
        for(int i=0;i<63;i++) {
            int merge=AhPricing.maxMergeAmount(50_000L,stackAmount,1,64,1.0);
            assertEquals(1,merge);
            stackAmount+=merge;
        }
        assertEquals(64,stackAmount);
        assertEquals(7_408_000L,AhPricing.totalPrice(50_000L,stackAmount));
        assertTrue(AhPricing.totalPrice(50_000L,stackAmount)>64L*100_000L);
    }

    @Test
    void doesNotMergePastTheMinecraftStackLimit() {
        assertEquals(0,AhPricing.maxMergeAmount(50_000L,64,1,64,1.0));
    }

    @Test
    void doesNotMergeWhenTheCombinedAhPriceWouldOverflow() {
        long base=(Long.MAX_VALUE/2L)-100L;
        assertEquals(0,AhPricing.maxMergeAmount(base,1,1,64,1.0));
    }

    @Test
    void rejectsZeroOrNegativePriceAndAmount() {
        assertEquals(-1L, AhPricing.totalPrice(0L, 1));
        assertEquals(-1L, AhPricing.totalPrice(-1L, 1));
        assertEquals(-1L, AhPricing.totalPrice(50_000L, 0));
        assertEquals(-1L, AhPricing.totalPrice(50_000L, -1));
    }

    @Test
    void rejectsInvalidPremium() {
        assertEquals(-1L, AhPricing.totalPrice(50_000L, 64, -1.0));
        assertEquals(-1L, AhPricing.totalPrice(50_000L, 64, 1001.0));
        assertEquals(-1L, AhPricing.totalPrice(50_000L, 64, Double.NaN));
    }

    @Test
    void rejectsPerUnitPriceOverflow() {
        assertEquals(-1L, AhPricing.totalPrice(Long.MAX_VALUE, 1));
    }

    @Test
    void rejectsWholeStackPriceOverflow() {
        assertEquals(-1L, AhPricing.totalPrice(Long.MAX_VALUE / 4L, 3));
        assertEquals(-1L, AhPricing.totalPrice(Long.MAX_VALUE / 4L, 2));
    }

    @Test
    void acceptsLargestRepresentableEvenPerUnitPriceForOneItem() {
        assertEquals(Long.MAX_VALUE - 1L, AhPricing.totalPrice((Long.MAX_VALUE - 1L) / 2L, 1));
    }
}
