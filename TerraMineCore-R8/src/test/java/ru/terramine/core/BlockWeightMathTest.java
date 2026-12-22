package ru.terramine.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BlockWeightMathTest {
    @Test void sumsOnlyValidBoundedWeights() {
        assertEquals(6L,BlockWeightMath.totalWeight(new long[]{1,2,3}));
        assertEquals(0L,BlockWeightMath.totalWeight(new long[]{1,-1,3}));
        assertEquals(0L,BlockWeightMath.totalWeight(new long[]{1,BlockWeightMath.MAX_WEIGHT_PER_BLOCK+1}));
    }
    @Test void selectsWeightedIntervals() {
        long[] weights={2,0,3};
        assertEquals(0,BlockWeightMath.chooseIndex(weights,0));
        assertEquals(0,BlockWeightMath.chooseIndex(weights,1));
        assertEquals(2,BlockWeightMath.chooseIndex(weights,2));
        assertEquals(2,BlockWeightMath.chooseIndex(weights,4));
        assertEquals(-1,BlockWeightMath.chooseIndex(weights,5));
        assertEquals(-1,BlockWeightMath.chooseIndex(weights,-1));
    }
    @Test void reportsEffectiveProbabilities() {
        assertEquals(40.0,BlockWeightMath.percentage(new long[]{2,0,3},0),0.0001);
        assertEquals(60.0,BlockWeightMath.percentage(new long[]{2,0,3},2),0.0001);
        assertEquals(0.0,BlockWeightMath.percentage(new long[]{0,0},0),0.0001);
    }
}
