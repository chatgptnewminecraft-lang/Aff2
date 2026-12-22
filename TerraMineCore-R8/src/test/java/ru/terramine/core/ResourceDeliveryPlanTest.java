package ru.terramine.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ResourceDeliveryPlanTest {
    @Test
    void warehouseHasPriorityOverInventoryAndAh() {
        assertEquals(ResourceDeliveryPlan.Destination.WAREHOUSE,
            ResourceDeliveryPlan.choose(true, true, true, 100));
    }

    @Test
    void inventoryIsUsedWhenWarehouseIsFull() {
        assertEquals(ResourceDeliveryPlan.Destination.INVENTORY,
            ResourceDeliveryPlan.choose(false, true, true, 100));
    }

    @Test
    void onlyPricedVeryRarePlusItemsCanEnterPersonalAh() {
        assertEquals(ResourceDeliveryPlan.Destination.PRIVATE_AH,
            ResourceDeliveryPlan.choose(false, false, true, 100));
        assertEquals(ResourceDeliveryPlan.Destination.REJECT,
            ResourceDeliveryPlan.choose(false, false, false, 100));
        assertEquals(ResourceDeliveryPlan.Destination.REJECT,
            ResourceDeliveryPlan.choose(false, false, true, 0));
    }

    @Test
    void fullWarehouseAndInventoryNeverDeletesCommonResources() {
        assertEquals(ResourceDeliveryPlan.Destination.REJECT,
            ResourceDeliveryPlan.choose(false, false, false, 0));
    }
}
