package ru.terramine.core;

/**
 * Pure routing policy for mined resources. Actual writes remain transactional
 * in TerraMineGameService; this class only chooses the safe destination order.
 */
public final class ResourceDeliveryPlan {
    public enum Destination { WAREHOUSE, INVENTORY, PRIVATE_AH, REJECT }

    private ResourceDeliveryPlan() {}

    public static Destination choose(boolean warehouseFits, boolean inventoryFits,
                                     boolean auctionableRare, long basePrice) {
        if (warehouseFits) return Destination.WAREHOUSE;
        if (inventoryFits) return Destination.INVENTORY;
        if (auctionableRare && basePrice > 0) return Destination.PRIVATE_AH;
        return Destination.REJECT;
    }
}
