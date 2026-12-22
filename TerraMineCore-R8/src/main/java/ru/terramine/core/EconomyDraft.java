package ru.terramine.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Proposed economy profile, used only while economy.draft.enabled is true. */
final class EconomyDraft {
    private static final Map<String, Long> PRICES;
    private static final Map<String, Integer> REQUIREMENTS;

    static {
        Map<String, Long> prices = new LinkedHashMap<>();
        String[] ids = {
            "DIRT","COARSE_DIRT","PODZOL","ROOTED_DIRT","MYCELIUM","MUD","CLAY","PACKED_MUD",
            "STONE","COBBLESTONE","GRANITE","DIORITE","ANDESITE","TUFF","CALCITE","COPPER_ORE","COAL_ORE",
            "IRON_ORE","DIAMOND_ORE","LAPIS_ORE","EMERALD_ORE","DEEPSLATE_DIAMOND_ORE",
            "OAK_LOG","BIRCH_LOG","SPRUCE_LOG","ACACIA_LOG","DARK_OAK_LOG","BAMBOO_PLANKS","JUNGLE_LOG",
            "MANGROVE_LOG","CHERRY_LOG","WHITE_WOOL","BROWN_WOOL","BLACK_WOOL","GREEN_WOOL","BLUE_WOOL",
            "PURPLE_WOOL","GRAY_WOOL","YELLOW_WOOL","RED_WOOL","HAY_BLOCK","MOSS_BLOCK","TARGET","SPONGE",
            "DRIED_KELP_BLOCK","SCULK","SHROOMLIGHT","COD","SALMON","PUFFERFISH","LEATHER","BOWL","STRING",
            "STICK","POTION","BONE","SADDLE","TROPICAL_FISH","LEATHER_BOOTS","ROTTEN_FLESH"
        };
        long[] values = {
            2,2,3,3,5,5,8,8,4,4,4,5,5,7,7,10,10,15,40,55,75,90,
            4,4,5,5,6,4,7,9,11,2,2,3,3,4,4,6,8,10,2,4,6,16,10,22,26,
            3,4,6,4,2,4,2,4,5,28,20,18,30
        };
        for (int i = 0; i < ids.length; i++) prices.put("blocks." + ids[i], values[i]);

        long[] warehouse = {250,450,750,1200,1800,2600,3700,5200,7200};
        for (int i = 0; i < warehouse.length; i++) prices.put("warehouse." + (i + 2), warehouse[i]);

        prices.put("tools.earth",0L); prices.put("passes.earth",0L);
        prices.put("tools.stone",1200L); prices.put("passes.stone",800L);
        prices.put("tools.depths",0L); prices.put("passes.depths",0L);
        prices.put("tools.logging",900L); prices.put("passes.logging",1200L);
        prices.put("tools.wool",1100L); prices.put("passes.wool",1600L);
        prices.put("tools.hoe",1500L); prices.put("passes.hoe",2200L);
        prices.put("tools.fishing",1300L); prices.put("passes.fishing",1800L);

        addPrices(prices,"magnet",new long[]{100,450,1400,4200});
        addPrices(prices,"bur",new long[]{250,1000,6000});
        addPrices(prices,"exp_flow",new long[]{500,1200,2500,4500,7000,11000,16000});
        addPrices(prices,"miner_luck",new long[]{800,1600,3200,6000,10000});
        addPrices(prices,"finder",new long[]{150,400,900,1600,2500,3800,5500});
        addPrices(prices,"speed",new long[]{100,450,1200,2800,5500});
        addPrices(prices,"efficiency",new long[]{500,1000,1700,2700,4000,5800,8000});
        PRICES = Collections.unmodifiableMap(prices);

        Map<String, Integer> requirements = new LinkedHashMap<>();
        requirements.put("mines.earth",1); requirements.put("mines.stone",20);
        requirements.put("mines.logging",35); requirements.put("mines.wool",45);
        requirements.put("mines.hoe",55); requirements.put("mines.fishing",65);
        addLevels(requirements,"magnet",new int[]{5,15,25,40});
        addLevels(requirements,"bur",new int[]{10,25,45});
        addLevels(requirements,"exp_flow",new int[]{10,20,30,40,50,60,70});
        addLevels(requirements,"miner_luck",new int[]{20,30,40,50,60});
        addLevels(requirements,"finder",new int[]{5,15,25,35,45,55,65});
        addLevels(requirements,"speed",new int[]{5,15,25,35,45});
        addLevels(requirements,"efficiency",new int[]{20,25,30,35,40,45,50});
        REQUIREMENTS = Collections.unmodifiableMap(requirements);
    }

    private EconomyDraft() {}
    private static void addPrices(Map<String,Long> map,String key,long[] values) {
        for(int i=0;i<values.length;i++) map.put("upgrades."+key+"."+(i+1),values[i]);
    }
    private static void addLevels(Map<String,Integer> map,String key,int[] values) {
        for(int i=0;i<values.length;i++) map.put("upgrades."+key+"."+(i+1),values[i]);
    }
    static Map<String,Long> prices(){return PRICES;}
    static Map<String,Integer> requirements(){return REQUIREMENTS;}
}
