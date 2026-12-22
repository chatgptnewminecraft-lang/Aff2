package ru.terramine.core;

/** Pure access rules for the restricted fishing mine. */
final class FishingAccessPolicy {
    private FishingAccessPolicy() {}

    static boolean canFish(boolean playerInsideZone, boolean hookInsideZone,
                           boolean modeEnabled, boolean hasPersonalRod, boolean isOperator) {
        return playerInsideZone && hookInsideZone && modeEnabled && (hasPersonalRod || isOperator);
    }

    static boolean canHookPlayer(boolean caughtPlayer) {
        return !caughtPlayer;
    }

    static boolean isSafeLanding(boolean insideFishingRegion, boolean feetPassable,
                                 boolean headPassable, boolean solidFloor, boolean liquidAtBody) {
        return insideFishingRegion && feetPassable && headPassable && solidFloor && !liquidAtBody;
    }

    static boolean isReturnTrigger(boolean sameWorld, double dx, double dy, double dz) {
        return sameWorld && Math.abs(dx)<=2.0 && Math.abs(dy)<=3.0 && Math.abs(dz)<=2.0;
    }
}
