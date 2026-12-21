package ru.terramine.core;

/** Overflow-safe non-negative counters used by player progression. */
final class ProgressionMath {
    private ProgressionMath() {}

    static long saturatedAdd(long current,long increment,long cap) {
        if(cap<0L) throw new IllegalArgumentException("cap must be non-negative");
        long safeCurrent=Math.max(0L,Math.min(current,cap));
        long safeIncrement=Math.max(0L,increment);
        if(safeIncrement>=cap-safeCurrent) return cap;
        return safeCurrent+safeIncrement;
    }
}
