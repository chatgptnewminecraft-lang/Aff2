package ru.terramine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProgressionMathTest {
    private static final long CAP=Long.MAX_VALUE/2L;

    @Test
    void addsNormallyBelowCap() {
        assertEquals(150L,ProgressionMath.saturatedAdd(100L,50L,CAP));
    }

    @Test
    void saturatesInsteadOfOverflowing() {
        assertEquals(CAP,ProgressionMath.saturatedAdd(CAP-10L,Long.MAX_VALUE,CAP));
    }

    @Test
    void clampsInvalidNegativeCounters() {
        assertEquals(25L,ProgressionMath.saturatedAdd(-100L,25L,CAP));
        assertEquals(100L,ProgressionMath.saturatedAdd(100L,-25L,CAP));
    }

    @Test
    void clampsCurrentAboveCap() {
        assertEquals(CAP,ProgressionMath.saturatedAdd(Long.MAX_VALUE,100L,CAP));
    }

    @Test
    void supportsZeroCap() {
        assertEquals(0L,ProgressionMath.saturatedAdd(5L,7L,0L));
    }

    @Test
    void rejectsNegativeCap() {
        assertThrows(IllegalArgumentException.class,()->ProgressionMath.saturatedAdd(0L,1L,-1L));
    }
}
