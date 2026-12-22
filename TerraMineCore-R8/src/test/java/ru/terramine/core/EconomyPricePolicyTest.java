package ru.terramine.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EconomyPricePolicyTest {
    @Test void checkedSaleMath() {
        assertEquals(500L,EconomyPricePolicy.saleTotal(10L,50L));
        assertEquals(-1L,EconomyPricePolicy.saleTotal(0L,50L));
        assertEquals(-1L,EconomyPricePolicy.saleTotal(Long.MAX_VALUE,2L));
        assertEquals(-1L,EconomyPricePolicy.saleTotal(EconomyPricePolicy.MAX_TM_BALANCE,2L));
    }
    @Test void checkedBalanceMath() {
        assertEquals(150L,EconomyPricePolicy.balanceAfter(100L,50L));
        assertEquals(50L,EconomyPricePolicy.balanceAfter(100L,-50L));
        assertEquals(-1L,EconomyPricePolicy.balanceAfter(10L,-11L));
        assertEquals(-1L,EconomyPricePolicy.balanceAfter(EconomyPricePolicy.MAX_TM_BALANCE,1L));
    }
}
