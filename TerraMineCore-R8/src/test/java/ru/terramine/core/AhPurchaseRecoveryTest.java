package ru.terramine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AhPurchaseRecoveryTest {
    @Test
    void recognizesDebitNotCommitted() {
        assertEquals(AhPurchaseRecovery.Decision.NOT_DEBITED,
            AhPurchaseRecovery.inspect(1_000L,750L,1_000L));
    }

    @Test
    void recognizesDebitCommitted() {
        assertEquals(AhPurchaseRecovery.Decision.DEBITED,
            AhPurchaseRecovery.inspect(1_000L,750L,750L));
    }

    @Test
    void rejectsAnyUnexpectedPersistedBalance() {
        assertEquals(AhPurchaseRecovery.Decision.CONFLICT,
            AhPurchaseRecovery.inspect(1_000L,750L,900L));
    }

    @Test
    void rejectsInvalidOrNonDecreasingJournalBalances() {
        assertEquals(AhPurchaseRecovery.Decision.CONFLICT,
            AhPurchaseRecovery.inspect(-1L,750L,750L));
        assertEquals(AhPurchaseRecovery.Decision.CONFLICT,
            AhPurchaseRecovery.inspect(1_000L,1_000L,1_000L));
        assertEquals(AhPurchaseRecovery.Decision.CONFLICT,
            AhPurchaseRecovery.inspect(1_000L,1_100L,1_100L));
    }
}
