package ru.terramine.core;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Price calculation for TerraMine's private /ah buyback.
 * First item costs 2x base. Each further item increases by a configured
 * percentage of the base price, so bulk stacks cost more than a linear 2x.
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
        return totalPrice(basePrice,amount,1.0);
    }

    /**
     * premiumPercentPerExtraItem is the percentage of basePrice added to
     * each successive unit: 1 item=2.00x, 2nd=2.01x, 3rd=2.02x, etc.
     * Total is rounded up to a whole TM coin.
     */
    /**
     * Returns the largest amount that can be merged into an existing stack
     * without exceeding its stack limit or producing an unbuyable /ah total.
     */
    static int maxMergeAmount(long basePrice,int existingAmount,int incomingAmount,int maxStack,
                              double premiumPercentPerExtraItem) {
        if(existingAmount<0 || incomingAmount<=0 || maxStack<=existingAmount) return 0;
        int maximum=Math.min(incomingAmount,maxStack-existingAmount);
        for(int merge=maximum;merge>0;merge--) {
            if(totalPrice(basePrice,existingAmount+merge,premiumPercentPerExtraItem)>0) return merge;
        }
        return 0;
    }

    static long totalPrice(long basePrice, int amount, double premiumPercentPerExtraItem) {
        if (basePrice <= 0L || amount <= 0 || !Double.isFinite(premiumPercentPerExtraItem)
            || premiumPercentPerExtraItem < 0.0 || premiumPercentPerExtraItem > 1000.0) return -1L;

        try {
            BigDecimal base=BigDecimal.valueOf(basePrice);
            BigDecimal quantity=BigDecimal.valueOf(amount);
            BigDecimal linear=base.multiply(quantity).multiply(BigDecimal.valueOf(2L));
            BigDecimal extraIndexSum=quantity.multiply(BigDecimal.valueOf(amount-1L));
            BigDecimal surcharge=base.multiply(extraIndexSum)
                .multiply(BigDecimal.valueOf(premiumPercentPerExtraItem))
                .divide(BigDecimal.valueOf(200L),0,RoundingMode.CEILING);
            BigDecimal total=linear.add(surcharge);
            if(total.signum()<=0 || total.compareTo(BigDecimal.valueOf(Long.MAX_VALUE))>0) return -1L;
            return total.longValueExact();
        } catch (ArithmeticException ex) {
            return -1L;
        }
    }
}
