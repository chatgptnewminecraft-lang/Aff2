package ru.terramine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FishingAccessPolicyTest {
    @Test
    void fishingRequiresBothPlayerAndHookInsideTheFishingZone() {
        assertTrue(FishingAccessPolicy.canFish(true,true,true,true,false));
        assertFalse(FishingAccessPolicy.canFish(false,true,true,true,false));
        assertFalse(FishingAccessPolicy.canFish(true,false,true,true,false));
    }

    @Test
    void fishingRequiresEnabledModeAndPersonalRod() {
        assertFalse(FishingAccessPolicy.canFish(true,true,false,true,false));
        assertFalse(FishingAccessPolicy.canFish(true,true,true,false,false));
        assertTrue(FishingAccessPolicy.canFish(true,true,true,false,true));
    }

    @Test
    void operatorDoesNotBypassTheFishingZoneOrMode() {
        assertFalse(FishingAccessPolicy.canFish(false,true,true,true,true));
        assertFalse(FishingAccessPolicy.canFish(true,false,true,true,true));
        assertFalse(FishingAccessPolicy.canFish(true,true,false,true,true));
    }

    @Test
    void fishingHooksCannotPullPlayers() {
        assertFalse(FishingAccessPolicy.canHookPlayer(true));
        assertTrue(FishingAccessPolicy.canHookPlayer(false));
    }
    @Test
    void fishingLandingMustBeInsideTheZoneDryAndHaveTwoFreeBlocks() {
        assertTrue(FishingAccessPolicy.isSafeLanding(true,true,true,true,false));
        assertFalse(FishingAccessPolicy.isSafeLanding(false,true,true,true,false));
        assertFalse(FishingAccessPolicy.isSafeLanding(true,false,true,true,false));
        assertFalse(FishingAccessPolicy.isSafeLanding(true,true,false,true,false));
        assertFalse(FishingAccessPolicy.isSafeLanding(true,true,true,false,false));
        assertFalse(FishingAccessPolicy.isSafeLanding(true,true,true,true,true));
    }
    @Test
    void returnPortalTracksTheCurrentLandingLocation() {
        assertTrue(FishingAccessPolicy.isReturnTrigger(true,0,0,0));
        assertTrue(FishingAccessPolicy.isReturnTrigger(true,2,3,2));
        assertFalse(FishingAccessPolicy.isReturnTrigger(false,0,0,0));
        assertFalse(FishingAccessPolicy.isReturnTrigger(true,2.01,0,0));
        assertFalse(FishingAccessPolicy.isReturnTrigger(true,0,3.01,0));
        assertFalse(FishingAccessPolicy.isReturnTrigger(true,0,0,-2.01));
    }
}
