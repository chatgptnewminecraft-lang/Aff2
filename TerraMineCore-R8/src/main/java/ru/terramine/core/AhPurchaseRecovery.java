package ru.terramine.core;

/** Resolves a PREPARED /ah transaction using the balance persisted on disk. */
final class AhPurchaseRecovery {
    enum Decision { NOT_DEBITED, DEBITED, CONFLICT }

    private AhPurchaseRecovery() {}

    static Decision inspect(long balanceBefore,long balanceAfter,long persistedBalance) {
        if(balanceBefore<0L || balanceAfter<0L || balanceAfter>=balanceBefore) return Decision.CONFLICT;
        if(persistedBalance==balanceBefore) return Decision.NOT_DEBITED;
        if(persistedBalance==balanceAfter) return Decision.DEBITED;
        return Decision.CONFLICT;
    }
}
