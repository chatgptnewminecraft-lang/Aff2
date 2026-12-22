package ru.terramine.core;

/** Deterministic weighted-selection math used by mine block regeneration. */
final class BlockWeightMath {
    static final long MAX_WEIGHT_PER_BLOCK=1_000_000L;
    private BlockWeightMath() {}
    static long totalWeight(long[] weights) {
        if(weights==null) return 0L;
        long total=0L;
        for(long weight:weights) {
            if(weight<0L || weight>MAX_WEIGHT_PER_BLOCK) return 0L;
            try { total=Math.addExact(total,weight); } catch(ArithmeticException ex) { return 0L; }
        }
        return total;
    }
    static int chooseIndex(long[] weights,long ticket) {
        long total=totalWeight(weights);
        if(total<=0L || ticket<0L || ticket>=total) return -1;
        long offset=ticket;
        for(int i=0;i<weights.length;i++) {
            if(offset<weights[i]) return i;
            offset-=weights[i];
        }
        return -1;
    }
    static double percentage(long[] weights,int index) {
        long total=totalWeight(weights);
        if(weights==null || index<0 || index>=weights.length || total<=0L) return 0.0;
        return weights[index]*100.0/total;
    }
}
