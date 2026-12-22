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
    @Test void freePriceRequiresExplicitApproval() {
        assertFalse(EconomyPricePolicy.isConfiguredPrice(0L,false));
        assertTrue(EconomyPricePolicy.isConfiguredPrice(0L,true));
        assertTrue(EconomyPricePolicy.isConfiguredPrice(100L,false));
        assertFalse(EconomyPricePolicy.isConfiguredPrice(-1L,true));
    }
    @Test void safeDeltaValidatesBothBalances() {
        assertEquals(50L,EconomyPricePolicy.safeDelta(150L,100L));
        assertEquals(-100L,EconomyPricePolicy.safeDelta(0L,100L));
        assertEquals(Long.MIN_VALUE,EconomyPricePolicy.safeDelta(EconomyPricePolicy.MAX_TM_BALANCE+1L,0L));
    }
}
