package ru.terramine.core;
import org.bukkit.Material;import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;
class EconomyDraftTest {
 @Test void allAllowedMaterialsHavePrices() {
  Material[] ms={Material.DIRT,Material.COARSE_DIRT,Material.PODZOL,Material.ROOTED_DIRT,Material.MYCELIUM,Material.MUD,Material.CLAY,Material.PACKED_MUD,Material.STONE,Material.COBBLESTONE,Material.GRANITE,Material.DIORITE,Material.ANDESITE,Material.TUFF,Material.CALCITE,Material.COPPER_ORE,Material.COAL_ORE,Material.IRON_ORE,Material.DIAMOND_ORE,Material.LAPIS_ORE,Material.EMERALD_ORE,Material.DEEPSLATE_DIAMOND_ORE,Material.OAK_LOG,Material.BIRCH_LOG,Material.SPRUCE_LOG,Material.ACACIA_LOG,Material.DARK_OAK_LOG,Material.BAMBOO_PLANKS,Material.JUNGLE_LOG,Material.MANGROVE_LOG,Material.CHERRY_LOG,Material.WHITE_WOOL,Material.BROWN_WOOL,Material.BLACK_WOOL,Material.GREEN_WOOL,Material.BLUE_WOOL,Material.PURPLE_WOOL,Material.GRAY_WOOL,Material.YELLOW_WOOL,Material.RED_WOOL,Material.HAY_BLOCK,Material.MOSS_BLOCK,Material.TARGET,Material.SPONGE,Material.DRIED_KELP_BLOCK,Material.SCULK,Material.SHROOMLIGHT,Material.COD,Material.SALMON,Material.PUFFERFISH,Material.LEATHER,Material.BOWL,Material.STRING,Material.STICK,Material.POTION,Material.BONE,Material.SADDLE,Material.TROPICAL_FISH,Material.LEATHER_BOOTS,Material.ROTTEN_FLESH};
  for(Material m:ms)assertTrue(EconomyDraft.prices().getOrDefault("blocks."+m.name(),0L)>0,"Missing "+m);
 }
 @Test void powerAndDepthsStayLocked(){assertFalse(EconomyDraft.prices().containsKey("upgrades.power.1"));assertFalse(EconomyDraft.requirements().containsKey("mines.depths"));assertEquals(0L,EconomyDraft.prices().get("tools.depths"));}
}
