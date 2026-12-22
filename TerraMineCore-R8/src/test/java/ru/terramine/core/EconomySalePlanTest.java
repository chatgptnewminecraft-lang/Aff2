package ru.terramine.core;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class EconomySalePlanTest {
    @Test
    void pricedMaterialsSellAndUnpricedMaterialsRemain() {
        Map<Material,Long> stock=new LinkedHashMap<>();
        stock.put(Material.DIRT,64L);
        stock.put(Material.DIAMOND_ORE,2L);
        stock.put(Material.GRASS_BLOCK,7L);
        EconomySalePlan plan=EconomySalePlan.create(stock,m->switch(m) {
            case DIRT -> 2L;
            case DIAMOND_ORE -> 40L;
            default -> 0L;
        });
        assertEquals(208L,plan.total());
        assertEquals(Map.of(Material.DIRT,64L,Material.DIAMOND_ORE,2L),plan.saleable());
        assertEquals(List.of(Material.GRASS_BLOCK),plan.unpriced());
    }

    @Test
    void noPricedItemsMeansNoSale() {
        EconomySalePlan plan=EconomySalePlan.create(Map.of(Material.DIRT,1L),m->0L);
        assertTrue(plan.isEmpty());
        assertEquals(0L,plan.total());
    }

    @Test
    void arithmeticOverflowIsRejected() {
        assertThrows(ArithmeticException.class,()->EconomySalePlan.create(
            Map.of(Material.DIRT,Long.MAX_VALUE),m->2L));
    }
}
