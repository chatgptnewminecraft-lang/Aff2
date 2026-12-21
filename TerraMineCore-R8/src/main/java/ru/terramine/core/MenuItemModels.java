package ru.terramine.core;

import org.bukkit.Material;

import java.util.Locale;

/** Shared custom-model mappings for TerraMine inventory icons and tools. */
final class MenuItemModels {
    private MenuItemModels() {}

    static int customModelData(Material material, String name) {
        String title=name==null?"":name.toLowerCase(Locale.ROOT);
        return switch(material) {
            case GOLD_NUGGET -> 20261208;
            case CHEST -> 20261213;
            case WOODEN_SHOVEL, IRON_SHOVEL -> 20261220;
            case IRON_PICKAXE -> title.contains("инструменты")?20261266:20261221;
            case NETHERITE_PICKAXE -> 20261222;
            case WOODEN_AXE, IRON_AXE -> 20261223;
            case SHEARS -> 20261224;
            case NETHERITE_HOE, DIAMOND_HOE -> 20261225;
            case FISHING_ROD -> 20261226;
            case COMPASS -> title.contains("искатель")?20261235:20261230;
            case IRON_BLOCK -> 20261231;
            case BLAZE_POWDER -> 20261232;
            case EXPERIENCE_BOTTLE -> 20261233;
            case EMERALD -> 20261234;
            case SUGAR -> 20261236;
            case CLOCK -> title.contains("эффективность")?20261237:20261263;
            case PAPER -> 20261240;
            case AMETHYST_SHARD -> 20261241;
            case PRISMARINE_SHARD -> 20261242;
            case NETHER_STAR -> 20261243;
            case DIAMOND -> 20261244;
            case REDSTONE -> 20261245;
            case ECHO_SHARD -> 20261246;
            case WHITE_DYE -> 20261250;
            case LIME_DYE -> 20261251;
            case LAPIS_LAZULI -> 20261252;
            case LIGHT_BLUE_DYE -> 20261253;
            case GOLD_INGOT -> 20261254;
            case RED_DYE -> 20261255;
            case BLACK_DYE -> 20261256;
            case BOOK -> 20261260;
            case IRON_INGOT -> 20261261;
            case FIREWORK_STAR -> 20261262;
            case COMPARATOR -> 20261264;
            case END_PORTAL_FRAME -> 20261265;
            case BEDROCK -> title.contains("???")?20261268:0;
            case GOLDEN_HELMET -> 20261269;
            default -> 0;
        };
    }
}
