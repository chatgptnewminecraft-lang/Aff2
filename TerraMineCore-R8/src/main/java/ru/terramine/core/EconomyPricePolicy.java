package ru.terramine.core;

/** Checked arithmetic and common bounds for TerraMine's TM currency. */
final class EconomyPricePolicy {
    static final long MAX_TM_BALANCE=9_000_000_000_000_000L;
    private EconomyPricePolicy() {}
    static long saleTotal(long amount,long unit) {
        if(amount<=0L || unit<=0L || amount>MAX_TM_BALANCE || unit>MAX_TM_BALANCE) return -1L;
        try { long total=Math.multiplyExact(amount,unit); return total<=MAX_TM_BALANCE?total:-1L; }
        catch(ArithmeticException ex) { return -1L; }
    }
    static long balanceAfter(long balance,long delta) {
        if(balance<0L || balance>MAX_TM_BALANCE) return -1L;
        try { long result=Math.addExact(balance,delta); return result>=0L && result<=MAX_TM_BALANCE?result:-1L; }
        catch(ArithmeticException ex) { return -1L; }
    }
    static boolean isConfiguredPrice(long price,boolean explicitlyFree) {
        return price>=0L && price<=MAX_TM_BALANCE && (price>0L || explicitlyFree);
    }
    static long safeDelta(long target,long current) {
        if(target<0L || target>MAX_TM_BALANCE || current<0L || current>MAX_TM_BALANCE) return Long.MIN_VALUE;
        try { return Math.subtractExact(target,current); } catch(ArithmeticException ex) { return Long.MIN_VALUE; }
    }
}
