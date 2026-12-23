package ru.terramine.core;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.command.CommandSender;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionData;
import org.bukkit.potion.PotionType;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.WeekFields;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class TerraMineGameService implements Listener {
    private static final String MAP_WORLD = "world";
    private static final String[] UPGRADE_KEYS = {
        "magnet", "bur", "power", "exp_flow", "miner_luck", "finder", "speed", "efficiency"
    };
    private static final String[] UPGRADE_NAMES = {
        "Магнит", "БУР", "Абсолютная мощь", "Поток опыта",
        "Удача шахтёра", "Искатель", "Скорость", "Эффективность"
    };
    private static final String[] UPGRADE_DISPLAY_ORDER = {
        "bur","magnet","miner_luck","speed","efficiency","exp_flow","finder","power"
    };
    private static final int[] UPGRADE_MAX = {4, 3, 4, 7, 5, 7, 5, 7};
    private static final double[] XP_FLOW = {1.0, 1.2, 1.5, 2.0, 2.2, 2.5, 3.1, 3.5};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());

    private final TerraMineCore core;
    private final Plugin plugin;
    private final NamespacedKey toolKey;
    private final File gameFile, playersFile, historyFile;
    private YamlConfiguration cfg, players, history;
    private final Map<UUID, Boolean> fishingMode = new HashMap<>();
    private final Map<UUID, Long> sessionStarted = new HashMap<>();
    private final Map<String, MineDef> mines = new LinkedHashMap<>();
    private final Set<Material> resourceMaterials = EnumSet.noneOf(Material.class);
    private final Set<Material> fishingMaterials = EnumSet.noneOf(Material.class);

    private enum Rarity { COMMON, UNCOMMON, RARE, VERY_RARE, LEGENDARY, MYTHIC, SECRET }
    private enum TxResult { SUCCESS, INSUFFICIENT, OVERFLOW, FAILED, PENDING }

    private static final class MineDef {
        final String id, name, tool;
        final int minX, maxX, minY, maxY, minZ, maxZ;
        final EnumMap<Material, Rarity> blocks = new EnumMap<>(Material.class);
        MineDef(String id, String name, String tool, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            this.id=id; this.name=name; this.tool=tool;
            this.minX=minX; this.maxX=maxX; this.minY=minY; this.maxY=maxY; this.minZ=minZ; this.maxZ=maxZ;
        }
        boolean contains(Location l) {
            return l.getWorld()!=null && l.getWorld().getName().equalsIgnoreCase(MAP_WORLD)
                && l.getBlockX()>=minX && l.getBlockX()<=maxX
                && l.getBlockY()>=minY && l.getBlockY()<=maxY
                && l.getBlockZ()>=minZ && l.getBlockZ()<=maxZ;
        }
        boolean inQuarry(Location l) {
            return contains(l) && l.getBlockY() >= 0 && l.getBlockY() <= 97;
        }
    }

    private static final class MenuHolder implements InventoryHolder {
        final String page;
        int pageIndex=0;
        final Map<Integer, Material> materialSlots = new HashMap<>();
        final Map<Integer, String> stringSlots = new HashMap<>();
        MenuHolder(String page) { this(page,0); }
        MenuHolder(String page,int pageIndex) { this.page=page; this.pageIndex=pageIndex; }
        @Override public Inventory getInventory() { return null; }
    }

    private static final class AdminOption {
        final Material icon; final String title; final List<String> lore; final String action;
        AdminOption(Material icon,String title,List<String> lore,String action) { this.icon=icon;this.title=title;this.lore=lore;this.action=action; }
    }
    private static final int[] ADMIN_SLOTS={10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34};

    public TerraMineGameService(TerraMineCore core) {
        this.core=core;
        this.plugin=core;
        this.toolKey=new NamespacedKey(core,"mine_tool");
        this.gameFile=new File(core.getDataFolder(),"game.yml");
        this.playersFile=new File(core.getDataFolder(),"players.yml");
        this.historyFile=new File(core.getDataFolder(),"transactions.yml");
        buildMines();
        loadFiles();
        recoverPendingTransactions();
        Bukkit.getPluginManager().registerEvents(this,core);
        Bukkit.getScheduler().runTaskTimer(core,this::tickMagnet,5L,5L);
        core.getLogger().info("TerraMineGameService: склад, прогрессия, ограничения добычи и рыбалка загружены.");
    }

    private void loadFiles() {
        cfg=YamlConfiguration.loadConfiguration(gameFile);
        setDefault("map-world",MAP_WORLD);
        setDefault("warehouse.base-slots",18);
        setDefault("warehouse.slots-per-level",9);
        setDefault("warehouse.max-level",10);
        setDefault("warehouse.regen-ticks",6000);
        setDefault("mining.quarry-max-y",97);
        setDefault("mining.quarry-min-y",0);
        setDefault("mining.bur-protected-border",1);
        for (int lv=2;lv<=10;lv++) setDefault("prices.warehouse."+lv,0L);
        setDefault("requirements.mines.earth",1);
        setDefault("requirements.mines.stone",20);
        for(String mineId:List.of("logging","wool","hoe","fishing"))
            setDefault("requirements.mines."+mineId,-1);
        setDefault("requirements.upgrades.magnet.1",50);
        setDefault("requirements.upgrades.magnet.2",200);
        setDefault("requirements.upgrades.magnet.3",600);
        setDefault("requirements.upgrades.magnet.4",1200);
        for(int level=1;level<=3;level++) setDefault("requirements.upgrades.bur."+level,-1);
        // Draft effect chances for Miner Luck. Prices and player levels stay locked
        // until the owner approves the balance sheet; existing explicit values are preserved.
        setDefault("upgrades.miner-luck-chance.1",0.02);
        setDefault("upgrades.miner-luck-chance.2",0.04);
        setDefault("upgrades.miner-luck-chance.3",0.06);
        setDefault("upgrades.miner-luck-chance.4",0.08);
        setDefault("upgrades.miner-luck-chance.5",0.10);
        for(String key:UPGRADE_KEYS) {
            for(int lv=1;lv<=UPGRADE_MAX[Arrays.asList(UPGRADE_KEYS).indexOf(key)];lv++)
                setDefault("requirements.upgrades."+key+"."+lv,-1);
        }
        // R12: legacy Magnet gates (50/200/600/1200) were not owner-approved.
        // Migrate only those exact historical defaults to -1; preserve any custom values.
        if(!cfg.getBoolean("migrations.r12-unapproved-magnet-levels",false)) {
            int[] legacy={50,200,600,1200};
            for(int i=0;i<legacy.length;i++) {
                String path="requirements.upgrades.magnet."+(i+1);
                if(cfg.getInt(path,-1)==legacy[i]) cfg.set(path,-1);
            }
            cfg.set("migrations.r12-unapproved-magnet-levels",true);
        }
        // R12 draft Miner Luck chances make the enchantment engine testable. They are
        // provisional gameplay values only; prices and player-level requirements stay locked.
        if(!cfg.getBoolean("migrations.r12-miner-luck-draft",false)) {
            double[] draft={0.02,0.04,0.06,0.08,0.10};
            for(int i=0;i<draft.length;i++) {
                String path="upgrades.miner-luck-chance."+(i+1);
                if(cfg.getDouble(path,0.0)<=0.0) cfg.set(path,draft[i]);
            }
            cfg.set("migrations.r12-miner-luck-draft",true);
        }
        setDefault("progression.base-xp",100);
        setDefault("progression.linear-xp",35);
        setDefault("progression.quadratic-xp",5);
        setDefault("progression.xp-formula-status","рабочее предложение; можно изменить в game.yml");
        setDefault("fishing.trash-tm",0L);
        setDefault("fishing.rarity-chances.common",65.0);
        setDefault("fishing.rarity-chances.uncommon",20.0);
        setDefault("fishing.rarity-chances.rare",9.0);
        setDefault("fishing.rarity-chances.very_rare",4.0);
        setDefault("fishing.rarity-chances.legendary",1.5);
        setDefault("fishing.rarity-chances.mythic",0.49);
        setDefault("fishing.rarity-chances.secret",0.01);
        for (String key:UPGRADE_KEYS) {
            for (int lv=1;lv<=UPGRADE_MAX[Arrays.asList(UPGRADE_KEYS).indexOf(key)];lv++)
                setDefault("prices.upgrades."+key+"."+lv,0L);
        }
        for (String id:List.of("earth","stone","depths","logging","wool","hoe","fishing")) {
            setDefault("prices.tools."+id,0L);
            setDefault("prices.passes."+id,0L);
            setDefault("xp.mine."+id,0);
        }
        // Sale prices are deliberately zero until the owner approves the economy table.
        for (Material m:allMineMaterials()) setDefault("prices.blocks."+m.name(),0L);
        // Temporary XP values are configurable and are not TM prices.
        setDefault("xp.blocks.DIRT",1); setDefault("xp.blocks.GRASS_BLOCK",1);
        setDefault("xp.blocks.COARSE_DIRT",1); setDefault("xp.blocks.PODZOL",3);
        setDefault("xp.blocks.ROOTED_DIRT",3); setDefault("xp.blocks.MYCELIUM",5);
        setDefault("xp.blocks.MUD",5); setDefault("xp.blocks.CLAY",10);
        setDefault("xp.blocks.PACKED_MUD",10);
        setDefault("xp.blocks.STONE",20); setDefault("xp.blocks.COBBLESTONE",20);
        setDefault("xp.blocks.GRANITE",20); setDefault("xp.blocks.DIORITE",25);
        setDefault("xp.blocks.ANDESITE",25); setDefault("xp.blocks.TUFF",40);
        setDefault("xp.blocks.CALCITE",40); setDefault("xp.blocks.COPPER_ORE",60);
        setDefault("xp.blocks.COAL_ORE",60); setDefault("xp.blocks.IRON_ORE",80);
        setDefault("xp.blocks.DIAMOND_ORE",150); setDefault("xp.blocks.LAPIS_ORE",200);
        setDefault("xp.blocks.EMERALD_ORE",250); setDefault("xp.blocks.DEEPSLATE_DIAMOND_ORE",250);
        try { cfg.save(gameFile); } catch (IOException e) { core.getLogger().severe("Не удалось сохранить game.yml: "+e.getMessage()); }
        players=YamlConfiguration.loadConfiguration(playersFile);
        // R8 one-time reset: passes are revoked for existing players; tools, XP, TM and inventory stay intact.
        if (!cfg.getBoolean("migrations.r8-passes-reset", false)) {
            for (String playerId : players.getKeys(false)) {
                try {
                    UUID.fromString(playerId);
                    players.set(playerId + ".passes", null);
                } catch (IllegalArgumentException ignored) {
                    // Ignore non-player YAML sections.
                }
            }
            try {
                saveAtomic(players, playersFile);
                cfg.set("migrations.r8-passes-reset", true);
                saveAtomic(cfg, gameFile);
            } catch (IOException ex) {
                throw new IllegalStateException("R8 pass reset could not be committed safely; startup stopped and migration will retry.", ex);
            }
        }
        history=YamlConfiguration.loadConfiguration(historyFile);
    }

    private void setDefault(String path,Object value) { if (!cfg.contains(path)) cfg.set(path,value); }

    private void save(YamlConfiguration yaml,File file) {
        try { yaml.save(file); } catch (IOException e) { core.getLogger().severe("Не удалось сохранить "+file.getName()+": "+e.getMessage()); }
    }

    private void buildMines() {
        MineDef earth=new MineDef("earth","Земля","лопата",0,20,0,97,22,48);
        add(earth,Rarity.COMMON,Material.DIRT,Material.COARSE_DIRT);
        add(earth,Rarity.UNCOMMON,Material.PODZOL,Material.ROOTED_DIRT);
        add(earth,Rarity.RARE,Material.MYCELIUM,Material.MUD);
        add(earth,Rarity.VERY_RARE,Material.CLAY,Material.PACKED_MUD);
        mines.put(earth.id,earth);

        MineDef stone=new MineDef("stone","Камень","кирка",29,55,0,97,13,47);
        add(stone,Rarity.COMMON,Material.STONE,Material.COBBLESTONE,Material.GRANITE);
        add(stone,Rarity.UNCOMMON,Material.DIORITE,Material.ANDESITE);
        add(stone,Rarity.RARE,Material.TUFF,Material.CALCITE);
        add(stone,Rarity.VERY_RARE,Material.COPPER_ORE,Material.COAL_ORE,Material.IRON_ORE);
        add(stone,Rarity.LEGENDARY,Material.DIAMOND_ORE);
        add(stone,Rarity.MYTHIC,Material.LAPIS_ORE);
        add(stone,Rarity.SECRET,Material.EMERALD_ORE);
        mines.put(stone.id,stone);

        MineDef depths=new MineDef("depths","Глубины","инструмент не утверждён",64,104,0,97,7,47);
        add(depths,Rarity.SECRET,Material.DEEPSLATE_DIAMOND_ORE); // Единственный утверждённый блок этой шахты.
        mines.put(depths.id,depths);

        MineDef logging=new MineDef("logging","Лесорубка","топор",113,153,0,97,8,48);
        add(logging,Rarity.COMMON,Material.OAK_LOG,Material.BIRCH_LOG);
        add(logging,Rarity.UNCOMMON,Material.SPRUCE_LOG,Material.ACACIA_LOG);
        add(logging,Rarity.RARE,Material.BAMBOO_PLANKS);
        add(logging,Rarity.VERY_RARE,Material.JUNGLE_LOG);
        add(logging,Rarity.MYTHIC,Material.MANGROVE_LOG);
        add(logging,Rarity.SECRET,Material.CHERRY_LOG);
        // Азалия не добавлена: в TXT не определён точный добываемый block state.
        mines.put(logging.id,logging);

        MineDef wool=new MineDef("wool","Шерстяной рай","ножницы",162,210,0,97,0,48);
        add(wool,Rarity.COMMON,Material.WHITE_WOOL,Material.BROWN_WOOL);
        add(wool,Rarity.UNCOMMON,Material.BLACK_WOOL,Material.GREEN_WOOL);
        add(wool,Rarity.RARE,Material.BLUE_WOOL,Material.PURPLE_WOOL);
        add(wool,Rarity.VERY_RARE,Material.GRAY_WOOL);
        add(wool,Rarity.LEGENDARY,Material.YELLOW_WOOL);
        add(wool,Rarity.MYTHIC,Material.RED_WOOL);
        add(wool,Rarity.SECRET,Material.CYAN_WOOL); // Выбран новый цвет для секретной шерсти.
        mines.put(wool.id,wool);

        MineDef hoe=new MineDef("hoe","Мотыга","мотыга",219,267,0,97,0,48);
        add(hoe,Rarity.COMMON,Material.HAY_BLOCK);
        add(hoe,Rarity.UNCOMMON,Material.MOSS_BLOCK);
        add(hoe,Rarity.RARE,Material.TARGET);
        add(hoe,Rarity.VERY_RARE,Material.SPONGE);
        add(hoe,Rarity.LEGENDARY,Material.DRIED_KELP_BLOCK);
        add(hoe,Rarity.MYTHIC,Material.SCULK);
        add(hoe,Rarity.SECRET,Material.SHROOMLIGHT);
        mines.put(hoe.id,hoe);

        MineDef fishing=new MineDef("fishing","Рыбалка","удочка",276,324,98,134,0,48);
        mines.put(fishing.id,fishing);
        for (MineDef mine:mines.values()) resourceMaterials.addAll(mine.blocks.keySet());
        fishingMaterials.addAll(List.of(Material.COD,Material.SALMON,Material.PUFFERFISH,Material.LEATHER,
            Material.BOWL,Material.STRING,Material.STICK,Material.POTION,Material.BONE,Material.SADDLE,
            Material.TROPICAL_FISH,Material.LEATHER_BOOTS,Material.ROTTEN_FLESH));
        resourceMaterials.addAll(fishingMaterials);
    }

    private void add(MineDef mine,Rarity rarity,Material... materials) {
        for (Material material:materials) {
            mine.blocks.put(material,rarity);
            resourceMaterials.add(material);
        }
    }

    private Set<Material> allMineMaterials() { return EnumSet.copyOf(resourceMaterials.isEmpty()?EnumSet.of(Material.DIRT):resourceMaterials); }

    private String uid(Player p) { return p.getUniqueId().toString(); }
    private int level(Player p) { return Math.max(1,players.getInt(uid(p)+".level",1)); }
    private long xp(Player p) { return Math.max(0,players.getLong(uid(p)+".xp",0)); }
    private long totalXp(Player p) { return Math.max(0,players.getLong(uid(p)+".total-xp",0)); }
    private int nextXp(int lv) {
        long value=cfg.getLong("progression.base-xp",100)
            + cfg.getLong("progression.linear-xp",35)*Math.max(1,lv)
            + cfg.getLong("progression.quadratic-xp",5)*(long)Math.max(0,lv-1)*Math.max(0,lv-1);
        return (int)Math.min(Integer.MAX_VALUE,Math.max(1,value));
    }
    private int upgrade(Player p,String key) { return hasPendingTransaction(p.getUniqueId())?0:Math.max(0,players.getInt(uid(p)+".upgrades."+key,0)); }
    private int warehouseLevel(Player p) { return Math.max(1,Math.min(cfg.getInt("warehouse.max-level",10),players.getInt(uid(p)+".warehouse.level",1))); }

    private void migrateLegacyEarthTool(Player p) {
        ItemStack replacement=createTool("earth");
        if(replacement==null) return;
        ItemStack[] storage=p.getInventory().getStorageContents();
        boolean changed=false;
        for(int i=0;i<storage.length;i++) {
            ItemStack item=storage[i];
            if(item!=null && item.getType()==Material.WOODEN_SHOVEL
                && isSpecialTool(item) && "earth".equals(toolMine(item))) {
                storage[i]=replacement.clone();
                changed=true;
            }
        }
        if(changed) p.getInventory().setStorageContents(storage);
        ItemStack offhand=p.getInventory().getItemInOffHand();
        if(offhand!=null && offhand.getType()==Material.WOODEN_SHOVEL
            && isSpecialTool(offhand) && "earth".equals(toolMine(offhand))) {
            p.getInventory().setItemInOffHand(replacement);
            changed=true;
        }
        if(changed) p.saveData();
    }

    public void afterAuthentication(Player p) {
        cleanupLoadedWarehousePickupReceipts(p.getWorld());
        recoverPendingTransactions();
        restoreDeathProtectedItems(p);
        syncVanillaXp(p);
        migrateLegacyEarthTool(p);
        ensureStarterTool(p);
        ensureCurrentTool(p);
        applyOwnedEffects(p);
        refreshCustomUpgradeEnchantments(p);
        sessionStarted.putIfAbsent(p.getUniqueId(), System.currentTimeMillis());
        players.set(uid(p)+".name", p.getName());
    }

    private void ensureCurrentTool(Player p) {
        String id=uid(p);
        String mine=players.getString(id+".current-tool","earth");
        if(mine.isBlank() || !mines.containsKey(mine) || !players.getBoolean(id+".tools."+mine,false)) {
            mine="earth";
            players.set(id+".current-tool",mine);
            players.set(id+".tools.earth",true);
            players.set(id+".passes.earth",true);
        }
        ItemStack[] storage=p.getInventory().getStorageContents();
        boolean currentPresent=false;
        for(int i=0;i<storage.length;i++) {
            ItemStack item=storage[i];
            if(!isSpecialTool(item)) continue;
            if(mine.equals(toolMine(item)) && !currentPresent) currentPresent=true;
            else storage[i]=null;
        }
        ItemStack offhand=p.getInventory().getItemInOffHand();
        if(isSpecialTool(offhand)) {
            if(mine.equals(toolMine(offhand)) && !currentPresent) currentPresent=true;
            else p.getInventory().setItemInOffHand(null);
        }
        if(!currentPresent) {
            ItemStack tool=createTool(mine);
            if(tool!=null) {
                Inventory simulated=Bukkit.createInventory(null,storage.length);
                simulated.setContents(storage);
                Map<Integer,ItemStack> overflow=simulated.addItem(tool);
                if(overflow.isEmpty()) storage=simulated.getStorageContents();
                else p.sendMessage("§eОсвободи слот: текущий персональный инструмент будет выдан при следующем входе.");
            }
        }
        p.getInventory().setStorageContents(storage);
        p.saveData();
        refreshCustomUpgradeEnchantments(p);
    }

    private ItemStack[] prepareStorageForToolSwitch(Player p,String mine) {
        ItemStack tool=createTool(mine);
        if(tool==null) return null;
        ItemStack[] storage=p.getInventory().getStorageContents();
        for(int i=0;i<storage.length;i++) {
            if(isSpecialTool(storage[i])) storage[i]=null;
            else if(storage[i]!=null) storage[i]=storage[i].clone();
        }
        Inventory simulated=Bukkit.createInventory(null,storage.length);
        simulated.setContents(storage);
        Map<Integer,ItemStack> overflow=simulated.addItem(tool);
        return overflow.isEmpty()?simulated.getStorageContents():null;
    }

    private void applyToolSwitch(Player p,String mine,ItemStack[] preparedStorage) {
        p.getInventory().setStorageContents(preparedStorage);
        if(isSpecialTool(p.getInventory().getItemInOffHand())) p.getInventory().setItemInOffHand(null);
        p.saveData();
        refreshCustomUpgradeEnchantments(p);
    }

    private void applyOwnedEffects(Player p) {
        int speed=upgrade(p,"speed");
        if (speed>0) p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED,36000,Math.max(0,speed-1),true,false,true));
        int efficiency=upgrade(p,"efficiency");
        if (efficiency<=0 || !"stone".equals(players.getString(uid(p)+".current-tool",""))) return;
        for (ItemStack item:p.getInventory().getContents()) {
            if (isSpecialTool(item) && "stone".equals(toolMine(item))) {
                item.removeEnchantment(Enchantment.DIG_SPEED);
                item.addUnsafeEnchantment(Enchantment.DIG_SPEED,Math.min(7,efficiency));
            }
        }
    }

    private void refreshCustomUpgradeEnchantments(Player player) {
        String activeMine=players.getString(uid(player)+".current-tool","earth");
        for (ItemStack item : player.getInventory().getContents()) {
            if (!isSpecialTool(item) || !activeMine.equals(toolMine(item))) continue;
            ItemMeta meta=item.getItemMeta();
            if (meta==null) continue;
            List<String> lore=meta.hasLore() && meta.getLore()!=null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            lore.removeIf(line -> line.startsWith("§b✦ "));
            String[] keys={"magnet","bur","power","exp_flow","miner_luck","finder","speed","efficiency"};
            String[] labels={"Магнит","БУР","Абсолютная мощь","Поток опыта","Удача шахтёра","Искатель","Скорость","Эффективность"};
            String[] roman={"","I","II","III","IV","V","VI","VII"};
            var pdc=meta.getPersistentDataContainer();
            for(int i=0;i<keys.length;i++) {
                String key=keys[i];
                int level=upgrade(player,key);
                boolean compatible=!(key.equals("efficiency") && !activeMine.equals("stone"));
                if(key.equals("miner_luck") && cfg.getDouble("upgrades.miner-luck-chance."+level,0.0)<=0.0) compatible=false;
                if(level>0 && compatible) {
                    int bounded=Math.min(7,level);
                    pdc.set(new NamespacedKey(core,"upgrade_"+key),PersistentDataType.INTEGER,bounded);
                    lore.add("§b✦ "+labels[i]+" "+roman[bounded]);
                } else {
                    pdc.remove(new NamespacedKey(core,"upgrade_"+key));
                }
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
    }

    private int customEnchantLevel(Player player,String key) {
        ItemStack held=player.getInventory().getItemInMainHand();
        if(!isSpecialTool(held)) return 0;
        if(!currentMineId(player).equals(toolMine(held))) return 0;
        ItemMeta meta=held.getItemMeta();
        if(meta==null) return 0;
        Integer value=meta.getPersistentDataContainer().get(new NamespacedKey(core,"upgrade_"+key),PersistentDataType.INTEGER);
        return value==null?0:Math.max(0,value);
    }

    private void syncVanillaXp(Player p) {
        int lv=level(p), need=nextXp(lv);
        p.setLevel(lv);
        p.setExp((float)Math.max(0,Math.min(0.999999,xp(p)/(double)need)));
    }

    private void addXp(Player p,long baseAmount,String reason) {
        if (baseAmount<=0) return;
        int flow=Math.min(7,customEnchantLevel(p,"exp_flow"));
        double amount=baseAmount*XP_FLOW[flow];
        long gain=Math.max(1,Math.round(amount));
        String id=uid(p);
        long current=xp(p);
        long total=totalXp(p);
        current=ProgressionMath.saturatedAdd(current,gain,Long.MAX_VALUE/2);
        total=ProgressionMath.saturatedAdd(total,gain,Long.MAX_VALUE/2);
        int lv=level(p);
        boolean levelled=false;
        while (current>=nextXp(lv) && lv<10000) {
            current-=nextXp(lv);
            lv++;
            levelled=true;
        }
        players.set(id+".xp",current);
        players.set(id+".total-xp",total);
        players.set(id+".level",lv);
        players.set(id+".stats.xp-earned",ProgressionMath.saturatedAdd(
            players.getLong(id+".stats.xp-earned",0),gain,Long.MAX_VALUE/2));
        save(players,playersFile);
        syncVanillaXp(p);
        if (levelled) p.sendMessage("§8[§bTerraMine§8] §aНовый уровень: §b"+lv+"§a! Получено EXP: §e"+gain+".");
    }

    private int capacitySlots(Player p) {
        return cfg.getInt("warehouse.base-slots",54)+(warehouseLevel(p)-1)*cfg.getInt("warehouse.slots-per-level",9);
    }
    private int stackSlots(long amount) {
        if (amount<=0) return 0;
        long slots=1L+(amount-1L)/64L;
        return (int)Math.min(Integer.MAX_VALUE,slots);
    }
    private int usedSlots(Player p) {
        ConfigurationSection section=players.getConfigurationSection(uid(p)+".warehouse.items");
        if (section==null) return 0;
        long slots=0;
        for (String key:section.getKeys(false)) {
            long amount=Math.max(0,players.getLong(uid(p)+".warehouse.items."+key,0));
            slots=Math.min(Integer.MAX_VALUE,slots+stackSlots(amount));
        }
        return (int)slots;
    }
    private boolean hasWarehouseSpace(Player p,Material material,long amount) {
        long old=players.getLong(uid(p)+".warehouse.items."+material.name(),0);
        long total;
        try { total=Math.addExact(old,amount); } catch (ArithmeticException ex) { return false; }
        int before=stackSlots(old);
        int after=stackSlots(total);
        return (long)usedSlots(p)-before+after<=capacitySlots(p);
    }
    /**
     * Idempotent warehouse pickup receipt. The receipt and quantity are committed in
     * the same atomic YAML write; after a crash the same world-item UUID is not counted twice.
     * Receipts are intentionally retained so an unloaded chunk cannot re-introduce an old item.
     */
    private synchronized String warehousePickupReceipt(UUID entityId) {
        return "warehouse.delivery-receipts."+entityId;
    }

    private synchronized boolean hasWarehousePickupReceipt(UUID entityId) {
        return !players.getString(warehousePickupReceipt(entityId)+".player","").isBlank();
    }

    private synchronized boolean addWarehouseEntityOnce(Player p,Item entity) {
        if(p==null || entity==null || entity.isDead() || !entity.isValid()) return false;
        UUID entityId=entity.getUniqueId();
        String receipt=warehousePickupReceipt(entityId);
        // Receipts are global to the world-item UUID, not scoped to the picker UUID:
        // another player must not receive the same entity after the original picker saved it.
        if(!players.getString(receipt+".player","").isBlank()) return true;
        ItemStack stack=entity.getItemStack();
        if(stack==null || stack.getType().isAir() || !isAllowedResource(stack.getType())) return false;
        String quantity=uid(p)+".warehouse.items."+stack.getType().name();
        long next;
        try {
            next=Math.addExact(players.getLong(quantity,0L),stack.getAmount());
        } catch(ArithmeticException ex) { return false; }
        players.set(quantity,next);
        if(fishingMaterials.contains(stack.getType())) {
            players.set(uid(p)+".stats.fish-items-collected",
                ProgressionMath.saturatedAdd(players.getLong(uid(p)+".stats.fish-items-collected",0L),stack.getAmount(),Long.MAX_VALUE/2));
        }
        players.set(receipt+".player",uid(p));
        players.set(receipt+".material",stack.getType().name());
        players.set(receipt+".amount",stack.getAmount());
        players.set(receipt+".created",System.currentTimeMillis());
        try {
            saveAtomic(players,playersFile);
            return true;
        } catch(IOException ex) {
            players=YamlConfiguration.loadConfiguration(playersFile);
            boolean committed=!players.getString(receipt+".player","").isBlank();
            core.getLogger().log(committed?java.util.logging.Level.WARNING:java.util.logging.Level.SEVERE,
                "Warehouse pickup receipt save reported an error for "+entityId+"; durableCommit="+committed+": "+ex.getMessage());
            return committed;
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onWarehouseReceiptChunkLoad(ChunkLoadEvent event) {
        for(Entity entity:event.getChunk().getEntities()) {
            if(entity instanceof Item item && hasWarehousePickupReceipt(item.getUniqueId())) {
                item.remove();
            }
        }
    }

    private void cleanupLoadedWarehousePickupReceipts(World world) {
        if(world==null) return;
        for(Chunk chunk:world.getLoadedChunks()) {
            for(Entity entity:chunk.getEntities()) {
                if(entity instanceof Item item && hasWarehousePickupReceipt(item.getUniqueId())) item.remove();
            }
        }
    }

    private ResourceDeliveryPlan.Destination deliverItemEntity(Player player,Item entity,String source) {
        if(player==null || !player.isOnline() || entity==null || entity.isDead() || !entity.isValid()
            || hasPendingTransaction(player.getUniqueId())) return ResourceDeliveryPlan.Destination.REJECT;
        ItemStack stack=entity.getItemStack().clone();
        if(!isAllowedResource(stack.getType())) return ResourceDeliveryPlan.Destination.REJECT;
        if(hasWarehousePickupReceipt(entity.getUniqueId())) {
            entity.remove();
            return ResourceDeliveryPlan.Destination.WAREHOUSE;
        }
        boolean warehouseFits=hasWarehouseSpace(player,stack.getType(),stack.getAmount());
        boolean inventoryFits=fitsInPlayerInventory(player,stack);
        boolean rareAuctionable=isAuctionableRareResource(stack.getType());
        long basePrice=rareAuctionable?salePrice(stack.getType()):0L;
        ResourceDeliveryPlan.Destination destination=ResourceDeliveryPlan.choose(
            warehouseFits,inventoryFits,rareAuctionable,basePrice);
        switch(destination) {
            case WAREHOUSE -> {
                if(!addWarehouseEntityOnce(player,entity)) return ResourceDeliveryPlan.Destination.REJECT;
                entity.remove();
                return ResourceDeliveryPlan.Destination.WAREHOUSE;
            }
            case INVENTORY -> {
                // Leave the entity to Bukkit's native pickup pipeline. EntityPickupItemEvent
                // will be allowed through because the full-stack simulation passed.
                // This avoids a playerdata-save/entity-remove crash window in Magnet IV.
                return ResourceDeliveryPlan.Destination.INVENTORY;
            }
            case PRIVATE_AH -> {
                return core.addOverflowToAh(player,entity,basePrice)
                    ? ResourceDeliveryPlan.Destination.PRIVATE_AH
                    : ResourceDeliveryPlan.Destination.REJECT;
            }
            default -> { return ResourceDeliveryPlan.Destination.REJECT; }
        }
    }

    private synchronized boolean addWarehouse(Player p,Material material,long amount) {
        String path=uid(p)+".warehouse.items."+material.name();
        long next;
        try { next=Math.addExact(players.getLong(path,0),amount); } catch (ArithmeticException ex) { return false; }
        players.set(path,next);
        if (fishingMaterials.contains(material)) {
            players.set(uid(p)+".stats.fish-items-collected",
                ProgressionMath.saturatedAdd(players.getLong(uid(p)+".stats.fish-items-collected",0),amount,Long.MAX_VALUE/2));
        }
        try {
            saveAtomic(players,playersFile);
            return true;
        } catch (IOException ex) {
            players=YamlConfiguration.loadConfiguration(playersFile);
            // An atomic rename can succeed immediately before an I/O layer reports
            // an error. Re-read the durable file before telling the caller to restore
            // the mined block or keep the source item entity.
            boolean committed=players.getLong(path,0L)>=next;
            core.getLogger().log(committed?java.util.logging.Level.WARNING:java.util.logging.Level.SEVERE,
                "Warehouse save reported an error for "+p.getUniqueId()+"; durableCommit="+committed+": "+ex.getMessage());
            return committed;
        }
    }

    /**
     * /ah purchases are always delivered to the buyer's private warehouse first.
     * Two free warehouse slots are required by the owner's purchase rule.
     */
    public boolean canStoreAhPurchase(Player p,ItemStack stack) {
        if(p==null || stack==null || stack.getType().isAir() || !isAllowedResource(stack.getType())) return false;
        int freeSlots=Math.max(0,capacitySlots(p)-usedSlots(p));
        return freeSlots>=2 && hasWarehouseSpace(p,stack.getType(),stack.getAmount());
    }

    /**
     * Idempotent warehouse delivery: the transaction marker and item quantity are
     * committed to players.yml together, so a retry after a restart cannot duplicate it.
     */
    public synchronized boolean storeAhPurchase(Player p,String transactionId,ItemStack stack) {
        if(p==null || transactionId==null || !transactionId.matches("[a-f0-9]{32}")
            || stack==null || stack.getType().isAir() || !isAllowedResource(stack.getType())) return false;
        String marker=uid(p)+".ah-deliveries."+transactionId;
        if(players.getBoolean(marker,false)) return true;
        if(!canStoreAhPurchase(p,stack)) return false;
        String itemPath=uid(p)+".warehouse.items."+stack.getType().name();
        long next;
        try { next=Math.addExact(players.getLong(itemPath,0L),stack.getAmount()); }
        catch(ArithmeticException ex) { return false; }
        players.set(itemPath,next);
        players.set(marker,true);
        try {
            saveAtomic(players,playersFile);
            return true;
        } catch(IOException ex) {
            players=YamlConfiguration.loadConfiguration(playersFile);
            boolean committed=players.getBoolean(marker,false);
            core.getLogger().log(committed?java.util.logging.Level.WARNING:java.util.logging.Level.SEVERE,
                "Warehouse /ah delivery reported an error for "+transactionId+"; durableCommit="+committed+": "+ex.getMessage());
            return committed;
        }
    }
    private Map<Material,Long> warehouseItems(Player p) {
        Map<Material,Long> out=new TreeMap<>(Comparator.comparing(Enum::name));
        ConfigurationSection sec=players.getConfigurationSection(uid(p)+".warehouse.items");
        if (sec!=null) for (String key:sec.getKeys(false)) {
            Material m=Material.matchMaterial(key);
            long count=Math.max(0,players.getLong(uid(p)+".warehouse.items."+key,0));
            if (m!=null && count>0) out.put(m,count);
        }
        return out;
    }

    private boolean isSpecialTool(ItemStack item) {
        if (item==null || item.getType().isAir() || !item.hasItemMeta()) return false;
        ItemMeta meta=item.getItemMeta();
        if (meta.getPersistentDataContainer().has(toolKey,PersistentDataType.STRING)) return true;
        // Backward compatibility: protect server-issued TerraMine tools created before the PDC marker
        // was added, so a legacy starter shovel cannot be dropped or transferred.
        String display=meta.hasDisplayName()?meta.getDisplayName():"";
        if (display.startsWith("§bИнструмент TerraMine:") || display.startsWith("TerraMine Tool:")) return true;
        List<String> lore=meta.getLore();
        if (lore==null) return false;
        return lore.stream().anyMatch(line -> line!=null &&
            (line.contains("TerraMine tool id:") || line.contains("Нельзя выбросить или передать")));
    }
    private String toolMine(ItemStack item) {
        if(!isSpecialTool(item)) return "";
        ItemMeta meta=item.getItemMeta();
        String id=meta.getPersistentDataContainer().get(toolKey,PersistentDataType.STRING);
        if(id!=null && !id.isBlank()) return id;
        String display=meta.hasDisplayName()?meta.getDisplayName():"";
        if(display.contains("Лопата новичка") || display.contains("Инструмент TerraMine: Земля")
            || display.contains("TerraMine Tool: Earth")) return "earth";
        List<String> lore=meta.getLore();
        if(lore!=null) for(String line:lore) {
            if(line==null) continue;
            int marker=line.indexOf("TerraMine tool id:");
            if(marker>=0) {
                String candidate=line.substring(marker+"TerraMine tool id:".length()).trim().toLowerCase(Locale.ROOT);
                if(Set.of("earth","stone","depths","logging","wool","hoe","fishing").contains(candidate)) return candidate;
            }
        }
        return "";
    }
    private boolean hasTool(Player p,String mine) {
        for (ItemStack item:p.getInventory().getContents()) if (mine.equals(toolMine(item))) return true;
        return mine.equals(toolMine(p.getInventory().getItemInOffHand()));
    }
    private boolean holdingTool(Player p,String mine) {
        return mine.equals(toolMine(p.getInventory().getItemInMainHand()));
    }

    private Material toolMaterial(String mine) {
        return switch(mine) {
            case "earth" -> Material.IRON_SHOVEL;
            case "stone" -> Material.IRON_PICKAXE;
            case "depths" -> Material.BARRIER;
            case "logging" -> Material.WOODEN_AXE;
            case "wool" -> Material.SHEARS;
            case "hoe" -> Material.NETHERITE_HOE;
            case "fishing" -> Material.FISHING_ROD;
            default -> Material.STICK;
        };
    }

    private ItemStack createTool(String mine) {
        MineDef def=mines.get(mine);
        if (def==null) return null;
        if (mine.equals("depths")) return null; // Инструмент шахты ещё не утверждён.
        Material material=toolMaterial(mine);
        ItemStack item=new ItemStack(material);
        ItemMeta meta=item.getItemMeta();
        meta.setDisplayName(mine.equals("earth")?"§aЛопата новичка":"§bИнструмент TerraMine: §f"+def.name);
        meta.setLore(List.of("§7Персональный инструмент шахты","§7Шахта: §f"+def.name,
            "§7Нельзя выбросить или передать"));
        meta.getPersistentDataContainer().set(toolKey,PersistentDataType.STRING,mine);
        meta.setUnbreakable(true);
        // Tools intentionally keep their vanilla Minecraft item models.
        // TerraMine GUI icons may use the resource pack; player tools do not.
        item.setItemMeta(meta);
        if (material.getMaxDurability()>0 && !mine.equals("earth")) item.addUnsafeEnchantment(Enchantment.DURABILITY,3);
        if (!mine.equals("earth") && Enchantment.SILK_TOUCH.canEnchantItem(item))
            item.addUnsafeEnchantment(Enchantment.SILK_TOUCH,1);
        if (mine.equals("stone")) {
            int eff=Math.min(7,players.getInt("tool-default-efficiency.stone",0));
            if (eff>0) item.addUnsafeEnchantment(Enchantment.DIG_SPEED,eff);
        }
        return item;
    }

    private void giveTool(Player p,String mine) {
        ItemStack tool=createTool(mine);
        if (tool==null) return;
        Map<Integer,ItemStack> overflow=p.getInventory().addItem(tool);
        if (!overflow.isEmpty()) {
            p.sendMessage("§cОсвободи слот в инвентаре, чтобы получить инструмент.");
            return;
        }
        players.set(uid(p)+".tools."+mine,true);
        players.set(uid(p)+".passes."+mine,true);
        players.set(uid(p)+".current-tool",mine);
        refreshCustomUpgradeEnchantments(p);
        players.set(uid(p)+".current-tool-efficiency",0);
        players.set(uid(p)+".upgrades.efficiency",0);
        save(players,playersFile);
        p.sendMessage("§8[§bTerraMine§8] §aПолучен персональный инструмент: §f"+mines.get(mine).name+".");
    }

    private void ensureStarterTool(Player p) {
        String id=uid(p);
        if (players.getBoolean(id+".starter-tool-issued",false)) return;
        if (!hasTool(p,"earth")) {
            ItemStack tool=createTool("earth");
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(tool);
            if (!overflow.isEmpty()) {
                p.sendMessage("§8[§bTerraMine§8] §eОсвободи слот — стартовая железная лопата ждёт выдачи.");
                return;
            }
        }
        players.set(id+".starter-tool-issued",true);
        players.set(id+".tools.earth",true);
        players.set(id+".current-tool","earth");
        save(players,playersFile);
    }

    private MineDef mineAt(Location loc) {
        for (MineDef mine:mines.values()) if (mine.contains(loc)) return mine;
        return null;
    }
    public boolean canUsePortal(Player player,String portalId) {
        if (player==null || !player.isOnline()) return false;
        if (player.isOp()) return true;
        String id=portalId==null?"":portalId.toLowerCase(Locale.ROOT);
        for (String mine:mines.keySet()) {
            if (id.equals(mine) || id.startsWith(mine+"_") || id.endsWith("_"+mine)) {
                return mineUnlocked(player,mine);
            }
        }
        return false;
    }

    /** Current TerraMine level for owner-only administration commands. */
    public int adminLevel(Player player) {
        return player==null?1:level(player);
    }

    /** Set the player's TerraMine level without changing coins or mine passes. */
    public boolean adminSetLevel(Player player,int newLevel) {
        if(player==null || !player.isOnline() || newLevel<1 || newLevel>10000
            || hasPendingTransaction(player.getUniqueId())) return false;
        String id=uid(player);
        players.set(id+".level",newLevel);
        players.set(id+".xp",0L);
        try {
            saveAtomic(players,playersFile);
        } catch(IOException ex) {
            players=YamlConfiguration.loadConfiguration(playersFile);
            core.getLogger().severe("Admin level update failed for "+player.getUniqueId()+": "+ex.getMessage());
            return false;
        }
        player.setLevel(newLevel);
        player.setExp(0.0f);
        return true;
    }

    /**
     * Reset only mine access/progression. Economy and player level are preserved.
     * All server-issued non-Earth tools are removed and the starter Earth shovel
     * is retained or restored. Existing inventory contents are kept.
     */
    public boolean adminResetLocations(Player player) {
        if(player==null || !player.isOnline() || hasPendingTransaction(player.getUniqueId())) return false;
        // Storage is handled separately from armour and offhand so a reset
        // never overwrites equipped armour or accidentally clears the starter tool.
        ItemStack[] after=player.getInventory().getStorageContents();
        boolean earthPresent=false;
        for(int i=0;i<after.length;i++) {
            ItemStack item=after[i];
            if(!isSpecialTool(item)) continue;
            if("earth".equals(toolMine(item))) {
                if(!earthPresent) earthPresent=true;
                else after[i]=null;
            } else {
                after[i]=null;
            }
        }
        ItemStack offhandAfter=player.getInventory().getItemInOffHand();
        if(isSpecialTool(offhandAfter)) {
            if(!"earth".equals(toolMine(offhandAfter))) offhandAfter=null;
            else if(!earthPresent) earthPresent=true;
            else offhandAfter=null;
        }
        if(!earthPresent) {
            ItemStack starter=createTool("earth");
            if(offhandAfter==null || offhandAfter.getType().isAir()) {
                offhandAfter=starter;
            } else {
                int empty=-1;
                for(int i=0;i<after.length;i++) if(after[i]==null || after[i].getType().isAir()) { empty=i; break; }
                if(empty<0) return false;
                after[empty]=starter;
            }
        }
        String id=uid(player);
        players.set(id+".tools",null);
        players.set(id+".passes",null);
        players.set(id+".tools.earth",true);
        players.set(id+".passes.earth",true);
        players.set(id+".starter-tool-issued",true);
        players.set(id+".current-tool","earth");
        players.set(id+".current-tool-efficiency",0);
        players.set(id+".upgrades.efficiency",0);
        try {
            saveAtomic(players,playersFile);
        } catch(IOException ex) {
            players=YamlConfiguration.loadConfiguration(playersFile);
            core.getLogger().severe("Admin mine reset failed for "+player.getUniqueId()+": "+ex.getMessage());
            return false;
        }
        player.getInventory().setStorageContents(after);
        player.getInventory().setItemInOffHand(offhandAfter);
        refreshCustomUpgradeEnchantments(player);
        return true;
    }

    public boolean adminGrant(Player player,String mineId,long balance,int targetLevel) {
        if (player==null || !player.isOnline() || !mines.containsKey(mineId)
            || mineId.equals("depths") || balance<0 || balance>9_000_000_000_000_000L
            || targetLevel<1 || targetLevel>10000) return false;
        List<String> order=new ArrayList<>(mines.keySet());
        int targetIndex=order.indexOf(mineId);
        if (targetIndex<0) return false;
        ItemStack[] preparedStorage=prepareStorageForToolSwitch(player,mineId);
        if(preparedStorage==null) return false;
        long previousBalance=core.getTMBalance(player.getUniqueId());
        String playerPath=uid(player);
        try {
            core.setTMBalance(player.getUniqueId(),balance);
            for (int i=0;i<=targetIndex;i++) {
                String unlocked=order.get(i);
                players.set(playerPath+".tools."+unlocked,true);
                if (i>0) players.set(playerPath+".passes."+unlocked,true);
            }
            players.set(playerPath+".level",targetLevel);
            players.set(playerPath+".xp",0L);
            players.set(playerPath+".current-tool",mineId);
            players.set(playerPath+".current-tool-efficiency",0);
            players.set(playerPath+".upgrades.efficiency",0);
            saveAtomic(players,playersFile);
        } catch (Exception ex) {
            try { core.setTMBalance(player.getUniqueId(),previousBalance); }
            catch (IOException rollback) { core.getLogger().severe("Could not rollback admin TM grant for "+player.getUniqueId()+": "+rollback.getMessage()); }
            players=YamlConfiguration.loadConfiguration(playersFile);
            core.getLogger().severe("Admin progression grant failed for "+player.getUniqueId()+": "+ex.getMessage());
            return false;
        }
        player.setLevel(targetLevel);
        player.setExp(0.0f);
        applyToolSwitch(player,mineId,preparedStorage);
        save(players,playersFile);
        refreshCustomUpgradeEnchantments(player);
        applyOwnedEffects(player);
        return true;
    }

    private List<String> approvedToolMines() {
        // Mines that have a confirmed server-issued tool. Depths is excluded
        // until the owner approves its dedicated tool.
        return List.of("earth","stone","logging","wool","hoe","fishing");
    }

    private List<String> mineProgressionOrder() {
        return new ArrayList<>(mines.keySet());
    }

    private boolean mineUnlocked(Player p,String mine) {
        if(p.isOp()) return true;
        if(hasPendingTransaction(p.getUniqueId())) return false;
        List<String> order=mineProgressionOrder();
        int index=order.indexOf(mine);
        if(index<0) return false;
        if(index==0) return players.getBoolean(uid(p)+".tools.earth",false);
        if(mine.equals("depths")) return false;
        String previous=order.get(index-1);
        if(previous.equals("depths") || !players.getBoolean(uid(p)+".tools."+previous,false)) return false;
        int required=cfg.getInt("requirements.mines."+mine,-1);
        if(required<0 || level(p)<required) return false;
        return players.getBoolean(uid(p)+".passes."+mine,false);
    }

    private boolean isAllowedResource(Material m) { return resourceMaterials.contains(m) && !fishingMaterials.contains(m); }
    private long salePrice(Material m) { if(!isAllowedResource(m)) return 0L; long value=cfg.getLong("prices.blocks."+m.name(),0L); return value<0L || value>EconomyPricePolicy.MAX_TM_BALANCE?0L:value; }
    private long price(String path) { long value=cfg.getLong(path,0L); return value<0L || value>EconomyPricePolicy.MAX_TM_BALANCE?0L:value; }
    private boolean priceConfigured(String path) { return EconomyPricePolicy.isConfiguredPrice(price(path),cfg.getBoolean("economy.free."+path,false)); }
    private String priceLabel(String path) { long value=price(path); return value>0L?"§6"+fmt(value)+" TM":(cfg.getBoolean("economy.free."+path,false)?"§aбесплатно":"§cне утверждена"); }
    private String fmt(long value) { return String.format(Locale.US,"%,d",value); }

    private void saveAtomic(YamlConfiguration yaml,File file) throws IOException {
        File parent=file.getParentFile();
        if (parent!=null && !parent.exists() && !parent.mkdirs()) throw new IOException("Cannot create "+parent);
        File temp=new File(parent,file.getName()+".txn.tmp");
        try {
            yaml.save(temp);
            try {
                Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            try { Files.deleteIfExists(temp.toPath()); } catch (IOException ignored) {}
            throw ex;
        }
    }

    private void appendHistory(UUID playerId,String reason,long amount,long balance,String txid) {
        String root=playerId.toString();
        ConfigurationSection entries=history.getConfigurationSection(root+".entries");
        if (txid!=null && entries!=null) {
            for (String key:entries.getKeys(false)) {
                if (txid.equals(history.getString(root+".entries."+key+".txid"))) return;
            }
        }
        int next=history.getInt(root+".next-id",1);
        if (entries!=null) {
            for (String key:entries.getKeys(false)) {
                try { next=Math.max(next,Integer.parseInt(key)+1); } catch (NumberFormatException ignored) {}
            }
        }
        String path=root+".entries."+next;
        history.set(root+".next-id",next+1);
        history.set(path+".time",System.currentTimeMillis());
        history.set(path+".reason",reason);
        history.set(path+".amount",amount);
        history.set(path+".balance",balance);
        if (txid!=null) history.set(path+".txid",txid);
    }

    private void applyJournalUpdates(UUID playerId,String txid) {
        String base="pending."+txid;
        List<Map<?,?>> updates=history.getMapList(base+".updates");
        String prefix=playerId.toString()+".";
        for (Map<?,?> update:updates) {
            Object rawPath=update.get("path");
            if (!(rawPath instanceof String path) || !path.startsWith(prefix))
                throw new IllegalStateException("Invalid transaction update path");
            if (Boolean.TRUE.equals(update.get("remove"))) players.set(path,null);
            else players.set(path,update.get("value"));
        }
    }

    private synchronized boolean recoverPendingTransaction(String txid) throws IOException {
        String base="pending."+txid;
        if (!"PREPARED".equalsIgnoreCase(history.getString(base+".status",""))) return false;
        UUID playerId=UUID.fromString(history.getString(base+".uuid"));
        long after=history.getLong(base+".balance-after");
        long delta=history.getLong(base+".delta");
        String reason=history.getString(base+".reason","Операция");
        applyJournalUpdates(playerId,txid);
        saveAtomic(players,playersFile);
        core.setTMBalance(playerId,after);
        appendHistory(playerId,reason,delta,after,txid);
        history.set(base+".status","COMMITTED");
        saveAtomic(history,historyFile);
        return true;
    }

    private synchronized void recoverPendingTransactions() {
        ConfigurationSection pending=history.getConfigurationSection("pending");
        if (pending==null) return;
        for (String txid:new ArrayList<>(pending.getKeys(false))) {
            if (!"PREPARED".equalsIgnoreCase(history.getString("pending."+txid+".status",""))) continue;
            try {
                if (recoverPendingTransaction(txid))
                    core.getLogger().warning("Recovered pending TerraMine transaction "+txid);
            } catch (Exception ex) {
                core.getLogger().severe("Transaction recovery pending for "+txid+": "+ex.getMessage());
            }
        }
    }

    private boolean hasPendingTransaction(UUID playerId) {
        ConfigurationSection pending=history.getConfigurationSection("pending");
        if (pending==null) return false;
        for (String txid:pending.getKeys(false)) {
            String base="pending."+txid;
            if ("PREPARED".equalsIgnoreCase(history.getString(base+".status",""))
                && playerId.toString().equals(history.getString(base+".uuid",""))) return true;
        }
        return false;
    }

    private synchronized TxResult transact(Player p,String reason,long delta,Map<String,Object> updates) {
        if (hasPendingTransaction(p.getUniqueId())) return TxResult.PENDING;
        long before=core.getTMBalance(p.getUniqueId());
        long after;
        try { after=Math.addExact(before,delta); }
        catch (ArithmeticException ex) { return TxResult.OVERFLOW; }
        if(after<0L) return TxResult.INSUFFICIENT;
        if(after>EconomyPricePolicy.MAX_TM_BALANCE) return TxResult.OVERFLOW;
        String txid=UUID.randomUUID().toString();
        List<Map<String,Object>> journalUpdates=new ArrayList<>();
        for (Map.Entry<String,Object> entry:updates.entrySet()) {
            Map<String,Object> update=new LinkedHashMap<>();
            update.put("path",entry.getKey());
            update.put("remove",entry.getValue()==null);
            if (entry.getValue()!=null) update.put("value",entry.getValue());
            journalUpdates.add(update);
        }
        String base="pending."+txid;
        history.set(base+".status","PREPARED");
        history.set(base+".uuid",p.getUniqueId().toString());
        history.set(base+".balance-before",before);
        history.set(base+".balance-after",after);
        history.set(base+".delta",delta);
        history.set(base+".reason",reason);
        history.set(base+".time",System.currentTimeMillis());
        history.set(base+".updates",journalUpdates);
        try {
            saveAtomic(history,historyFile);
        } catch (IOException ex) {
            history.set(base,null);
            core.getLogger().severe("Could not write transaction journal: "+ex.getMessage());
            return TxResult.FAILED;
        }
        try {
            if (!recoverPendingTransaction(txid)) return TxResult.PENDING;
            return TxResult.SUCCESS;
        } catch (Exception ex) {
            core.getLogger().severe("Transaction "+txid+" is journaled and awaits recovery: "+ex.getMessage());
            return TxResult.PENDING;
        }
    }

    private boolean txSucceeded(Player p,TxResult result) {
        switch (result) {
            case SUCCESS -> { return true; }
            case INSUFFICIENT -> p.sendMessage("§cНедостаточно TM.");
            case OVERFLOW -> p.sendMessage("§cСумма операции превышает допустимый баланс TM.");
            case FAILED -> p.sendMessage("§cНе удалось записать операцию. Ничего не изменено.");
            case PENDING -> p.sendMessage("§eОперация записана в журнал восстановления. Не повторяй её; система завершит её при следующем входе/запуске.");
        }
        return false;
    }

    private void buyWarehouseLevel(Player p) {
        int current=warehouseLevel(p), max=cfg.getInt("warehouse.max-level",10);
        if (current>=max) { p.sendMessage("§aСклад уже максимального уровня."); return; }
        int next=current+1; String pricePath="prices.warehouse."+next;
        long cost=price(pricePath);
        if(!priceConfigured(pricePath)) { p.sendMessage("§eЦена расширения склада не утверждена или отключена. TM не списаны."); return; }
        Map<String,Object> updates=new LinkedHashMap<>();
        updates.put(uid(p)+".warehouse.level",next);
        if (!txSucceeded(p,transact(p,"Расширение склада до уровня "+next,-cost,updates))) return;
        p.sendMessage("§aСклад расширен до уровня "+next+".");
        openWarehouse(p);
    }

    private boolean sellOne(Player p,Material material) {
        String path=uid(p)+".warehouse.items."+material.name();
        long amount=players.getLong(path,0);
        if(!isAllowedResource(material)) { p.sendMessage("§cРыболовный улов хранится на складе, но не продаётся за TM."); return false; }
        long unit=salePrice(material);
        if(amount<=0) { p.sendMessage("§cЭтого ресурса нет на складе."); return false; }
        if(unit<=0) { p.sendMessage("§eЦена "+material.name()+" ещё не утверждена. Продажа отключена."); return false; }
        long total=EconomyPricePolicy.saleTotal(amount,unit);
        if(total<0L || EconomyPricePolicy.balanceAfter(core.getTMBalance(p.getUniqueId()),total)<0L) { p.sendMessage("§cСумма продажи превышает допустимый баланс TM."); return false; }
        Map<String,Object> updates=new LinkedHashMap<>(); updates.put(path,null);
        if(!txSucceeded(p,transact(p,"Продажа "+material.name()+" × "+amount,total,updates))) return false;
        p.sendMessage("§aПродано "+amount+" × "+material.name()+" за §e"+fmt(total)+" TM§a.");
        openWarehouse(p); return true;
    }

    private void sellAll(Player p) {
        Map<Material,Long> items=new TreeMap<>(Comparator.comparing(Enum::name));
        for(Map.Entry<Material,Long> e:warehouseItems(p).entrySet()) if(isAllowedResource(e.getKey())) items.put(e.getKey(),e.getValue());
        if(items.isEmpty()) { p.sendMessage("§eНет добытых блоков для продажи. Рыболовный улов остаётся на складе."); openWarehouse(p); return; }
        long total=0L; List<String> missing=new ArrayList<>();
        for(Map.Entry<Material,Long> e:items.entrySet()) {
            long line=EconomyPricePolicy.saleTotal(e.getValue(),salePrice(e.getKey()));
            if(line<0L) missing.add(e.getKey().name());
            else { total=EconomyPricePolicy.balanceAfter(total,line); if(total<0L) { p.sendMessage("§cСумма продажи превышает лимит TM."); return; } }
        }
        if(!missing.isEmpty()) { p.sendMessage("§eПродажа отменена: не заданы цены для "+String.join(", ",missing)+". Ничего не списано."); return; }
        if(total<=0L || EconomyPricePolicy.balanceAfter(core.getTMBalance(p.getUniqueId()),total)<0L) { p.sendMessage("§cСумма продажи нулевая или превысит лимит TM."); return; }
        Map<String,Object> updates=new LinkedHashMap<>();
        for(Material m:items.keySet()) updates.put(uid(p)+".warehouse.items."+m.name(),null);
        if(!txSucceeded(p,transact(p,"Продажа добытых блоков",total,updates))) return;
        p.sendMessage("§aДобытые блоки проданы за §e"+fmt(total)+" TM§a. Рыболовный улов сохранён.");
        openWarehouse(p);
    }

    private void open(Player p,String page,String title) {
        MenuHolder holder=new MenuHolder(page);
        Inventory inv=Bukkit.createInventory(holder,54,title);
        fillFrame(inv);
        p.openInventory(inv);
    }

    private void fillFrame(Inventory inv) {
        ItemStack pane=new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta=pane.getItemMeta(); meta.setDisplayName("§8TerraMine"); pane.setItemMeta(meta);
        for (int i=0;i<9;i++) { inv.setItem(i,pane); inv.setItem(45+i,pane); }
        for (int row=1;row<5;row++) { inv.setItem(row*9,pane); inv.setItem(row*9+8,pane); }
    }

    /** A stronger, separate frame around the 21-slot warehouse grid. */
    private void fillWarehouseFrame(Inventory inv) {
        fillFrame(inv);
        ItemStack edge=new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta=edge.getItemMeta();
        meta.setDisplayName("§8▌");
        edge.setItemMeta(meta);
        for(int slot:new int[]{9,17,18,26,27,35,36,37,38,39,40,41,42,43,44}) inv.setItem(slot,edge);
        ItemStack accent=new ItemStack(Material.YELLOW_STAINED_GLASS_PANE);
        ItemMeta accentMeta=accent.getItemMeta();
        accentMeta.setDisplayName("§6Склад");
        accent.setItemMeta(accentMeta);
        inv.setItem(8,accent);
    }

    private int customModelData(Material material,String name) {
        return MenuItemModels.customModelData(material,name);
    }

    private ItemStack menuItem(Material material,String name,List<String> lore) {
        ItemStack item=new ItemStack(material);
        ItemMeta meta=item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES, org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS, org.bukkit.inventory.ItemFlag.HIDE_UNBREAKABLE);
        int model=customModelData(material,name);
        if(model>0) meta.setCustomModelData(model);
        item.setItemMeta(meta);
        return item;
    }

    public void openMainMenu(Player p) {
        MenuHolder holder=new MenuHolder("MAIN");
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Главное меню");
        fillFrame(inv);
        inv.setItem(4,menuItem(Material.GOLD_NUGGET,"§6Баланс TM",List.of("§e"+fmt(core.getTMBalance(p.getUniqueId()))+" TM","§7Единая валюта TerraMine")));
        inv.setItem(10,menuItem(Material.CHEST,"§6Склад",List.of("§7Уровень: "+warehouseLevel(p)+"/10","§7Ячейки: "+usedSlots(p)+"/"+capacitySlots(p),"§eОткрыть и продать ресурсы")));
        inv.setItem(12,menuItem(Material.END_PORTAL_FRAME,"§aШахты",List.of("§7Текущая локация и следующая неизвестная","§eОткрыть доступы")));
        inv.setItem(19,menuItem(Material.EMERALD,"§dПрокачки",List.of("§78 направлений улучшений","§eОткрыть прокачки")));
        inv.setItem(21,menuItem(Material.BOOK,"§bЗадания",List.of("§7Ежедневные и еженедельные задания открытых шахт","§eОткрыть доску заданий")));
        inv.setItem(28,menuItem(Material.FIREWORK_STAR,"§eНаграды",List.of("§7Награды и достижения","§8Таблица наград ещё настраивается")));
        inv.setItem(30,menuItem(Material.IRON_INGOT,"§bСтатистика",List.of("§7Нажми, чтобы открыть личную статистику.")));
        inv.setItem(37,menuItem(Material.IRON_PICKAXE,"§aИнструменты",List.of("§7Все утверждённые инструменты","§7Стоимость и требуемый уровень","§eОткрыть")));
        inv.setItem(39,menuItem(Material.CLOCK,"§6История TM",List.of("§7Последние покупки и продажи","§eОткрыть историю")));
        inv.setItem(34,menuItem(Material.GOLDEN_HELMET,"§6Таблица лидеров",List.of("§7Время в игре • Баланс • Блоки","§eТоп-3 игроков")));
        inv.setItem(16,menuItem(Material.COMPARATOR,"§7Настройки",List.of("§7Настройки игрового интерфейса")));
        inv.setItem(13,menuItem(Material.EXPERIENCE_BOTTLE,"§bУровень "+level(p),List.of("§7EXP: "+fmt(xp(p))+"/"+fmt(nextXp(level(p))),"§7Всего EXP: "+fmt(totalXp(p)))));
        inv.setItem(40,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        p.openInventory(inv);
    }

    private void openWarehouse(Player p) { openWarehouse(p,0); }

    private void openWarehouse(Player p,int requestedPage) {
        MenuHolder holder=new MenuHolder("WAREHOUSE",requestedPage);
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Склад");
        fillWarehouseFrame(inv);
        inv.setItem(4,menuItem(Material.CHEST,"§6Личный склад",List.of("§7Уровень: "+warehouseLevel(p)+"/10",
            "§7Ячейки: "+usedSlots(p)+"/"+capacitySlots(p),"§7Сохраняется после выхода и рестарта")));
        List<Map.Entry<Material,Long>> entries=new ArrayList<>(warehouseItems(p).entrySet());
        final int[] gridSlots={10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34};
        int pages=Math.max(1,(entries.size()+gridSlots.length-1)/gridSlots.length);
        holder.pageIndex=Math.max(0,Math.min(requestedPage,pages-1));
        int start=holder.pageIndex*gridSlots.length;
        int end=Math.min(entries.size(),start+gridSlots.length);
        for (int i=start;i<end;i++) {
            Map.Entry<Material,Long> entry=entries.get(i);
            Material m=entry.getKey();
            ItemStack item=new ItemStack(m);
            ItemMeta meta=item.getItemMeta();
            meta.setDisplayName("§f"+pretty(m));
            boolean sellable=isAllowedResource(m);
            meta.setLore(List.of("§7Количество: §e"+fmt(entry.getValue()),
                "§7Цена за блок: "+(sellable?(salePrice(m)>0?"§e"+fmt(salePrice(m))+" TM":"§cне настроена"):"§cне продаётся"),
                sellable?"§eНажми для продажи этого ресурса":"§7Рыболовный улов хранится отдельно от экономики TM."));
            item.setItemMeta(meta);
            int slot=gridSlots[i-start];
            inv.setItem(slot,item);
            holder.materialSlots.put(slot,m);
        }
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
        inv.setItem(46,menuItem(Material.PAPER,"§7Страница "+(holder.pageIndex+1)+"/"+pages,List.of("§7Ресурсов: "+entries.size())));
        if (holder.pageIndex>0) inv.setItem(47,menuItem(Material.SPECTRAL_ARROW,"§eПредыдущая страница",List.of()));
        inv.setItem(49,menuItem(Material.GOLD_INGOT,"§aПродать всё",List.of("§7Продать только добываемые ресурсы","§eПеред продажей будет подтверждение")));
        if (holder.pageIndex<pages-1) inv.setItem(52,menuItem(Material.SPECTRAL_ARROW,"§eСледующая страница",List.of()));
        int nextLevel=warehouseLevel(p)+1;
        inv.setItem(51,menuItem(Material.ANVIL,"§bРасширить склад",List.of("§7Следующий уровень: "+Math.min(10,nextLevel)+"/10",
            "§7Цена: "+priceLabel("prices.warehouse."+nextLevel))));
        inv.setItem(53,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        p.openInventory(inv);
    }

    private String pretty(Material m) {
        return switch(m) {
            case DIRT -> "Земля";
            case GRASS_BLOCK -> "Дёрн";
            case COARSE_DIRT -> "Каменистая земля";
            case PODZOL -> "Подзол";
            case ROOTED_DIRT -> "Корнистая земля";
            case MYCELIUM -> "Мицелий";
            case MUD -> "Грязь";
            case CLAY -> "Глина";
            case PACKED_MUD -> "Плотная грязь";
            case STONE -> "Камень";
            case COBBLESTONE -> "Булыжник";
            case GRANITE -> "Гранит";
            case DIORITE -> "Диорит";
            case ANDESITE -> "Андезит";
            case TUFF -> "Туф";
            case CALCITE -> "Кальцит";
            case COPPER_ORE -> "Медная руда";
            case COAL_ORE -> "Угольная руда";
            case IRON_ORE -> "Железная руда";
            case DIAMOND_ORE -> "Алмазная руда";
            case LAPIS_ORE -> "Лазуритовая руда";
            case EMERALD_ORE -> "Изумрудная руда";
            case DEEPSLATE_DIAMOND_ORE -> "Глубинная алмазная руда";
            case OAK_LOG -> "Дубовое бревно";
            case BIRCH_LOG -> "Берёзовое бревно";
            case SPRUCE_LOG -> "Еловое бревно";
            case ACACIA_LOG -> "Акациевое бревно";
            case BAMBOO_PLANKS -> "Бамбуковые доски";
            case JUNGLE_LOG -> "Тропическое дерево";
            case MANGROVE_LOG -> "Мангровое дерево";
            case CHERRY_LOG -> "Вишнёвое дерево";
            case WHITE_WOOL -> "Белая шерсть";
            case BROWN_WOOL -> "Коричневая шерсть";
            case BLACK_WOOL -> "Чёрная шерсть";
            case GREEN_WOOL -> "Зелёная шерсть";
            case BLUE_WOOL -> "Синяя шерсть";
            case PURPLE_WOOL -> "Фиолетовая шерсть";
            case GRAY_WOOL -> "Серая шерсть";
            case YELLOW_WOOL -> "Жёлтая шерсть";
            case RED_WOOL -> "Красная шерсть";
            case CYAN_WOOL -> "Бирюзовая шерсть";
            case HAY_BLOCK -> "Сноп сена";
            case MOSS_BLOCK -> "Блок мха";
            case TARGET -> "Мишень";
            case SPONGE -> "Губка";
            case DRIED_KELP_BLOCK -> "Блок сушёной ламинарии";
            case SCULK -> "Скалк";
            case SHROOMLIGHT -> "Грибосвет";
            case COD -> "Сырая треска";
            case SALMON -> "Сырой лосось";
            case PUFFERFISH -> "Иглобрюх";
            case LEATHER -> "Кожа";
            case BOWL -> "Миска";
            case STRING -> "Нить";
            case STICK -> "Палка";
            case POTION -> "Колба воды";
            case BONE -> "Кость";
            case SADDLE -> "Седло";
            case TROPICAL_FISH -> "Тропическая рыба";
            case LEATHER_BOOTS -> "Кожаные ботинки";
            case ROTTEN_FLESH -> "Гнилая плоть";
            default -> {
                String s=m.name().toLowerCase(Locale.ROOT).replace('_',' ');
                yield s.substring(0,1).toUpperCase(Locale.ROOT)+s.substring(1);
            }
        };
    }

    private void openSellItem(Player p,Material m) {
        MenuHolder holder=new MenuHolder("SELL_ITEM");
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Продажа");
        fillFrame(inv);
        long count=players.getLong(uid(p)+".warehouse.items."+m.name(),0);
        long price=salePrice(m);
        long total=0L;
        boolean sellable=isAllowedResource(m);
        boolean totalValid=sellable && price>0;
        if(totalValid) {
            total=EconomyPricePolicy.saleTotal(count,price);
            if(total<0L) totalValid=false;
        }
        inv.setItem(22,menuItem(m,"§f"+pretty(m),List.of("§7Количество: §e"+fmt(count),
            "§7Цена за блок: "+(!sellable?"§cне продаётся":(price>0?"§e"+fmt(price)+" TM":"§cне настроена")),
            "§7Всего: "+(totalValid?"§e"+fmt(total)+" TM":"§cне рассчитано/слишком большая сумма"))));
        inv.setItem(30,menuItem(sellable?Material.LIME_WOOL:Material.GRAY_WOOL,sellable?"§aПродать этот ресурс":"§8Продажа отключена",List.of(sellable?"§7Продать весь запас этого блока":"§7Рыболовный улов хранится, но не продаётся за TM.")));
        inv.setItem(32,menuItem(Material.RED_WOOL,"§cОтмена",List.of("§7Вернуться на склад")));
        p.openInventory(inv);
        if(sellable) holder.materialSlots.put(30,m);
    }

    private void openSellAllConfirm(Player p) {
        MenuHolder holder=new MenuHolder("SELL_ALL");
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Подтверждение");
        fillFrame(inv);
        Map<Material,Long> items=new TreeMap<>(Comparator.comparing(Enum::name));
        for(Map.Entry<Material,Long> e:warehouseItems(p).entrySet()) if(isAllowedResource(e.getKey())) items.put(e.getKey(),e.getValue());
        long total=0; List<String> missing=new ArrayList<>();
        try {
            for (Map.Entry<Material,Long> e:items.entrySet()) {
                long unit=salePrice(e.getKey());
                long line=EconomyPricePolicy.saleTotal(e.getValue(),unit);
                if(line<0L) missing.add(e.getKey().name());
                else { total=EconomyPricePolicy.balanceAfter(total,line); if(total<0L) throw new ArithmeticException("TM cap"); }
            }
        } catch (ArithmeticException ex) { missing.add("СЛИШКОМ_БОЛЬШАЯ_СУММА"); }
        List<String> lore=new ArrayList<>();
        lore.add("§7Ресурсов: §e"+items.size());
        lore.add("§7Предварительная сумма: §e"+fmt(total)+" TM");
        if (!missing.isEmpty()) {
            lore.add("§cНе заданы цены: "+missing.size());
            lore.add("§8Продажа не выполнится, пока все цены не заполнены.");
        }
        inv.setItem(22,menuItem(Material.PAPER,"§eВы уверены, что хотите продать всё?",lore));
        inv.setItem(29,menuItem(Material.LIME_WOOL,"§aДА — продать всё",List.of("§7Подтвердить продажу")));
        inv.setItem(33,menuItem(Material.RED_WOOL,"§cНЕТ — отмена",List.of("§7Вернуться на склад")));
        p.openInventory(inv);
    }

    private void fillUpgradeFrame(Inventory inv) {
        ItemStack dark=menuItem(Material.BLACK_STAINED_GLASS_PANE,"§8 ",List.of());
        ItemStack gold=menuItem(Material.YELLOW_STAINED_GLASS_PANE,"§6 ",List.of());
        for(int slot=0;slot<9;slot++){inv.setItem(slot,dark);inv.setItem(45+slot,dark);}
        for(int row=1;row<5;row++){inv.setItem(row*9,dark);inv.setItem(row*9+8,dark);}
        for(int slot:new int[]{1,7,9,17,36,44}) inv.setItem(slot,gold);
    }

    private void openUpgrades(Player p) { openUpgrades(p,0); }

    private void openUpgrades(Player p,int requestedPage) {
        MenuHolder holder=new MenuHolder("UPGRADES",Math.max(0,Math.min(1,requestedPage)));
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Прокачки");
        fillUpgradeFrame(inv);
        String active=currentMineId(p);
        inv.setItem(4,menuItem(Material.ENCHANTED_BOOK,"§6§lПРОКАЧКИ И ЗАЧАРОВАНИЯ",List.of(
            "§7Текущий инструмент: §f"+toolDisplayName(active),
            "§7Эффекты накладываются на персональный инструмент.",
            "§7Добыча: склад → инвентарь → /ah только для Very Rare+."
        )));
        int[] itemSlots={10,19,28,37};
        int[] buttonSlots={16,25,34,43};
        Material[] icons={Material.BARRIER,Material.IRON_NUGGET,Material.EMERALD,Material.SUGAR,
            Material.CLOCK,Material.EXPERIENCE_BOTTLE,Material.SPYGLASS,Material.NETHER_STAR};
        String[] roman={"0","I","II","III","IV","V","VI","VII"};
        int offset=holder.pageIndex*4;
        for(int row=0;row<4;row++) {
            int index=offset+row;
            if(index>=UPGRADE_DISPLAY_ORDER.length) break;
            String key=UPGRADE_DISPLAY_ORDER[index];
            int dataIndex=Arrays.asList(UPGRADE_KEYS).indexOf(key);
            int max=UPGRADE_MAX[dataIndex];
            int current=upgrade(p,key),next=current+1;
            long cost=price("prices.upgrades."+key+"."+next);
            int required=cfg.getInt("requirements.upgrades."+key+"."+next,-1);
            boolean compatible=!(key.equals("efficiency") && !active.equals("stone"));
            boolean configured=!key.equals("power")
                && (!key.equals("miner_luck") || cfg.getDouble("upgrades.miner-luck-chance."+next,0.0)>0.0);
            boolean lockedBur=key.equals("bur") && next==3 && !hasUnlockedNinthMine(p);
            boolean canBuy=current<max && compatible && configured && !lockedBur
                && priceConfigured("prices.upgrades."+key+"."+next) && required>=0 && level(p)>=required;
            List<String> lore=new ArrayList<>();
            lore.add("§8━━━━━━━━━━━━━━━━━━━━");
            lore.add("§7Уровень: §d"+current+"§7/§f"+max);
            if(current<max) {
                lore.add("§7Следующий: §d"+roman[Math.min(7,next)]);
                lore.add("§7Требуемый уровень: "+(required>=0?"§e"+required:"§cне утверждён"));
                lore.add("§7Цена: "+priceLabel("prices.upgrades."+key+"."+next));
            } else lore.add("§aМаксимальный уровень");
            lore.addAll(upgradeDescription(p,key,current));
            if(key.equals("miner_luck") && next<=5) {
                double chance=cfg.getDouble("upgrades.miner-luck-chance."+next,0.0);
                lore.add("§7Шанс бонусного блока: "+(chance>0?"§a"+String.format(Locale.US,"%.0f%%",chance*100.0):"§cне настроен"));
                lore.add("§8Предложение баланса; цену/уровень утвердить отдельно.");
            }
            if(!compatible) lore.add("§cДоступно только на инструменте Камня.");
            if(lockedBur) lore.add("§c5×5 откроется после открытия 9-й шахты.");
            if(!configured) lore.add("§cЭффект ещё не настроен.");
            if(current<max && !canBuy && configured && !lockedBur && compatible) {
                if(required<0 || !priceConfigured("prices.upgrades."+key+"."+next)) lore.add("§8Ожидает утверждения цены и уровня.");
                else if(level(p)<required) lore.add("§cТвой уровень пока недостаточен.");
            }
            inv.setItem(itemSlots[row],menuItem(icons[index],"§6"+UPGRADE_NAMES[dataIndex]+" §8["+roman[Math.min(7,current)]+"]",lore));
            holder.stringSlots.put(buttonSlots[row],key);
            inv.setItem(buttonSlots[row],menuItem(
                current>=max?Material.EMERALD_BLOCK:(canBuy?Material.LIME_DYE:Material.GRAY_DYE),
                current>=max?"§aМаксимум":(canBuy?"§aУлучшить":"§8Недоступно"),
                List.of(current>=max?"§aВсе уровни получены":"§7"+UPGRADE_NAMES[dataIndex],
                    canBuy?"§eНажми для покупки":"§7Условие указано на карточке слева")));
            int rowStart=9+row*9;
            for(int col=2;col<=6;col++) {
                int filler=rowStart+col;
                if(inv.getItem(filler)==null) inv.setItem(filler,menuItem(Material.PURPLE_STAINED_GLASS_PANE,"§5 ",List.of()));
            }
        }
        if(upgrade(p,"bur")>0) inv.setItem(47,menuItem(Material.PISTON,"§6Настройка БУРа",List.of(
            "§7Выбранный размер: §e"+selectedBurSize(p)+"×"+selectedBurSize(p),
            "§7Только разрешённые блоки текущей шахты.",
            "§eОткрыть настройку"
        )));
        if(holder.pageIndex>0) inv.setItem(46,menuItem(Material.ARROW,"§eНазад",List.of("§7Предыдущая страница")));
        inv.setItem(49,menuItem(Material.PAPER,"§7Страница "+(holder.pageIndex+1)+"/2",List.of("§7Всего улучшений: 8")));
        if(holder.pageIndex<1) inv.setItem(52,menuItem(Material.ARROW,"§eДалее",List.of("§7Следующая страница")));
        inv.setItem(45,menuItem(Material.ARROW,"§eВ главное меню",List.of()));
        inv.setItem(53,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        p.openInventory(inv);
    }

    private List<String> upgradeDescription(Player p,String key,int lv) {
        return switch(key) {
            case "magnet" -> List.of("§7Собирает выпавшие ресурсы рядом с игроком.",
                "§7I–IV: радиус 2 / 4 / 6 / 8 блоков.",
                "§7IV дополнительно собирает ресурсы автоматически.");
            case "bur" -> List.of("§7Кастомное зачарование на инструменте.",
                "§7I — 2×2  •  II — 3×3  •  III — 5×5.",
                "§7Ломает плоскость перед игроком.",
                "§7Не трогает границы и чужие блоки.",
                "§8Размер и переключатель: /bur menu.");
            case "power" -> List.of("§cПокупка отключена: эффекты четырёх уровней не утверждены.");
            case "exp_flow" -> List.of("§7Множитель EXP: ×"+String.format(Locale.US,"%.2f",XP_FLOW[Math.min(7,lv)]));
            case "miner_luck" -> List.of("§7Даёт шанс получить дополнительный блок.",
                "§7Бонус отправляется на склад, а не в TM.",
                "§8Точные шансы включатся после настройки game.yml.");
            case "finder" -> List.of("§7Показывает только Очень редкие и более редкие блоки.",
                "§7Обычные, Необычные и Редкие не отображаются.",
                "§eПосле покупки используй /tmfinder.");
            case "speed" -> List.of("§7Даёт эффект Скорость I–V.",
                "§7Длительность эффекта: 30 минут.",
                "§7Более высокий уровень — выше скорость.");
            case "efficiency" -> {
                List<String> info=new ArrayList<>("stone".equals(players.getString(uid(p)+".current-tool",""))
                    ? List.of("§7Ускоряет добычу текущей киркой Камня.",
                        "§7Максимальный уровень улучшения: VII.")
                    : List.of("§8Доступна только с инструментом шахты Камень.",
                        "§8На лопату Земли и другие инструменты не действует."));
                info.add("§7При покупке нового инструмента улучшение сбрасывается.");
                yield info;
            }
            default -> List.of();
        };
    }

    private String currentMineId(Player p) {
        String id=players.getString(uid(p)+".current-tool","earth");
        return mines.containsKey(id) ? id : "earth";
    }

private String toolDisplayName(String mine) {
        return switch(mine) {
            case "earth" -> "Лопата новичка";
            case "depths" -> "Инструмент не утверждён";
            case "stone" -> "Железная кирка";
            case "logging" -> "Деревянный топор";
            case "wool" -> "Ножницы";
            case "hoe" -> "Незеритовая мотыга";
            case "fishing" -> "Удочка";
            default -> "Инструмент не утверждён";
        };
    }

    private void openTools(Player p) {
        MenuHolder holder=new MenuHolder("TOOLS");
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Твои инструменты");
        fillUpgradeFrame(inv);
        String currentId=currentMineId(p);
        MineDef current=mines.get(currentId);
        inv.setItem(4,menuItem(Material.IRON_PICKAXE,"§6§lТЕКУЩИЙ ИНСТРУМЕНТ",List.of(
            "§7Тебе показывается только открытая шахта",
            "§7и одна следующая неизвестная локация.",
            "§8Будущие инструменты закрыты до прохождения."
        )));
        if(current!=null) {
            ItemStack currentToolIcon=menuItem(toolMaterial(currentId),
                currentId.equals("earth")?"§aЛопата новичка":"§a"+toolDisplayName(currentId),
                List.of("§7Шахта: §f"+current.name,
                    "§aТекущий персональный инструмент",
                    "§7Нельзя выбросить или передать"));
            inv.setItem(20,currentToolIcon);
            inv.setItem(24,menuItem(Material.LIME_DYE,"§aТекущий доступ открыт",List.of(
                "§7Уровень игрока: §e"+level(p),
                "§7Пропуск и инструмент активны."
            )));
        }
        List<String> order=mineProgressionOrder();
        int index=order.indexOf(currentId);
        if(index>=0 && index+1<order.size()) {
            String nextId=order.get(index+1);
            MineDef next=mines.get(nextId);
            int required=cfg.getInt("requirements.mines."+nextId,-1);
            String toolPath="prices.tools."+nextId,passPath="prices.passes."+nextId;
            long toolCost=price(toolPath);
            boolean ownsPass=players.getBoolean(uid(p)+".passes."+nextId,false);
            long passCost=ownsPass?0L:price(passPath);
            List<String> lore=new ArrayList<>();
            lore.add("§7Следующая локация неизвестна.");
            lore.add("§8Инструмент скрыт до открытия.");
            lore.add("§7Требуемый уровень: "+(required>=0?"§e"+required:"§cне утверждён"));
            lore.add("§7Инструмент: "+priceLabel(toolPath));
            lore.add("§7Пропуск: "+(ownsPass?"§aуже получен":priceLabel(passPath)));
            boolean unlocked=mineUnlocked(p,currentId);
            if(!unlocked) lore.add("§cСначала открой текущую шахту.");
            else if(required<0 || !priceConfigured(toolPath) || (!ownsPass && !priceConfigured(passPath))) lore.add("§8Покупка ожидает утверждения цены/уровня.");
            else if(level(p)<required) lore.add("§cПока не хватает уровня.");
            else lore.add("§eНажми, чтобы купить следующий пропуск и инструмент.");
            inv.setItem(29,menuItem(Material.BEDROCK,"§8???",lore));
            if(unlocked && required>=0 && priceConfigured(toolPath) && (ownsPass || priceConfigured(passPath)) && level(p)>=required) {
                inv.setItem(33,menuItem(Material.GOLD_INGOT,"§6Открыть следующую локацию",List.of(
                    "§7Сумма: §e"+fmt(safePriceSum(toolCost,passCost))+" TM",
                    "§eНажми для покупки."
                )));
                holder.stringSlots.put(33,nextId);
            } else {
                inv.setItem(33,menuItem(Material.GRAY_STAINED_GLASS_PANE,"§8Покупка закрыта",List.of(
                    "§7Сначала выполни требования на бедрок-карточке."
                )));
            }
        }
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
        inv.setItem(53,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        p.openInventory(inv);
    }

    private void openMines(Player p) {
        MenuHolder holder=new MenuHolder("MINES");
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Шахты");
        fillUpgradeFrame(inv);
        List<String> order=mineProgressionOrder();
        String currentId=currentMineId(p);
        int currentIndex=order.indexOf(currentId);
        if(currentIndex<0) currentIndex=0;
        MineDef current=mines.get(order.get(currentIndex));
        boolean currentOpen=mineUnlocked(p,current.id);
        inv.setItem(20,menuItem(currentOpen?Material.LIME_DYE:Material.GRAY_DYE,
            "§a"+current.name,List.of(
                currentOpen?"§aТекущая локация открыта":"§cТребуется доступ",
                "§7Инструмент: §f"+toolDisplayName(current.id),
                "§7Уровень игрока: §e"+level(p)
            )));
        if(currentIndex+1<order.size()) {
            String nextId=order.get(currentIndex+1);
            MineDef next=mines.get(nextId);
            int required=cfg.getInt("requirements.mines."+nextId,-1);
            long passCost=price("prices.passes."+nextId);
            long toolCost=price("prices.tools."+nextId);
            List<String> nextLore=new ArrayList<>();
            nextLore.add("§7Следующая локация скрыта.");
            nextLore.add("§8Название шахты и блок неизвестны.");
            if(currentOpen) {
                nextLore.add("§7Требуемый уровень: "+(required>=0?"§e"+required:"§cне утверждён"));
                nextLore.add("§7Пропуск: "+priceLabel("prices.passes."+nextId));
                nextLore.add("§7Инструмент: "+priceLabel("prices.tools."+nextId));
                nextLore.add("§eПокупка находится во вкладке Инструменты.");
            } else {
                nextLore.add("§cСначала открой текущую локацию.");
            }
            inv.setItem(24,menuItem(Material.BEDROCK,"§8???",nextLore));
        }
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
        inv.setItem(53,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        p.openInventory(inv);
    }

    private void openProfile(Player p) {
        open(p,"PROFILE","§bTerraMine • Профиль");
        Inventory inv=p.getOpenInventory().getTopInventory();
        inv.setItem(4,menuItem(Material.PLAYER_HEAD,"§b"+p.getName(),List.of(
            "§7Уровень: §e"+level(p),
            "§7EXP: §e"+fmt(xp(p))+"/"+fmt(nextXp(level(p))),
            "§7Всего EXP: §e"+fmt(totalXp(p)),
            "§7Баланс: §e"+fmt(core.getTMBalance(p.getUniqueId()))+" TM",
            "§7Добыто блоков: §e"+fmt(players.getLong(uid(p)+".stats.blocks-mined",0)),
            "§7Поймано: §e"+fmt(players.getLong(uid(p)+".stats.fish-caught",0)))));
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
    }

    private void openStats(Player p) {
        open(p,"STATS","§bTerraMine • Статистика");
        Inventory inv=p.getOpenInventory().getTopInventory();
        inv.setItem(22,menuItem(Material.BOOK,"§bСтатистика игрока",List.of(
            "§7Добыто блоков: §e"+fmt(players.getLong(uid(p)+".stats.blocks-mined",0)),
            "§7Всего EXP: §e"+fmt(totalXp(p)),
            "§7Поймано предметов: §e"+fmt(players.getLong(uid(p)+".stats.fish-caught",0)),
            "§7Текущий уровень: §e"+level(p))));
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
    }

    public void openLeaderboardMenu(Player viewer) { if(viewer!=null && viewer.isOnline()) openLeaderboard(viewer,0); }

    private void openLeaderboard(Player viewer) { openLeaderboard(viewer,0); }

    private void openLeaderboard(Player viewer,int requestedTab) {
        MenuHolder holder=new MenuHolder("LEADERBOARD",Math.max(0,Math.min(3,requestedTab)));
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • Таблица лидеров");
        fillFrame(inv);
        inv.setItem(4,menuItem(Material.GOLDEN_HELMET,"§6§lКОРОНА • ТАБЛИЦА ЛИДЕРОВ",List.of(
            "§7Топ игроков TerraMine",
            "§7Блоки • Монеты • Уровень • Время",
            "§8Администратор: /leaderboard reset <ник> <тип>"
        )));
        String[] metricIds={"blocks","money","level","playtime"};
        String[] tabNames={"§bБлоки","§6Монеты TM","§dУровень","§eВремя"};
        Material[] tabIcons={Material.DIAMOND_PICKAXE,Material.GOLD_NUGGET,Material.EXPERIENCE_BOTTLE,Material.CLOCK};
        int[] tabSlots={10,12,14,16};
        for(int i=0;i<metricIds.length;i++) {
            boolean active=i==holder.pageIndex;
            inv.setItem(tabSlots[i],menuItem(active?Material.LIME_DYE:tabIcons[i],
                (active?"§a◆ ":"§7")+tabNames[i],List.of(active?"§aВыбранный рейтинг":"§eНажми для просмотра")));
            holder.stringSlots.put(tabSlots[i],metricIds[i]);
        }
        String metric=metricIds[holder.pageIndex];
        List<String> ids=new ArrayList<>(players.getKeys(false));
        ids.removeIf(id -> {
            try { UUID.fromString(id); return players.getBoolean(id+".leaderboard.hidden",false); }
            catch(IllegalArgumentException ex) { return true; }
        });
        ids.sort((left,right)->Long.compare(leaderboardValue(right,metric),leaderboardValue(left,metric)));
        int[] rowSlots={19,20,21,22,23};
        for(int i=0;i<rowSlots.length;i++) {
            if(i>=ids.size()) break;
            String id=ids.get(i);
            String name=players.getString(id+".name",id.substring(0,8));
            long value=leaderboardValue(id,metric);
            String shown=switch(metric) {
                case "playtime" -> formatPlaytime(value);
                case "money" -> fmt(value)+" TM";
                case "level" -> "Уровень "+value;
                default -> fmt(value)+" блоков";
            };
            Material icon=i==0?Material.GOLDEN_HELMET:i==1?Material.IRON_BLOCK:i==2?Material.COPPER_BLOCK:Material.PLAYER_HEAD;
            inv.setItem(rowSlots[i],menuItem(icon,
                (i==0?"§6♛ #1 ":i==1?"§f#2 ":i==2?"§6#3 ":"§7#"+(i+1)+" ")+name,
                List.of("§7"+shown,i==0?"§6Лидер рейтинга":"§8Место "+(i+1))));
        }
        inv.setItem(31,menuItem(Material.GOLD_INGOT,"§6Твой результат",List.of(
            "§7"+metricLabel(metric)+": §e"+formatLeaderboardValue(leaderboardValue(viewer.getUniqueId().toString(),metric),metric),
            "§7Все показатели хранятся отдельно."
        )));
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
        inv.setItem(53,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        viewer.openInventory(inv);
    }

    private String metricLabel(String metric) {
        return switch(metric) {
            case "blocks" -> "Добыто блоков";
            case "money" -> "Баланс";
            case "level" -> "Уровень";
            default -> "Время в игре";
        };
    }

    private String formatLeaderboardValue(long value,String metric) {
        return switch(metric) {
            case "playtime" -> formatPlaytime(value);
            case "money" -> fmt(value)+" TM";
            case "level" -> String.valueOf(value);
            default -> fmt(value)+" блоков";
        };
    }

    private long leaderboardValue(String id,String metric) {
        if(metric.equals("money")) {
            try { return core.getTMBalance(UUID.fromString(id)); } catch (IllegalArgumentException ex) { return 0L; }
        }
        if(metric.equals("blocks")) return Math.max(0L,players.getLong(id+".stats.blocks-mined",0L));
        if(metric.equals("level")) return Math.max(1L,players.getLong(id+".level",1L));
        long value=Math.max(0L,players.getLong(id+".stats.playtime-ms",0L));
        try {
            UUID uuid=UUID.fromString(id);
            Player online=Bukkit.getPlayer(uuid);
            Long started=sessionStarted.get(uuid);
            if(online!=null && started!=null) value=Math.addExact(value,Math.max(0L,System.currentTimeMillis()-started));
        } catch (Exception ignored) {}
        return value;
    }

    private String formatPlaytime(long millis) {
        long hours=millis/3_600_000L;
        long minutes=(millis/60_000L)%60L;
        return hours+" ч. "+minutes+" мин.";
    }

    private void openHistory(Player p) { openHistory(p,0); }

    private void openHistory(Player p,int requestedPage) {
        MenuHolder holder=new MenuHolder("HISTORY",requestedPage);
        Inventory inv=Bukkit.createInventory(holder,54,"§6TerraMine • История TM");
        fillFrame(inv);
        ConfigurationSection sec=history.getConfigurationSection(uid(p)+".entries");
        List<Integer> ids=new ArrayList<>();
        if (sec!=null) for (String k:sec.getKeys(false)) try { ids.add(Integer.parseInt(k)); } catch (Exception ignored) {}
        ids.sort(Comparator.reverseOrder());
        int pages=Math.max(1,(ids.size()+24)/25);
        holder.pageIndex=Math.max(0,Math.min(requestedPage,pages-1));
        int start=holder.pageIndex*25, end=Math.min(ids.size(),start+25);
        int slot=10;
        for (int i=start;i<end;i++) {
            int id=ids.get(i);
            String path=uid(p)+".entries."+id;
            long time=history.getLong(path+".time",0);
            long amount=history.getLong(path+".amount",0);
            String reason=history.getString(path+".reason","Операция");
            inv.setItem(slot++,menuItem(Material.PAPER,"§e"+reason,List.of(
                "§7Дата: "+DATE.format(Instant.ofEpochMilli(time)),
                "§7Сумма: §e"+fmt(amount)+" TM",
                "§7Баланс после: §e"+fmt(history.getLong(path+".balance",0))+" TM")));
        }
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
        inv.setItem(46,menuItem(Material.PAPER,"§7Страница "+(holder.pageIndex+1)+"/"+pages,List.of("§7Записей: "+ids.size())));
        if (holder.pageIndex>0) inv.setItem(47,menuItem(Material.SPECTRAL_ARROW,"§eПредыдущая страница",List.of()));
        if (holder.pageIndex<pages-1) inv.setItem(52,menuItem(Material.SPECTRAL_ARROW,"§eСледующая страница",List.of()));
        p.openInventory(inv);
    }

    private void openSimple(Player p,String page,String title,String message) {
        open(p,page,title);
        p.getOpenInventory().getTopInventory().setItem(22,menuItem(Material.BOOK,"§eИнформация",List.of("§7"+message)));
        p.getOpenInventory().getTopInventory().setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot=e.getRawSlot();
        if (slot<0 || slot>=e.getView().getTopInventory().getSize()) return;
        switch(holder.page) {
            case "MAIN" -> {
                switch(slot) {
                    case 10 -> openWarehouse(p);
                    case 12 -> openMines(p);
                    case 19 -> openUpgrades(p);
                    case 21 -> openQuests(p);
                    case 28 -> openSimple(p,"REWARDS","§eTerraMine • Награды","Награды будут включены после утверждения таблицы.");
                    case 30 -> openStats(p);
                    case 34 -> openLeaderboard(p);
                    case 37 -> openTools(p);
                    case 39 -> openHistory(p);
                    case 4,13 -> openProfile(p);
                    case 16 -> openSimple(p,"SETTINGS","§7TerraMine • Настройки","Настройки игрока.");
                    case 40 -> p.closeInventory();
                }
            }
            case "WAREHOUSE" -> {
                if (slot==45) openMainMenu(p);
                else if (slot==47 && holder.pageIndex>0) openWarehouse(p,holder.pageIndex-1);
                else if (slot==52) openWarehouse(p,holder.pageIndex+1);
                else if (slot==49) openSellAllConfirm(p);
                else if (slot==51) buyWarehouseLevel(p);
                else if (slot==53) p.closeInventory();
                else if (holder.materialSlots.containsKey(slot)) openSellItem(p,holder.materialSlots.get(slot));
            }
            case "SELL_ITEM" -> {
                if (slot==32) openWarehouse(p);
                else if (slot==30 && holder.materialSlots.containsKey(slot)) sellOne(p,holder.materialSlots.get(slot));
            }
            case "SELL_ALL" -> {
                if (slot==33) openWarehouse(p);
                else if (slot==29) sellAll(p);
            }
            case "UPGRADES" -> {
                if(slot==45) openMainMenu(p);
                else if(slot==53) p.closeInventory();
                else if(slot==46 && holder.pageIndex>0) openUpgrades(p,holder.pageIndex-1);
                else if(slot==52 && holder.pageIndex<1) openUpgrades(p,holder.pageIndex+1);
                else if(slot==47 && upgrade(p,"bur")>0) openBurMenu(p);
                else if(holder.stringSlots.containsKey(slot)) buyUpgrade(p,holder.stringSlots.get(slot));
            }
            case "BUR" -> {
                if (slot==18) openUpgrades(p);
                else if (slot==22) toggleBur(p,"toggle");
                else if (slot==26) p.closeInventory();
                else if (holder.stringSlots.containsKey(slot)) selectBurSize(p,holder.stringSlots.get(slot));
            }
            case "TOOLS" -> {
                if(slot==45) openMainMenu(p);
                else if(slot==53) p.closeInventory();
                else if(slot==33 && holder.stringSlots.containsKey(slot)) buyTool(p,holder.stringSlots.get(slot));
            }
            case "MINES" -> { if (slot==45) openMainMenu(p); else if (slot==53) p.closeInventory(); }
            case "HISTORY" -> {
                if (slot==45) openMainMenu(p);
                else if (slot==47 && holder.pageIndex>0) openHistory(p,holder.pageIndex-1);
                else if (slot==52) openHistory(p,holder.pageIndex+1);
                else if (slot==53) p.closeInventory();
            }
            case "LEADERBOARD" -> {
                if(slot==45) openMainMenu(p);
                else if(slot==53) p.closeInventory();
                else if(holder.stringSlots.containsKey(slot)) {
                    String metric=holder.stringSlots.get(slot);
                    int tab=Arrays.asList("blocks","money","level","playtime").indexOf(metric);
                    if(tab>=0) openLeaderboard(p,tab);
                }
            }
            case "ADMIN_ECONOMY" -> {
                if(slot==45 || slot==53) p.closeInventory();
                else if(holder.stringSlots.containsKey(slot)) handleAdminAction(p,holder.stringSlots.get(slot),e.getClick());
            }
            case "ADMIN_BLOCK_PRICES","ADMIN_MINE_PRICES","ADMIN_WAREHOUSE_PRICES","ADMIN_UPGRADE_PRICES","ADMIN_REQUIREMENTS","ADMIN_TUNING","ADMIN_WEIGHTS","ADMIN_QUESTS" -> {
                if(slot==45) openAdminRoot(p);
                else if(slot==53) p.closeInventory();
                else if(slot==47 && holder.pageIndex>0) openAdminPage(p,holder.page,holder.pageIndex-1,null);
                else if(slot==52) openAdminPage(p,holder.page,holder.pageIndex+1,null);
                else if(holder.stringSlots.containsKey(slot)) handleAdminAction(p,holder.stringSlots.get(slot),e.getClick());
            }
            case "ADMIN_WEIGHT_BLOCKS" -> {
                String mine=holder.stringSlots.get(-1);
                if(slot==45) openAdminList(p,"ADMIN_WEIGHTS","§8Вероятности блоков",0,adminOptions("ADMIN_WEIGHTS",null),null);
                else if(slot==53) p.closeInventory();
                else if(slot==47 && holder.pageIndex>0) openAdminPage(p,holder.page,holder.pageIndex-1,mine);
                else if(slot==52) openAdminPage(p,holder.page,holder.pageIndex+1,mine);
                else if(holder.stringSlots.containsKey(slot)) handleAdminAction(p,holder.stringSlots.get(slot),e.getClick());
            }
            case "QUESTS" -> {
                if(slot==45) openMainMenu(p);
                else if(slot==53) p.closeInventory();
                else if(holder.stringSlots.containsKey(slot)) { claimQuestReward(p,holder.stringSlots.get(slot)); openQuests(p,holder.pageIndex); }
                else if(slot==47 && holder.pageIndex>0) openQuests(p,holder.pageIndex-1);
                else if(slot==52) openQuests(p,holder.pageIndex+1);
            }
            case "PROFILE","STATS","REWARDS","SETTINGS" -> {
                if (slot==45) openMainMenu(p);
                else if (slot==53) p.closeInventory();
            }
        }
    }

    private boolean hasUnlockedNinthMine(Player p) {
        List<MineDef> order=new ArrayList<>(mines.values());
        if(order.size()<9) return false;
        return p.isOp() || players.getBoolean(uid(p)+".passes."+order.get(8).id,false);
    }

    private int burSizeForLevel(int level) {
        return switch(level) {
            case 1 -> 2;
            case 2 -> 3;
            case 3 -> 5;
            default -> 0;
        };
    }

    private int ownedBurSize(Player p) {
        return burSizeForLevel(upgrade(p,"bur"));
    }

    private int selectedBurSize(Player p) {
        int owned=ownedBurSize(p);
        if(owned<=0) return 0;
        int selected=players.getInt(uid(p)+".bur.size",burSizeForLevel(1));
        if(selected==5 && !hasUnlockedNinthMine(p)) selected=3;
        if(selected!=2 && selected!=3 && selected!=5) selected=owned;
        if(selected>owned) selected=owned;
        return selected;
    }

    private void openBurMenu(Player p) {
        int level=upgrade(p,"bur");
        if(level<=0) {
            p.sendMessage("§cСначала купи первый уровень БУРа в /menu → Прокачки.");
            return;
        }
        MenuHolder holder=new MenuHolder("BUR");
        Inventory inv=Bukkit.createInventory(holder,27,"§6TerraMine • Настройка БУРа");
        int selected=selectedBurSize(p);
        int[] slots={10,13,16};
        int[] sizes={2,3,5};
        for(int i=0;i<sizes.length;i++) {
            int size=sizes[i];
            boolean owned=size<=ownedBurSize(p);
            boolean mineNineRequired=size==5;
            boolean available=owned && (!mineNineRequired || hasUnlockedNinthMine(p));
            Material material=available?(selected==size?Material.LIME_STAINED_GLASS_PANE:Material.IRON_BLOCK):Material.BEDROCK;
            String name=available?"§a"+size+"×"+size+(selected==size?" §l✓":""):"§8"+size+"×"+size+" §cНедоступно";
            List<String> lore=new ArrayList<>();
            lore.add(owned?"§7Уровень БУРа: §e"+(i+1):"§cНе куплен уровень "+(i+1));
            if(mineNineRequired && !hasUnlockedNinthMine(p)) lore.add("§cТребуется открыть 9-ю шахту.");
            if(available) lore.add(selected==size?"§aЭтот размер выбран":"§eНажми, чтобы выбрать размер");
            holder.stringSlots.put(slots[i],String.valueOf(size));
            inv.setItem(slots[i],menuItem(material,name,lore));
        }
        boolean enabled=players.getBoolean(uid(p)+".bur.enabled",false);
        inv.setItem(4,menuItem(Material.BARRIER,"§6БУР • "+(enabled?"§aВКЛ":"§cВЫКЛ"),List.of(
            "§7Выбранный размер: §e"+selected+"×"+selected,
            "§7Добыча: только плоскость перед игроком.",
            "§7Только разрешённые блоки этой шахты.",
            "§7Защитная рамка карьера не ломается.",
            "§eНажми слот 22, чтобы переключить БУР.")));
        inv.setItem(22,menuItem(enabled?Material.LIME_DYE:Material.RED_DYE,
            enabled?"§aВыключить БУР":"§aВключить БУР",
            List.of("§7Команда переключения: /bur")));
        inv.setItem(18,menuItem(Material.ARROW,"§eНазад к прокачкам",List.of()));
        inv.setItem(26,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        p.openInventory(inv);
    }

    private void selectBurSize(Player p,String rawSize) {
        int size;
        try { size=Integer.parseInt(rawSize); } catch(NumberFormatException ex) { return; }
        int level=upgrade(p,"bur");
        boolean owned=size==2 && level>=1 || size==3 && level>=2 || size==5 && level>=3;
        if(!owned || (size==5 && !hasUnlockedNinthMine(p))) {
            p.sendMessage("§cЭтот размер БУРа ещё не открыт.");
            return;
        }
        players.set(uid(p)+".bur.size",size);
        save(players,playersFile);
        p.sendMessage("§aВыбран БУР "+size+"×"+size+". Размер сохранён.");
        openBurMenu(p);
    }

    private void toggleBur(Player p,String action) {
        int level=upgrade(p,"bur");
        if(level<=0) {
            p.sendMessage("§cСначала купи первый уровень БУРа в /menu → Прокачки.");
            return;
        }
        boolean current=players.getBoolean(uid(p)+".bur.enabled",false);
        boolean next=switch(action.toLowerCase(Locale.ROOT)) {
            case "on" -> true;
            case "off" -> false;
            default -> !current;
        };
        if(next && selectedBurSize(p)<=0) {
            p.sendMessage("§cВыбери размер БУРа: /bur menu.");
            return;
        }
        players.set(uid(p)+".bur.enabled",next);
        save(players,playersFile);
        p.sendMessage(next?"§aБУР включён. Размер "+selectedBurSize(p)+"×"+selectedBurSize(p)+".":"§eБУР выключен.");
    }

    private boolean protectBurBorder(MineDef mine,Location location) {
        int margin=Math.max(0,cfg.getInt("mining.bur-protected-border",1));
        if(margin==0) return false;
        int x=location.getBlockX(),y=location.getBlockY(),z=location.getBlockZ();
        return x<=mine.minX+margin || x>=mine.maxX-margin
            || y<=mine.minY+margin || y>=mine.maxY-margin
            || z<=mine.minZ+margin || z>=mine.maxZ-margin;
    }

    private long regenerationTicks(MineDef mine) {
        long configured=cfg.getLong("mining.regen-ticks."+mine.id,cfg.getLong("warehouse.regen-ticks",6000L));
        return Math.max(20L,Math.min(1_728_000L,configured));
    }

    private Material weightedReplacement(MineDef mine,Material original) {
        ConfigurationSection section=cfg.getConfigurationSection("mining.block-weights."+mine.id);
        if(section==null || section.getKeys(false).isEmpty()) return original;
        List<Material> candidates=new ArrayList<>(mine.blocks.keySet());
        long[] weights=new long[candidates.size()];
        boolean hasExplicitWeight=false;
        for(int i=0;i<candidates.size();i++) {
            Material material=candidates.get(i);
            boolean explicit=section.contains(material.name());
            if(explicit) hasExplicitWeight=true;
            long weight=explicit?section.getLong(material.name(),0L):1L;
            if(weight<0L || weight>BlockWeightMath.MAX_WEIGHT_PER_BLOCK) weight=0L;
            weights[i]=weight;
        }
        if(!hasExplicitWeight) return original;
        long total=BlockWeightMath.totalWeight(weights);
        if(total<=0L) return original;
        int choice=BlockWeightMath.chooseIndex(weights,ThreadLocalRandom.current().nextLong(total));
        return choice<0?original:candidates.get(choice);
    }

    private void scheduleBlockRegeneration(Location location,MineDef mine,BlockData original) {
        long delay=regenerationTicks(mine);
        Bukkit.getScheduler().runTaskLater(core,()->{
            if(location.getWorld()==null || !location.getBlock().getType().isAir()) return;
            Material replacement=weightedReplacement(mine,original.getMaterial());
            if(replacement==original.getMaterial()) location.getBlock().setBlockData(original,false);
            else location.getBlock().setType(replacement,false);
        },delay);
    }

    private boolean mineBurAdditionalBlock(Player p,MineDef mine,Block block) {
        if(block==null || block.getType().isAir()) return false;
        Location location=block.getLocation();
        MineDef actual=mineAt(location);
        if(actual==null || !actual.id.equals(mine.id) || !mine.inQuarry(location) || protectBurBorder(mine,location)) return false;
        Material type=block.getType();
        if(!mine.blocks.containsKey(type)) return false;

        BlockData restore=block.getBlockData().clone();
        Location loc=location.clone();
        block.setType(Material.AIR,false);
        ItemStack mined=new ItemStack(type,1);
        ResourceDeliveryPlan.Destination destination=deliverMinedStack(p,mined,"bur");
        if(!resourceDelivered(destination)) {
            block.setBlockData(restore,false);
            return false;
        }

        long xpGain=cfg.getLong("xp.blocks."+type.name(),cfg.getLong("xp.mine."+mine.id,0L));
        addXp(p,xpGain,"БУР: добыча "+type.name());
        players.set(uid(p)+".stats.blocks-mined",ProgressionMath.saturatedAdd(players.getLong(uid(p)+".stats.blocks-mined",0L),1L,Long.MAX_VALUE/2));
        players.set(uid(p)+".stats.mine."+mine.id,ProgressionMath.saturatedAdd(players.getLong(uid(p)+".stats.mine."+mine.id,0L),1L,Long.MAX_VALUE/2));
        awardMinerLuck(p,mine,type);
        updateQuestProgress(p,mine,type);
        save(players,playersFile);
        scheduleBlockRegeneration(loc,mine,restore);
        return true;
    }

    private void applyBurToFace(Player p,MineDef mine,Block origin) {
        if(customEnchantLevel(p,"bur")<=0 || !players.getBoolean(uid(p)+".bur.enabled",false)) return;
        int size=selectedBurSize(p);
        if(size<=0) return;
        if(size==5 && !hasUnlockedNinthMine(p)) return;
        org.bukkit.util.Vector direction=p.getLocation().getDirection();
        int forwardX=Math.abs(direction.getX())>=Math.abs(direction.getZ())?(int)Math.signum(direction.getX()):0;
        int forwardZ=forwardX==0?(int)Math.signum(direction.getZ()):0;
        if(forwardX==0 && forwardZ==0) return;
        int sideX=-forwardZ,sideZ=forwardX;
        int failed=0;
        for(BurGeometry.Offset offset:BurGeometry.offsets(size)) {
            int sideOffset=offset.side(),verticalOffset=offset.vertical();
            if(sideOffset==0 && verticalOffset==0) continue;
            Block target=origin.getRelative(sideX*sideOffset,verticalOffset,sideZ*sideOffset);
            if(target.getType().isAir()) continue;
            if(!mineBurAdditionalBlock(p,mine,target)) failed++;
        }
        if(failed>0) p.sendMessage("§eБУР пропустил "+failed+" блок(ов): за пределами списка или защитной зоны, либо нет места для ресурса.");
    }

    private void buyUpgrade(Player p,String key) {
        int idx=Arrays.asList(UPGRADE_KEYS).indexOf(key);
        if (idx<0) return;
        int lv=upgrade(p,key), max=UPGRADE_MAX[idx];
        if (lv>=max) { p.sendMessage("§aУлучшение уже максимального уровня."); return; }
        int next=lv+1;
        if (key.equals("bur") && next==3 && !hasUnlockedNinthMine(p)) {
            p.sendMessage("§eБУР 5×5 откроется после открытия 9-й шахты.");
            return;
        }
        if (key.equals("power") || key.equals("miner_luck")) {
            if (key.equals("miner_luck") && cfg.getDouble("upgrades.miner-luck-chance."+next,0.0)>0) {
                // Configured chance activates the upgrade.
            } else {
                p.sendMessage("§eЭффект этого улучшения ещё не настроен. TM не списаны.");
                return;
            }
        }
        int required=cfg.getInt("requirements.upgrades."+key+"."+next,-1);
        if(required<0) {
            p.sendMessage("§eТребуемый уровень игрока для этого улучшения ещё не утверждён. TM не списаны.");
            return;
        }
        if (level(p)<required) { p.sendMessage("§cНужен уровень игрока "+required+"."); return; }
        String pricePath="prices.upgrades."+key+"."+next; long cost=price(pricePath);
        if(!priceConfigured(pricePath)) { p.sendMessage("§eЦена улучшения «"+UPGRADE_NAMES[idx]+"» не утверждена или отключена. TM не списаны."); return; }
        if (key.equals("efficiency") && (!"stone".equals(players.getString(uid(p)+".current-tool","")) || !holdingTool(p,"stone"))) {
            p.sendMessage("§cЭффективность можно покупать только для текущей кирки шахты Камень. Списание не выполнялось.");
            return;
        }
        Map<String,Object> updates=new LinkedHashMap<>();
        updates.put(uid(p)+".upgrades."+key,next);
        if (!txSucceeded(p,transact(p,"Прокачка "+UPGRADE_NAMES[idx]+" "+next,-cost,updates))) return;
        if (key.equals("speed")) {
            p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED,36000,next-1,true,false,true));
        }
        if (key.equals("efficiency")) applyEfficiency(p,next);
        refreshCustomUpgradeEnchantments(p);
        p.sendMessage("§aУлучшение «"+UPGRADE_NAMES[idx]+"» повышено до уровня "+next+".");
        openUpgrades(p);
    }

    private void applyEfficiency(Player p,int level) {
        ItemStack held=p.getInventory().getItemInMainHand();
        if (!isSpecialTool(held) || !"stone".equals(toolMine(held))) return;
        held.removeEnchantment(Enchantment.DIG_SPEED);
        held.addUnsafeEnchantment(Enchantment.DIG_SPEED,Math.min(7,level));
        p.getInventory().setItemInMainHand(held);
    }

    private long safePriceSum(long first,long second) { try { return Math.addExact(first,second); } catch(ArithmeticException ex) { return Long.MAX_VALUE; } }

    private void buyTool(Player p,String mine) {
        if (mine.equals("depths")) { p.sendMessage("§eИнструмент шахты «Глубины» ещё не утверждён."); return; }
        if (players.getBoolean(uid(p)+".tools."+mine,false)) {
            p.sendMessage("§aЭтот инструмент уже куплен.");
            return;
        }
        int index=mineProgressionOrder().indexOf(mine);
        if(index<0 || mine.equals("depths")) { p.sendMessage("§cЭтот инструмент ещё не утверждён."); return; }
        if(index>0) {
            int requiredLevel=cfg.getInt("requirements.mines."+mine,-1);
            if(requiredLevel<0) { p.sendMessage("§eТребуемый уровень для этого инструмента ещё не утверждён."); return; }
            if(level(p)<requiredLevel) { p.sendMessage("§cДля этого инструмента нужен уровень "+requiredLevel+"."); return; }
            String previous=mineProgressionOrder().get(index-1);
            if(previous.equals("depths")) {
                p.sendMessage("§cСначала должен быть утверждён инструмент шахты «Глубины».");
                return;
            }
            if (!players.getBoolean(uid(p)+".tools."+previous,false)) {
                p.sendMessage("§cСначала нужен финальный инструмент предыдущей шахты.");
                return;
            }
        }
        String toolPath="prices.tools."+mine, passPath="prices.passes."+mine;
        long toolCost=price(toolPath);
        boolean ownsPass=players.getBoolean(uid(p)+".passes."+mine,false);
        long passCost=ownsPass?0:price(passPath);
        if(!priceConfigured(toolPath) || (index>0 && !ownsPass && !priceConfigured(passPath))) {
            p.sendMessage("§eЦена инструмента или пропуска ещё не утверждена. TM не списаны.");
            return;
        }
        ItemStack[] preparedStorage=prepareStorageForToolSwitch(p,mine);
        if(preparedStorage==null) { p.sendMessage("§cНе удалось подготовить инвентарь для нового инструмента. Освободи место и повтори покупку."); return; }
        long total;
        try { total=Math.addExact(toolCost,passCost); } catch (ArithmeticException ex) { p.sendMessage("§cСумма покупки слишком большая."); return; }
        Map<String,Object> updates=new LinkedHashMap<>();
        updates.put(uid(p)+".passes."+mine,true);
        updates.put(uid(p)+".tools."+mine,true);
        updates.put(uid(p)+".current-tool",mine);
        updates.put(uid(p)+".current-tool-efficiency",0);
        updates.put(uid(p)+".upgrades.efficiency",0);
        if (!txSucceeded(p,transact(p,"Покупка инструмента "+mine,-total,updates))) return;
        applyToolSwitch(p,mine,preparedStorage);
        save(players,playersFile);
        p.sendMessage("§aИнструмент обновлён. Старый инструмент текущей шахты убран из инвентаря.");
        openTools(p);
    }

    private void useFinder(Player p,int lv) {
        MineDef mine=mineAt(p.getLocation());
        if (mine==null) { p.sendMessage("§eИскатель работает только в шахте."); return; }
        if(customEnchantLevel(p,"finder")<=0) { p.sendMessage("§cДержи в руке свой активный инструмент с зачарованием «Искатель»."); return; }
        int radius=Math.min(10,2+lv);
        List<String> found=new ArrayList<>();
        scan:
        for (int x=p.getLocation().getBlockX()-radius;x<=p.getLocation().getBlockX()+radius;x++)
            for (int y=Math.max(0,p.getLocation().getBlockY()-radius);y<=p.getLocation().getBlockY()+radius;y++)
                for (int z=p.getLocation().getBlockZ()-radius;z<=p.getLocation().getBlockZ()+radius;z++) {
                    Block b=p.getWorld().getBlockAt(x,y,z);
                    Rarity rarity=mine.blocks.get(b.getType());
                    if (rarity==Rarity.VERY_RARE || rarity==Rarity.LEGENDARY || rarity==Rarity.MYTHIC || rarity==Rarity.SECRET) {
                        found.add(b.getType().name()+" ("+x+", "+y+", "+z+")");
                        if (found.size()>=8) break scan;
                    }
                }
        if (found.isEmpty()) p.sendMessage("§7Не найдено");
        else p.sendMessage("§bИскатель: §f"+String.join("§7; §f",found));
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void onMineBreak(BlockBreakEvent e) {
        Player p=e.getPlayer();
        if (!e.getBlock().getWorld().getName().equalsIgnoreCase(MAP_WORLD)) return;
        if(p.isOp() && mineAt(e.getBlock().getLocation())==null) return;
        if (hasPendingTransaction(p.getUniqueId())) { e.setCancelled(true); p.sendMessage("§eЗавершается восстановление операции TM. Перезайди на сервер."); return; }
        if (!core.isAuthenticated(p)) { e.setCancelled(true); return; }
        MineDef mine=mineAt(e.getBlock().getLocation());
        if (mine==null || !mine.inQuarry(e.getBlock().getLocation())) return;
        Rarity rarity=mine.blocks.get(e.getBlock().getType());
        if (rarity==null) { e.setCancelled(true); return; }
        if (!mineUnlocked(p,mine.id)) {
            e.setCancelled(true); p.sendMessage("§cШахта закрыта. Нужен пропуск и инструмент предыдущей шахты."); return;
        }
        if (!holdingTool(p,mine.id)) {
            e.setCancelled(true); p.sendMessage("§cДля шахты «"+mine.name+"» нужен персональный инструмент TerraMine."); return;
        }
        Material type=e.getBlock().getType();
        Block block=e.getBlock();
        BlockData restore=block.getBlockData().clone();
        Location loc=block.getLocation().clone();
        e.setCancelled(true);
        block.setType(Material.AIR,false);

        ItemStack mined=new ItemStack(type,1);
        ResourceDeliveryPlan.Destination destination=deliverMinedStack(p,mined,"mine-break");
        if(!resourceDelivered(destination)) {
            block.setBlockData(restore,false);
            p.sendMessage("§cРесурс не сохранён. Блок восстановлен: склад и инвентарь заполнены, либо операция ожидает восстановления.");
            return;
        }
        long xpGain=cfg.getLong("xp.blocks."+type.name(),cfg.getLong("xp.mine."+mine.id,0L));
        addXp(p,xpGain,"Добыча "+type.name());
        String playerPath=uid(p);
        players.set(playerPath+".stats.blocks-mined",ProgressionMath.saturatedAdd(players.getLong(playerPath+".stats.blocks-mined",0L),1L,Long.MAX_VALUE/2));
        players.set(playerPath+".stats.mine."+mine.id,ProgressionMath.saturatedAdd(players.getLong(playerPath+".stats.mine."+mine.id,0L),1L,Long.MAX_VALUE/2));
        awardMinerLuck(p,mine,type);
        updateQuestProgress(p,mine,type);
        save(players,playersFile);
        scheduleBlockRegeneration(loc,mine,restore);
        applyBurToFace(p,mine,block);
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void onMinePlace(BlockPlaceEvent e) {
        if (!e.getBlock().getWorld().getName().equalsIgnoreCase(MAP_WORLD) || e.getPlayer().isOp()) return;
        if (mineAt(e.getBlock().getLocation())!=null) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cВ шахтах разрешена только добыча. Строительство отключено.");
        }
    }

    private boolean isProtectedItem(ItemStack stack) {
        return stack!=null && !stack.getType().isAir()
            && (isSpecialTool(stack) || isAllowedResource(stack.getType()) || fishingMaterials.contains(stack.getType()));
    }

    private void saveDeathProtectedItems(Player p,List<ItemStack> protectedItems) {
        if (protectedItems.isEmpty()) return;
        String path=uid(p)+".death-protected-items";
        List<ItemStack> pending=new ArrayList<>();
        List<?> existing=players.getList(path);
        if (existing!=null) {
            for (Object value:existing) if (value instanceof ItemStack stack && !stack.getType().isAir())
                pending.add(stack.clone());
        }
        for (ItemStack item:protectedItems) if (item!=null && !item.getType().isAir()) pending.add(item.clone());
        players.set(path,pending);
        save(players,playersFile);
    }

    private void restoreDeathProtectedItems(Player p) {
        String path=uid(p)+".death-protected-items";
        List<?> pending=players.getList(path);
        if (pending==null || pending.isEmpty()) return;
        List<ItemStack> remaining=new ArrayList<>();
        for (Object value:pending) {
            if (!(value instanceof ItemStack stack) || stack.getType().isAir()) continue;
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(stack.clone());
            remaining.addAll(overflow.values());
        }
        if (remaining.isEmpty()) {
            players.set(path,null);
            p.sendMessage("§aЗащищённые инструменты и ресурсы восстановлены после смерти.");
        } else {
            players.set(path,remaining);
            p.sendMessage("§eОсвободи слоты: оставшиеся защищённые предметы будут выданы при следующем входе.");
        }
        save(players,playersFile);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p=e.getEntity();
        if (e.getKeepInventory()) return;
        List<ItemStack> protectedItems=new ArrayList<>();
        Iterator<ItemStack> iterator=e.getDrops().iterator();
        while (iterator.hasNext()) {
            ItemStack item=iterator.next();
            if (isProtectedItem(item)) {
                protectedItems.add(item.clone());
                iterator.remove();
            }
        }
        saveDeathProtectedItems(p,protectedItems);
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) {
        Bukkit.getScheduler().runTask(core,()->restoreDeathProtectedItems(e.getPlayer()));
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onPendingAhClaimUse(PlayerInteractEvent e) {
        ItemStack stack=e.getItem();
        if(!core.isPendingAhClaimItem(stack)) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage("§eПокупка /ah ещё завершается. Предмет пока нельзя использовать.");
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        Player p=e.getPlayer();
        ItemStack stack=e.getItemDrop().getItemStack();
        if(core.isPendingAhClaimItem(stack)) {
            e.setCancelled(true);
            p.sendMessage("§eПокупка /ah ещё завершается. Подожди сохранения предмета.");
            return;
        }
        if (isSpecialTool(stack)) {
            e.setCancelled(true);
            p.sendMessage("§cНевозможно выбросить/передать данный предмет.");
            return;
        }
        if (p.isOp()) return;
        if (isAllowedResource(stack.getType()) || fishingMaterials.contains(stack.getType())) {
            e.setCancelled(true);
            p.sendMessage("§cНевозможно выбросить/передать данный предмет.");
        }
    }

    private boolean fitsInPlayerInventory(Player player,ItemStack stack) {
        ItemStack[] contents=player.getInventory().getStorageContents();
        for(int i=0;i<contents.length;i++) if(contents[i]!=null) contents[i]=contents[i].clone();
        Inventory simulation=Bukkit.createInventory(null,contents.length);
        simulation.setContents(contents);
        return simulation.addItem(stack.clone()).isEmpty();
    }

    private boolean isAuctionableRareResource(Material material) {
        if(fishingMaterials.contains(material)) return false;
        for(MineDef mine:mines.values()) {
            Rarity rarity=mine.blocks.get(material);
            if(rarity!=null) return rarity.ordinal()>=Rarity.VERY_RARE.ordinal();
        }
        return false;
    }

    /**
     * Single delivery path for direct mining, BUR and bonus blocks from Miner Luck.
     * A failed warehouse write is terminal: never fall through to a second store,
     * because doing so could duplicate a block after an ambiguous disk commit.
     */
    private ResourceDeliveryPlan.Destination deliverMinedStack(Player player,ItemStack stack,String source) {
        if(player==null || !player.isOnline() || stack==null || stack.getType().isAir()
            || stack.getAmount()<=0 || hasPendingTransaction(player.getUniqueId())) {
            return ResourceDeliveryPlan.Destination.REJECT;
        }
        Material type=stack.getType();
        if(!isAllowedResource(type)) return ResourceDeliveryPlan.Destination.REJECT;
        boolean warehouseFits=hasWarehouseSpace(player,type,stack.getAmount());
        boolean inventoryFits=fitsInPlayerInventory(player,stack);
        boolean rareAuctionable=isAuctionableRareResource(type);
        long unitPrice=rareAuctionable?salePrice(type):0L;
        ResourceDeliveryPlan.Destination destination=ResourceDeliveryPlan.choose(
            warehouseFits,inventoryFits,rareAuctionable,unitPrice);
        switch(destination) {
            case WAREHOUSE -> {
                return addWarehouse(player,type,stack.getAmount())
                    ? ResourceDeliveryPlan.Destination.WAREHOUSE
                    : ResourceDeliveryPlan.Destination.REJECT;
            }
            case INVENTORY -> {
                ItemStack[] before=player.getInventory().getStorageContents();
                for(int i=0;i<before.length;i++) if(before[i]!=null) before[i]=before[i].clone();
                Map<Integer,ItemStack> overflow=player.getInventory().addItem(stack.clone());
                if(overflow.isEmpty()) {
                    player.saveData();
                    return ResourceDeliveryPlan.Destination.INVENTORY;
                }
                player.getInventory().setStorageContents(before);
                player.saveData();
                return ResourceDeliveryPlan.Destination.REJECT;
            }
            case PRIVATE_AH -> {
                return core.addOverflowStackToAh(player,stack.clone(),unitPrice,source)
                    ? ResourceDeliveryPlan.Destination.PRIVATE_AH
                    : ResourceDeliveryPlan.Destination.REJECT;
            }
            default -> { return ResourceDeliveryPlan.Destination.REJECT; }
        }
    }

    private boolean resourceDelivered(ResourceDeliveryPlan.Destination destination) {
        return destination==ResourceDeliveryPlan.Destination.WAREHOUSE
            || destination==ResourceDeliveryPlan.Destination.INVENTORY
            || destination==ResourceDeliveryPlan.Destination.PRIVATE_AH;
    }

    private void awardMinerLuck(Player player,MineDef mine,Material material) {
        int level=customEnchantLevel(player,"miner_luck");
        if(level<=0) return;
        double chance=cfg.getDouble("upgrades.miner-luck-chance."+level,0.0);
        if(chance<=0.0 || ThreadLocalRandom.current().nextDouble()>=chance) return;
        ResourceDeliveryPlan.Destination destination=deliverMinedStack(player,new ItemStack(material,1),"miner-luck");
        if(!resourceDelivered(destination)) {
            player.sendMessage("§eУдача шахтёра сработала, но бонусный блок не поместился в склад/инвентарь и не был выдан.");
            return;
        }
        long xpGain=cfg.getLong("xp.blocks."+material.name(),cfg.getLong("xp.mine."+mine.id,0L));
        addXp(player,xpGain,"Удача шахтёра: "+material.name());
        String id=uid(player);
        players.set(id+".stats.blocks-mined",ProgressionMath.saturatedAdd(players.getLong(id+".stats.blocks-mined",0L),1L,Long.MAX_VALUE/2));
        players.set(id+".stats.mine."+mine.id,ProgressionMath.saturatedAdd(players.getLong(id+".stats.mine."+mine.id,0L),1L,Long.MAX_VALUE/2));
        save(players,playersFile);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onEntityPickup(EntityPickupItemEvent e) {
        if(e.isCancelled() || !(e.getEntity() instanceof Player p)) return;
        ItemStack stack=e.getItem().getItemStack();
        if(isSpecialTool(stack)) { e.setCancelled(true); return; }
        if(!(isAllowedResource(stack.getType()) || fishingMaterials.contains(stack.getType()))) return;
        if(hasPendingTransaction(p.getUniqueId())) { e.setCancelled(true); return; }
        if(hasWarehousePickupReceipt(e.getItem().getUniqueId())) {
            e.setCancelled(true);
            e.getItem().remove();
            return;
        }

        boolean warehouseFits=hasWarehouseSpace(p,stack.getType(),stack.getAmount());
        boolean inventoryFits=fitsInPlayerInventory(p,stack);
        boolean rareAuctionable=isAuctionableRareResource(stack.getType());
        long basePrice=rareAuctionable?salePrice(stack.getType()):0L;
        ResourceDeliveryPlan.Destination destination=ResourceDeliveryPlan.choose(
            warehouseFits,inventoryFits,rareAuctionable,basePrice);
        switch(destination) {
            case WAREHOUSE -> {
                e.setCancelled(true);
                if(addWarehouseEntityOnce(p,e.getItem())) {
                    e.getItem().remove();
                    p.sendMessage("§aПредмет автоматически отправлен на склад.");
                } else {
                    p.sendMessage("§cНе удалось сохранить предмет на склад. Он оставлен на земле; повторный подбор безопасен.");
                }
            }
            case INVENTORY -> {
                // Let Bukkit complete the ordinary pickup. It owns the native inventory/entity transition.
            }
            case PRIVATE_AH -> {
                e.setCancelled(true);
                if(core.addOverflowToAh(p,e.getItem(),basePrice)) {
                    p.sendMessage("§eСклад и инвентарь заполнены. Очень редкий ресурс отправлен в личный /ah.");
                } else {
                    e.setCancelled(false);
                    p.sendMessage("§cНе удалось сохранить лот /ah. Предмет оставлен на земле.");
                }
            }
            case REJECT -> {
                // Common/ordinary items are never converted into free AH lots.
                // With a full inventory Bukkit simply leaves the source entity on the ground.
            }
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack current=e.getCurrentItem(), cursor=e.getCursor();
        if(core.isPendingAhClaimItem(current) || core.isPendingAhClaimItem(cursor)) {
            e.setCancelled(true);
            p.sendMessage("§eПокупка /ah ещё завершается. Предмет пока нельзя перемещать.");
            return;
        }
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) return;
        boolean specialTool=isSpecialTool(current)||isSpecialTool(cursor);
        if (p.isOp() && !specialTool) return;
        boolean protectedItem=specialTool
            || (current!=null && (isAllowedResource(current.getType())||fishingMaterials.contains(current.getType())))
            || (cursor!=null && (isAllowedResource(cursor.getType())||fishingMaterials.contains(cursor.getType())));
        if (!protectedItem) return;
        Inventory clicked=e.getClickedInventory();
        if (clicked!=p.getInventory() || e.getAction()==InventoryAction.MOVE_TO_OTHER_INVENTORY
            || e.getClick()==ClickType.NUMBER_KEY || e.getClick()==ClickType.SWAP_OFFHAND) {
            e.setCancelled(true);
            p.sendMessage(specialTool?"§cНевозможно выбросить/передать данный предмет.":"§cПередача ресурсов и инструментов запрещена.");
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack cursor=e.getOldCursor();
        if(core.isPendingAhClaimItem(cursor)) {
            e.setCancelled(true);
            p.sendMessage("§eПокупка /ah ещё завершается. Предмет пока нельзя перемещать.");
            return;
        }
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) return;
        if (p.isOp() && !isSpecialTool(cursor)) return;
        if (isSpecialTool(cursor) || isAllowedResource(cursor.getType()) || fishingMaterials.contains(cursor.getType())) {
            for (int raw:e.getRawSlots()) if (raw<e.getView().getTopInventory().getSize()) {
                e.setCancelled(true);
                if (isSpecialTool(cursor)) p.sendMessage("§cНевозможно выбросить/передать данный предмет.");
                return;
            }
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onInventoryMove(InventoryMoveItemEvent e) {
        ItemStack item=e.getItem();
        if(core.isPendingAhClaimItem(item)) { e.setCancelled(true); return; }
        boolean specialTool=isSpecialTool(item);
        if (!(specialTool || isAllowedResource(item.getType()) || fishingMaterials.contains(item.getType()))) return;
        if (!specialTool && e.getSource().getHolder() instanceof Player source && source.isOp()) return;
        if (!specialTool && e.getDestination().getHolder() instanceof Player destination && destination.isOp()) return;
        e.setCancelled(true);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onCraft(CraftItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && !p.isOp()) {
            e.setCancelled(true);
            p.sendMessage("§cКрафт полностью отключён на TerraMine.");
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        if (e.getView().getPlayer() instanceof Player p && !p.isOp()) e.getInventory().setResult(new ItemStack(Material.AIR));
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onSmith(SmithItemEvent e) {
        if (e.getWhoClicked() instanceof Player p && !p.isOp()) {
            e.setCancelled(true);
            p.sendMessage("§cКрафт и улучшение предметов через верстаки отключены.");
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onCraftingStation(PlayerInteractEvent e) {
        if (e.getPlayer().isOp() || e.getClickedBlock()==null) return;
        Material m=e.getClickedBlock().getType();
        if (Set.of(Material.CRAFTING_TABLE,Material.FURNACE,Material.BLAST_FURNACE,Material.SMOKER,
            Material.SMITHING_TABLE,Material.STONECUTTER,Material.ANVIL,Material.CHIPPED_ANVIL,
            Material.DAMAGED_ANVIL,Material.CARTOGRAPHY_TABLE,Material.FLETCHING_TABLE,
            Material.LOOM,Material.GRINDSTONE).contains(m)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cРабочие станции отключены. Все действия выполняются через /menu.");
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void onExpChange(PlayerExpChangeEvent e) {
        if (!e.getPlayer().isOp()) e.setAmount(0);
    }

    public boolean handleLeaderboardCommand(org.bukkit.command.CommandSender sender,String[] args) {
        if(!sender.hasPermission("terramine.admin")) {
            sender.sendMessage("§cНедостаточно прав.");
            return true;
        }
        if(args.length==2 && args[0].equalsIgnoreCase("restore")) {
            String id=findPlayerIdByName(args[1]);
            if(id==null) { sender.sendMessage("§cИгрок не найден: "+args[1]); return true; }
            players.set(id+".leaderboard.hidden",null);
            try {
                saveAtomic(players,playersFile);
                sender.sendMessage("§a"+args[1]+" снова отображается в таблицах лидеров.");
            } catch(IOException ex) {
                players=YamlConfiguration.loadConfiguration(playersFile);
                sender.sendMessage("§cНе удалось сохранить изменение таблицы лидеров.");
                core.getLogger().severe("Leaderboard restore failed for "+id+": "+ex.getMessage());
            }
            return true;
        }
        if(args.length==2 && args[0].equalsIgnoreCase("reset")) {
            String id=findPlayerIdByName(args[1]);
            if(id==null) { sender.sendMessage("§cИгрок не найден: "+args[1]); return true; }
            players.set(id+".leaderboard.hidden",true);
            try {
                saveAtomic(players,playersFile);
                sender.sendMessage("§a"+args[1]+" скрыт из всех таблиц. Баланс и статистика не изменены.");
            } catch(IOException ex) {
                players=YamlConfiguration.loadConfiguration(playersFile);
                sender.sendMessage("§cНе удалось сохранить изменение таблицы лидеров.");
                core.getLogger().severe("Leaderboard hide failed for "+id+": "+ex.getMessage());
            }
            return true;
        }
        if(args.length!=3 || !args[0].equalsIgnoreCase("reset")) {
            sender.sendMessage("§eИспользование: /leaderboard reset <ник> <blocks|coins|level|playtime|all>");
            sender.sendMessage("§7Скрыть профиль: /leaderboard reset <ник>. Вернуть: /leaderboard restore <ник>.");
            return true;
        }
        String id=findPlayerIdByName(args[1]);
        if(id==null) { sender.sendMessage("§cИгрок не найден: "+args[1]); return true; }
        String type=args[2].toLowerCase(Locale.ROOT);
        UUID uuid=UUID.fromString(id);
        Player online=Bukkit.getPlayer(uuid);
        boolean changed=false;
        try {
        switch(type) {
            case "blocks","block","блоки" -> {
                players.set(id+".stats.blocks-mined",0L);
                changed=true;
            }
            case "coins","money","монеты" -> {
                core.setTMBalance(uuid,0L);
                changed=true;
            }
            case "level","уровень" -> {
                players.set(id+".level",1);
                players.set(id+".xp",0L);
                if(online!=null) { online.setLevel(1); online.setExp(0.0f); }
                changed=true;
            }
            case "playtime","time","время" -> {
                players.set(id+".stats.playtime-ms",0L);
                if(online!=null) sessionStarted.put(uuid,System.currentTimeMillis());
                changed=true;
            }
            case "all","всё","все" -> {
                players.set(id+".stats.blocks-mined",0L);
                players.set(id+".stats.playtime-ms",0L);
                players.set(id+".level",1);
                players.set(id+".xp",0L);
                core.setTMBalance(uuid,0L);
                if(online!=null) {
                    online.setLevel(1);
                    online.setExp(0.0f);
                    sessionStarted.put(uuid,System.currentTimeMillis());
                }
                changed=true;
            }
            default -> sender.sendMessage("§eТип: blocks, coins, level, playtime или all.");
        }
        } catch(IOException ex) {
            players=YamlConfiguration.loadConfiguration(playersFile);
            sender.sendMessage("§cНе удалось сохранить сброс рейтинга. Проверь консоль.");
            core.getLogger().severe("Leaderboard metric reset failed for "+id+": "+ex.getMessage());
            return true;
        }
        if(changed) {
            try {
                saveAtomic(players,playersFile);
                sender.sendMessage("§aРейтинг «"+type+"» игрока "+args[1]+" сброшен.");
                if(online!=null) online.sendMessage("§eАдминистрация сбросила твой показатель таблицы лидеров: "+type+".");
            } catch(IOException ex) {
                players=YamlConfiguration.loadConfiguration(playersFile);
                sender.sendMessage("§cНе удалось сохранить сброс рейтинга. Проверь консоль.");
                core.getLogger().severe("Leaderboard metric reset failed for "+id+": "+ex.getMessage());
            }
        }
        return true;
    }

    private String findPlayerIdByName(String name) {
        for(String id:players.getKeys(false)) {
            try {
                UUID.fromString(id);
                if(players.getString(id+".name","").equalsIgnoreCase(name)) return id;
            } catch(IllegalArgumentException ignored) {}
        }
        return null;
    }


    private void openAdminRoot(Player p) {
        openAdminList(p,"ADMIN_ECONOMY","§6Админка • Экономика TM",0,adminOptions("ADMIN_ECONOMY",null),null);
    }

    public void openEconomyAdminPanel(Player p) {
        if(p==null || !p.isOnline() || !p.isOp() || !p.hasPermission("terramine.admin")) {
            if(p!=null) p.sendMessage("§cПанель доступна только OP с terramine.admin.");
            return;
        }
        openAdminRoot(p);
    }
    public void openBlockWeightsAdminPanel(Player p) {
        if(p==null || !p.isOnline() || !p.isOp() || !p.hasPermission("terramine.admin")) return;
        openAdminList(p,"ADMIN_WEIGHTS","§8Вероятности блоков",0,adminOptions("ADMIN_WEIGHTS",null),null);
    }
    private AdminOption adminOption(Material icon,String title,List<String> lore,String action) {
        return new AdminOption(icon,title,lore,action);
    }
    private AdminOption adminPriceOption(Material icon,String title,String path,String set,boolean freeAllowed) {
        String disable=set.replaceFirst("^set ","disable ");
        String free=freeAllowed?set.replaceFirst("^set ","free "):"";
        return adminOption(icon,title,List.of("§7Сейчас: "+priceLabel(path),"§eЛКМ — задать цену","§cПКМ — отключить",
            freeAllowed?"§aСредняя кнопка — сделать бесплатным (творческий режим)":"§8Бесплатная продажа запрещена"),
            "PRICE|"+set+"|"+disable+"|"+free);
    }
    private List<AdminOption> adminOptions(String page,String mine) {
        List<AdminOption> out=new ArrayList<>();
        switch(page) {
            case "ADMIN_ECONOMY" -> {
                out.add(adminOption(Material.EMERALD,"§aЦены добываемых блоков",List.of("§7Цена продажи каждого разрешённого блока"),"OPEN|BLOCK_PRICES"));
                out.add(adminOption(Material.IRON_PICKAXE,"§bИнструменты и проходки",List.of("§7Цены инструментов и пропусков шахт"),"OPEN|MINE_PRICES"));
                out.add(adminOption(Material.CHEST,"§6Расширение склада",List.of("§7Цены уровней 2–10"),"OPEN|WAREHOUSE_PRICES"));
                out.add(adminOption(Material.ENCHANTED_BOOK,"§dУлучшения",List.of("§7Цена каждого уровня"),"OPEN|UPGRADE_PRICES"));
                out.add(adminOption(Material.EXPERIENCE_BOTTLE,"§eТребования уровней",List.of("§7Требования для шахт и улучшений"),"OPEN|REQUIREMENTS"));
                out.add(adminOption(Material.REDSTONE,"§cШансы и таймеры",List.of("§7Удача, личный /ah, регенерация"),"OPEN|TUNING"));
                out.add(adminOption(Material.COBBLESTONE,"§8Вероятности блоков",List.of("§7Вес регенерации по шахтам"),"OPEN|WEIGHTS"));
                out.add(adminOption(Material.WRITABLE_BOOK,"§bКвесты",List.of("§7Создать, изменить, отключить"),"OPEN|QUESTS"));
            }
            case "ADMIN_BLOCK_PRICES" -> resourceMaterials.stream().filter(this::isAllowedResource).sorted(Comparator.comparing(Enum::name))
                .forEach(m->out.add(adminPriceOption(m,pretty(m),"prices.blocks."+m.name(),"set block "+m.name(),false)));
            case "ADMIN_MINE_PRICES" -> {
                Map<String,Material> icons=Map.of("earth",Material.WOODEN_SHOVEL,"stone",Material.IRON_PICKAXE,
                    "logging",Material.IRON_AXE,"wool",Material.SHEARS,"hoe",Material.IRON_HOE,"fishing",Material.FISHING_ROD);
                for(String id:approvedToolMines()) {
                    String name=mines.get(id).name;
                    out.add(adminPriceOption(icons.getOrDefault(id,Material.CHEST),name+" • инструмент","prices.tools."+id,"set tool "+id,true));
                    out.add(adminPriceOption(Material.TRIPWIRE_HOOK,name+" • проходка","prices.passes."+id,"set pass "+id,true));
                }
            }
            case "ADMIN_WAREHOUSE_PRICES" -> {
                for(int lv=2;lv<=10;lv++) out.add(adminPriceOption(Material.CHEST,"Склад • уровень "+lv,"prices.warehouse."+lv,"set warehouse "+lv,true));
            }
            case "ADMIN_UPGRADE_PRICES" -> {
                for(int i=0;i<UPGRADE_KEYS.length;i++) for(int lv=1;lv<=UPGRADE_MAX[i];lv++) {
                    String key=UPGRADE_KEYS[i];
                    out.add(adminPriceOption(Material.ENCHANTED_BOOK,UPGRADE_NAMES[i]+" • уровень "+lv,
                        "prices.upgrades."+key+"."+lv,"set upgrade "+key+" "+lv,true));
                }
            }
            case "ADMIN_REQUIREMENTS" -> {
                for(String id:approvedToolMines()) {
                    int value=cfg.getInt("requirements.mines."+id,-1);
                    out.add(adminOption(Material.EXPERIENCE_BOTTLE,"Шахта "+mines.get(id).name,
                        List.of("§7Уровень: "+(value<0?"§cне утверждён":"§e"+value),"§eЛКМ — изменить"),
                        "INPUT|level mine "+id+"|Введи уровень игрока от 0 до 10000."));
                }
                for(int i=0;i<UPGRADE_KEYS.length;i++) for(int lv=1;lv<=UPGRADE_MAX[i];lv++) {
                    String key=UPGRADE_KEYS[i],path="requirements.upgrades."+key+"."+lv; int value=cfg.getInt(path,-1);
                    out.add(adminOption(Material.PAPER,UPGRADE_NAMES[i]+" • уровень "+lv,
                        List.of("§7Уровень игрока: "+(value<0?"§cне утверждён":"§e"+value),"§eЛКМ — изменить"),
                        "INPUT|level upgrade "+key+" "+lv+"|Введи уровень игрока от 0 до 10000."));
                }
            }
            case "ADMIN_TUNING" -> {
                out.add(adminOption(Material.ANVIL,"Формула личного /ah",List.of(
                    "§7Множитель: §e"+String.format(Locale.US,"%.2f",core.getAhBaseMultiplier())+"×",
                    "§7Надбавка: §e"+String.format(Locale.US,"%.2f",core.getAhBulkPremiumPercent())+"%",
                    "§eЛКМ — изменить оба значения"),
                    "INPUT|ah formula|Введи: <множитель> <надбавка-%>. Например: 2.0 1.0"));
                for(int lv=1;lv<=5;lv++) {
                    double chance=cfg.getDouble("upgrades.miner-luck-chance."+lv,-1.0);
                    out.add(adminOption(Material.GOLDEN_APPLE,"Удача шахтёра • уровень "+lv,
                        List.of("§7Шанс: "+(chance<0?"§cне утверждён":"§e"+String.format(Locale.US,"%.2f",chance*100.0)+"%"),
                            "§eЛКМ — изменить шанс 0–100%"),
                        "INPUT|luck "+lv+"|Введи шанс в процентах от 0 до 100."));
                }
                out.add(adminOption(Material.CLOCK,"Общий таймер регенерации",
                    List.of("§7Сейчас: §e"+Math.max(1,cfg.getLong("warehouse.regen-ticks",6000L)/20L)+" сек.","§eЛКМ — изменить"),
                    "INPUT|regen default|Введи секунды от 1 до 86400."));
                for(String id:mines.keySet()) {
                    long ticks=cfg.getLong("mining.regen-ticks."+id,cfg.getLong("warehouse.regen-ticks",6000L));
                    out.add(adminOption(Material.CLOCK,"Регенерация • "+mines.get(id).name,
                        List.of("§7Сейчас: §e"+Math.max(1,ticks/20L)+" сек.",
                            cfg.contains("mining.regen-ticks."+id)?"§aИндивидуальный таймер":"§7Общий таймер",
                            "§eЛКМ изменить • ПКМ общий"),
                        "REGEN|"+id));
                }
            }
            case "ADMIN_WEIGHTS" -> {
                for(MineDef def:mines.values()) if(!def.blocks.isEmpty()) {
                    ConfigurationSection sec=cfg.getConfigurationSection("mining.block-weights."+def.id);
                    out.add(adminOption(Material.COBBLESTONE,def.name,
                        List.of("§7Блоков: §e"+def.blocks.size(),sec==null?"§7Весовая замена выключена":"§aВеса уже настроены",
                            "§eОткрыть список блоков"),"WEIGHT_MINE|"+def.id));
                }
            }
            case "ADMIN_WEIGHT_BLOCKS" -> {
                MineDef def=mines.get(mine);
                if(def!=null) {
                    ConfigurationSection sec=cfg.getConfigurationSection("mining.block-weights."+mine);
                    for(Map.Entry<Material,Rarity> entry:def.blocks.entrySet()) {
                        Material m=entry.getKey();
                        String current=sec==null||sec.getKeys(false).isEmpty()?"§7исходный блок":
                            (sec.contains(m.name())?"§eвес "+sec.getLong(m.name(),0L):"§eвес 1 по умолчанию");
                        out.add(adminOption(m,pretty(m),List.of("§7Редкость: §f"+entry.getValue().name(),
                            "§7Сейчас: "+current,"§eЛКМ изменить • ПКМ вес 0 • средняя кнопка вес 1"),
                            "WEIGHT|"+mine+" "+m.name()));
                    }
                }
            }
            case "ADMIN_QUESTS" -> {
                out.add(adminOption(Material.WRITABLE_BOOK,"Создать задание",
                    List.of("§7Ежедневное или еженедельное","§eЛКМ — задать параметры"),
                    "INPUT|quest set|Введи: <id> <daily|weekly> <mine> <material|*> <target> <xp>."));
                ConfigurationSection sec=cfg.getConfigurationSection("quests");
                if(sec!=null) {
                    List<String> ids=new ArrayList<>(sec.getKeys(false)); ids.sort(String.CASE_INSENSITIVE_ORDER);
                    for(String id:ids) {
                        String base="quests."+id; boolean enabled=cfg.getBoolean(base+".enabled",false);
                        out.add(adminOption(enabled?Material.ENCHANTED_BOOK:Material.BOOK,cfg.getString(base+".name",id),
                            List.of("§7Статус: "+(enabled?"§aактивно":"§cвыключено"),
                                "§7Шахта: §f"+cfg.getString(base+".mine","?")+" • "+cfg.getString(base+".material","*"),
                                "§7Цель: §e"+cfg.getLong(base+".target",0L)+" • "+cfg.getLong(base+".xp-reward",0L)+" EXP",
                                "§eЛКМ изменить • ПКМ отключить"),"QUEST|"+id));
                    }
                }
            }
        }
        return out;
    }

    private void openAdminList(Player p,String page,String title,int requested,List<AdminOption> opts,String mineContext) {
        MenuHolder holder=new MenuHolder(page,Math.max(0,requested));
        if(mineContext!=null) holder.stringSlots.put(-1,mineContext);
        Inventory inv=Bukkit.createInventory(holder,54,title); fillFrame(inv);
        inv.setItem(4,menuItem(Material.GOLD_INGOT,"§6§lРЕДАКТОР TERRAMINE",List.of(
            "§7ЛКМ — ввести значение в чат.","§7ПКМ — отключить цену/вес 0.",
            "§7Средняя кнопка — бесплатно или вес 1 (в творческом режиме)."
        )));
        int pages=Math.max(1,(opts.size()+ADMIN_SLOTS.length-1)/ADMIN_SLOTS.length);
        holder.pageIndex=Math.min(holder.pageIndex,pages-1);
        int start=holder.pageIndex*ADMIN_SLOTS.length,end=Math.min(opts.size(),start+ADMIN_SLOTS.length);
        for(int i=start;i<end;i++) {
            AdminOption o=opts.get(i); int slot=ADMIN_SLOTS[i-start];
            inv.setItem(slot,menuItem(o.icon,o.title,o.lore)); holder.stringSlots.put(slot,o.action);
        }
        inv.setItem(45,menuItem(Material.ARROW,page.equals("ADMIN_ECONOMY")?"§cЗакрыть":"§eНазад",List.of()));
        if(holder.pageIndex>0) inv.setItem(47,menuItem(Material.SPECTRAL_ARROW,"§eПредыдущая страница",List.of()));
        inv.setItem(49,menuItem(Material.PAPER,"§7Страница "+(holder.pageIndex+1)+"/"+pages,List.of("§7Элементов: "+opts.size())));
        if(holder.pageIndex<pages-1) inv.setItem(52,menuItem(Material.SPECTRAL_ARROW,"§eСледующая страница",List.of()));
        inv.setItem(53,menuItem(Material.BARRIER,"§cЗакрыть",List.of())); p.openInventory(inv);
    }

    private void handleAdminAction(Player p,String action,ClickType click) {
        String[] parts=action.split("\\|",4); String kind=parts[0];
        if(kind.equals("OPEN") && parts.length==2) {
            String page="ADMIN_"+parts[1];
            String title=switch(parts[1]) {
                case "BLOCK_PRICES" -> "§aЦены добываемых блоков";
                case "MINE_PRICES" -> "§bИнструменты и проходки";
                case "WAREHOUSE_PRICES" -> "§6Склад";
                case "UPGRADE_PRICES" -> "§dУлучшения";
                case "REQUIREMENTS" -> "§eТребования уровней";
                case "TUNING" -> "§cШансы и таймеры";
                case "WEIGHTS" -> "§8Вероятности блоков";
                case "QUESTS" -> "§bКвесты";
                default -> "§6Админка";
            };
            openAdminList(p,page,title,0,adminOptions(page,null),null); return;
        }
        if(kind.equals("PRICE") && parts.length>=3) {
            if(click.isRightClick()) { p.performCommand("tmeconomy "+parts[2]); openAdminRoot(p); }
            else if(click==ClickType.MIDDLE && parts.length>3 && !parts[3].isBlank()) { p.performCommand("tmeconomy "+parts[3]); openAdminRoot(p); }
            else core.requestEconomyInput(p,parts[1],"Введи цену целым числом TM. cancel — отмена.");
            return;
        }
        if(kind.equals("INPUT") && parts.length>=2) {
            core.requestEconomyInput(p,parts[1],parts.length>2?parts[2]:"Введи значение. cancel — отмена."); return;
        }
        if(kind.equals("WEIGHT_MINE") && parts.length==2) {
            openAdminList(p,"ADMIN_WEIGHT_BLOCKS","§8Вес блоков • "+parts[1],0,adminOptions("ADMIN_WEIGHT_BLOCKS",parts[1]),parts[1]); return;
        }
        if(kind.equals("WEIGHT") && parts.length==2) {
            String cmd="blocks "+parts[1];
            if(click.isRightClick()) { p.performCommand("tmeconomy "+cmd+" 0"); openAdminRoot(p); }
            else if(click==ClickType.MIDDLE) { p.performCommand("tmeconomy "+cmd+" 1"); openAdminRoot(p); }
            else core.requestEconomyInput(p,cmd,"Введи вес от 0 до 1000000. cancel — отмена.");
            return;
        }
        if(kind.equals("REGEN") && parts.length==2) {
            if(click.isRightClick()) { p.performCommand("tmeconomy regen reset "+parts[1]); openAdminRoot(p); }
            else core.requestEconomyInput(p,"regen "+parts[1],"Введи секунды от 1 до 86400. cancel — отмена.");
            return;
        }
        if(kind.equals("QUEST") && parts.length==2) {
            if(click.isRightClick()) { p.performCommand("tmeconomy quest disable "+parts[1]); openAdminRoot(p); }
            else {
                String base="quests."+parts[1];
                core.requestEconomyInput(p,"quest set "+parts[1],"Введи: <daily|weekly> <mine> <material|*> <target> <xp>. Сейчас: "+
                    cfg.getString(base+".period","daily")+" "+cfg.getString(base+".mine","earth")+" "+cfg.getString(base+".material","*")+
                    " "+cfg.getLong(base+".target",1L)+" "+cfg.getLong(base+".xp-reward",1L));
            }
        }
    }

    private void openAdminPage(Player p,String page,int nextPage,String mine) {
        if(page.equals("ADMIN_WEIGHT_BLOCKS")) {
            openAdminList(p,page,"§8Вес блоков • "+mine,nextPage,adminOptions(page,mine),mine); return;
        }
        String title=switch(page) {
            case "ADMIN_BLOCK_PRICES" -> "§aЦены добываемых блоков";
            case "ADMIN_MINE_PRICES" -> "§bИнструменты и проходки";
            case "ADMIN_WAREHOUSE_PRICES" -> "§6Склад";
            case "ADMIN_UPGRADE_PRICES" -> "§dУлучшения";
            case "ADMIN_REQUIREMENTS" -> "§eТребования уровней";
            case "ADMIN_TUNING" -> "§cШансы и таймеры";
            case "ADMIN_WEIGHTS" -> "§8Вероятности блоков";
            case "ADMIN_QUESTS" -> "§bКвесты";
            default -> "§6Админка";
        };
        openAdminList(p,page,title,nextPage,adminOptions(page,null),null);
    }

    private String questPeriodKey(String period) {
        LocalDate today=LocalDate.now(ZoneId.systemDefault());
        if("weekly".equalsIgnoreCase(period)) {
            WeekFields iso=WeekFields.ISO;
            return String.format(Locale.ROOT,"%04d-W%02d",today.get(iso.weekBasedYear()),today.get(iso.weekOfWeekBasedYear()));
        }
        return today.toString();
    }

    private List<String> activeQuestIds() {
        ConfigurationSection section=cfg.getConfigurationSection("quests");
        if(section==null) return List.of();
        List<String> ids=new ArrayList<>();
        for(String id:section.getKeys(false)) {
            String base="quests."+id, mineId=cfg.getString(base+".mine","");
            String period=cfg.getString(base+".period","daily"), targetMaterial=cfg.getString(base+".material","*");
            MineDef mine=mines.get(mineId);
            Material material="*".equals(targetMaterial)?null:Material.matchMaterial(targetMaterial);
            if(!cfg.getBoolean(base+".enabled",false) || mine==null
                || !("daily".equalsIgnoreCase(period) || "weekly".equalsIgnoreCase(period))
                || cfg.getLong(base+".target",0L)<=0L || cfg.getLong(base+".xp-reward",0L)<=0L
                || (!"*".equals(targetMaterial) && (material==null || !mine.blocks.containsKey(material)))) continue;
            ids.add(id);
        }
        ids.sort(String.CASE_INSENSITIVE_ORDER);
        return ids;
    }

    private int questRevision(String id) { return Math.max(1,cfg.getInt("quests."+id+".revision",1)); }

    private void updateQuestProgress(Player player,MineDef mine,Material material) {
        String playerId=uid(player);
        for(String id:activeQuestIds()) {
            String base="quests."+id;
            if(!mine.id.equals(cfg.getString(base+".mine",""))) continue;
            String requiredMaterial=cfg.getString(base+".material","*");
            if(!"*".equals(requiredMaterial) && !material.name().equalsIgnoreCase(requiredMaterial)) continue;
            String period=cfg.getString(base+".period","daily").toLowerCase(Locale.ROOT);
            String periodKey=questPeriodKey(period);
            String path=playerId+".quests."+id;
            int revision=questRevision(id);
            if(players.getInt(path+".revision",0)!=revision || !periodKey.equals(players.getString(path+".period",""))) {
                players.set(path+".revision",revision);
                players.set(path+".period",periodKey);
                players.set(path+".progress",0L);
                players.set(path+".claimed-period",null);
            }
            long target=cfg.getLong(base+".target",0L),progress=Math.max(0L,players.getLong(path+".progress",0L));
            if(progress<target) players.set(path+".progress",progress+1L);
        }
    }

    private void openQuests(Player player) { openQuests(player,0); }

    private void openQuests(Player player,int requestedPage) {
        MenuHolder holder=new MenuHolder("QUESTS",Math.max(0,requestedPage));
        Inventory inv=Bukkit.createInventory(holder,54,"§bTerraMine • Задания");
        fillFrame(inv);
        inv.setItem(4,menuItem(Material.WRITABLE_BOOK,"§b§lДОСКА ЗАДАНИЙ",List.of(
            "§7Только задания открытых шахт.",
            "§7Ежедневный и недельный прогресс.",
            "§7Награда выдаётся один раз за период."
        )));
        List<String> ids=activeQuestIds().stream()
            .filter(id->mineUnlocked(player,cfg.getString("quests."+id+".mine","")))
            .toList();
        int[] slots={10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34};
        int pages=Math.max(1,(ids.size()+slots.length-1)/slots.length);
        holder.pageIndex=Math.min(holder.pageIndex,pages-1);
        int start=holder.pageIndex*slots.length,end=Math.min(ids.size(),start+slots.length);
        for(int i=start;i<end;i++) {
            String id=ids.get(i),base="quests."+id,path=uid(player)+".quests."+id;
            String period=cfg.getString(base+".period","daily").toLowerCase(Locale.ROOT);
            String periodKey=questPeriodKey(period);
            int revision=questRevision(id);
            long progress=players.getInt(path+".revision",0)==revision
                && periodKey.equals(players.getString(path+".period",""))
                ?Math.max(0L,players.getLong(path+".progress",0L)):0L;
            long target=cfg.getLong(base+".target",0L),reward=cfg.getLong(base+".xp-reward",0L);
            boolean claimed=periodKey.equals(players.getString(path+".claimed-period",""));
            boolean complete=target>0L && progress>=target;
            String mineId=cfg.getString(base+".mine",""),material=cfg.getString(base+".material","*");
            List<String> lore=new ArrayList<>();
            lore.add("§7Шахта: §f"+mines.get(mineId).name);
            lore.add("§7Цель: §f"+("*".equals(material)?"любой разрешённый блок":material));
            lore.add("§7Прогресс: §e"+Math.min(progress,target)+"§7/§e"+target);
            lore.add("§7Период: §f"+("weekly".equals(period)?"еженедельно":"ежедневно"));
            lore.add("§7Награда: §b"+fmt(reward)+" EXP");
            if(claimed) lore.add("§aНаграда уже получена за этот период.");
            else if(complete) lore.add("§eНажми, чтобы получить награду.");
            else lore.add("§7Продолжай добычу в этой шахте.");
            int slot=slots[i-start];
            inv.setItem(slot,menuItem(complete&&!claimed?Material.ENCHANTED_BOOK:Material.BOOK,"§b"+cfg.getString(base+".name",id),lore));
            if(complete&&!claimed) holder.stringSlots.put(slot,id);
        }
        if(ids.isEmpty()) inv.setItem(22,menuItem(Material.BOOK,"§7Пока нет доступных заданий",List.of(
            "§7Администратор может настроить их:",
            "§e/tmeconomy quest set <id> <daily|weekly> <mine> <material|*> <target> <xp>"
        )));
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of()));
        inv.setItem(46,menuItem(Material.PAPER,"§7Страница "+(holder.pageIndex+1)+"/"+pages,List.of("§7Заданий: "+ids.size())));
        if(holder.pageIndex>0) inv.setItem(47,menuItem(Material.SPECTRAL_ARROW,"§eПредыдущая страница",List.of()));
        if(holder.pageIndex<pages-1) inv.setItem(52,menuItem(Material.SPECTRAL_ARROW,"§eСледующая страница",List.of()));
        inv.setItem(53,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        player.openInventory(inv);
    }

    private void claimQuestReward(Player player,String id) {
        String base="quests."+id;
        if(!activeQuestIds().contains(id)) { player.sendMessage("§cЗадание больше не активно."); return; }
        String mine=cfg.getString(base+".mine","");
        if(!mineUnlocked(player,mine)) { player.sendMessage("§cЭта шахта пока закрыта."); return; }
        String period=cfg.getString(base+".period","daily").toLowerCase(Locale.ROOT);
        String periodKey=questPeriodKey(period),path=uid(player)+".quests."+id;
        if(players.getInt(path+".revision",0)!=questRevision(id)
            || !periodKey.equals(players.getString(path+".period",""))
            || players.getLong(path+".progress",0L)<cfg.getLong(base+".target",0L)) {
            player.sendMessage("§cЗадание ещё не выполнено."); return;
        }
        if(periodKey.equals(players.getString(path+".claimed-period",""))) {
            player.sendMessage("§eНаграда за этот период уже получена."); return;
        }
        if(hasPendingTransaction(player.getUniqueId())) { player.sendMessage("§eЗавершается другая операция. Повтори позже."); return; }
        long baseReward=cfg.getLong(base+".xp-reward",0L);
        if(baseReward<=0L) { player.sendMessage("§cНаграда задания не настроена."); return; }
        int flow=Math.min(7,customEnchantLevel(player,"exp_flow"));
        long gain=Math.max(1L,Math.round(baseReward*XP_FLOW[flow]));
        String playerId=uid(player);
        long current=ProgressionMath.saturatedAdd(xp(player),gain,Long.MAX_VALUE/2L);
        long total=ProgressionMath.saturatedAdd(totalXp(player),gain,Long.MAX_VALUE/2L);
        int oldLevel=level(player),newLevel=oldLevel;
        while(current>=nextXp(newLevel) && newLevel<10000) { current-=nextXp(newLevel); newLevel++; }
        players.set(path+".claimed-period",periodKey);
        players.set(playerId+".xp",current);
        players.set(playerId+".total-xp",total);
        players.set(playerId+".level",newLevel);
        players.set(playerId+".stats.xp-earned",ProgressionMath.saturatedAdd(players.getLong(playerId+".stats.xp-earned",0L),gain,Long.MAX_VALUE/2L));
        try {
            saveAtomic(players,playersFile);
            syncVanillaXp(player);
            player.sendMessage("§aЗадание выполнено! Получено §b"+fmt(gain)+" EXP§a.");
            if(newLevel>oldLevel) player.sendMessage("§aНовый уровень: §e"+newLevel);
        } catch(IOException ex) {
            players=YamlConfiguration.loadConfiguration(playersFile);
            player.sendMessage("§cНе удалось сохранить награду. Попробуй ещё раз; повторной выдачи не было.");
            core.getLogger().severe("Quest reward save failed for "+playerId+"/"+id+": "+ex.getMessage());
        }
    }

    public String adminSetTMBalance(Player target,long newBalance) {
        if(target==null || !target.isOnline() || newBalance<0L || newBalance>EconomyPricePolicy.MAX_TM_BALANCE) return "INVALID";
        if(hasPendingTransaction(target.getUniqueId())) return "PENDING";
        long delta=EconomyPricePolicy.safeDelta(newBalance,core.getTMBalance(target.getUniqueId()));
        if(delta==Long.MIN_VALUE) return "OVERFLOW";
        if(delta==0L) return "UNCHANGED";
        return transact(target,"Администратор: изменение баланса TM",delta,Collections.emptyMap()).name();
    }

    public boolean handleEconomyCommand(CommandSender sender,String[] args) {
        if(sender==null || !sender.hasPermission("terramine.admin")) { if(sender!=null) sender.sendMessage("§cНедостаточно прав."); return true; }
        if(args.length==0 || args[0].equalsIgnoreCase("status")) { sendEconomyStatus(sender); return true; }
        String action=args[0].toLowerCase(Locale.ROOT);
        if(action.equals("set") || action.equals("free") || action.equals("disable")) {
            String path=resolveEconomyPricePath(args,action);
            if(path==null) { sendEconomyUsage(sender); return true; }
            if(action.equals("set")) {
                long value=parseLong(args[args.length-1],1L,EconomyPricePolicy.MAX_TM_BALANCE);
                if(value<1L) { sender.sendMessage("§cЦена должна быть положительным целым числом TM."); return true; }
                cfg.set(path,value); cfg.set("economy.free."+path,false);
                return saveEconomyConfig(sender,"Цена "+path+" установлена: "+fmt(value)+" TM.");
            }
            if(action.equals("free")) {
                if(path.startsWith("prices.blocks.")) { sender.sendMessage("§cБесплатная продажа блоков не поддерживается."); return true; }
                cfg.set(path,0L); cfg.set("economy.free."+path,true);
                return saveEconomyConfig(sender,"Бесплатная покупка подтверждена: "+path+".");
            }
            cfg.set(path,0L); cfg.set("economy.free."+path,false);
            return saveEconomyConfig(sender,"Цена отключена: "+path+".");
        }
        if(action.equals("level")) {
            String path=null,raw=null;
            if(args.length==4 && args[1].equalsIgnoreCase("mine")) {
                String mine=args[2].toLowerCase(Locale.ROOT);
                if(approvedToolMines().contains(mine)) { path="requirements.mines."+mine; raw=args[3]; }
            } else if(args.length==5 && args[1].equalsIgnoreCase("upgrade")) {
                String key=args[2].toLowerCase(Locale.ROOT); int index=Arrays.asList(UPGRADE_KEYS).indexOf(key);
                int lv=index<0?-1:parseInt(args[3],1,UPGRADE_MAX[index]);
                if(lv>0) { path="requirements.upgrades."+key+"."+lv; raw=args[4]; }
            }
            int value=path==null?-1:parseInt(raw,0,10000);
            if(value<0) { sender.sendMessage("§e/tmeconomy level mine <mine> <level> | level upgrade <id> <level> <player-level>"); return true; }
            cfg.set(path,value);
            return saveEconomyConfig(sender,"Требование "+path+" установлено: "+value+".");
        }
        if(action.equals("regen")) {
            if(args.length==3 && args[1].equalsIgnoreCase("reset")) {
                String mine=args[2].toLowerCase(Locale.ROOT);
                if(!mines.containsKey(mine)) { sender.sendMessage("§cНеизвестная шахта."); return true; }
                cfg.set("mining.regen-ticks."+mine,null);
                return saveEconomyConfig(sender,"Шахта "+mine+" снова использует общий таймер.");
            }
            if(args.length!=3) { sender.sendMessage("§e/tmeconomy regen <default|mine> <seconds> | regen reset <mine>"); return true; }
            String target=args[1].toLowerCase(Locale.ROOT);
            if(!target.equals("default") && !mines.containsKey(target)) { sender.sendMessage("§cНеизвестная шахта."); return true; }
            long seconds=parseLong(args[2],1L,86400L);
            if(seconds<1L) { sender.sendMessage("§cВремя должно быть от 1 до 86400 секунд."); return true; }
            cfg.set(target.equals("default")?"warehouse.regen-ticks":"mining.regen-ticks."+target,seconds*20L);
            return saveEconomyConfig(sender,"Таймер "+target+" установлен: "+seconds+" сек.");
        }
        if(action.equals("blocks")) return handleBlockWeightsCommand(sender,Arrays.copyOfRange(args,1,args.length));
        if(action.equals("quest")) return handleQuestAdminCommand(sender,Arrays.copyOfRange(args,1,args.length));
        if(action.equals("ah")) {
            if(args.length==4 && args[1].equalsIgnoreCase("formula")) {
                try {
                    double multiplier=Double.parseDouble(args[2]),premium=Double.parseDouble(args[3]);
                    if(!core.configureAhPricing(multiplier,premium)) sender.sendMessage("§cФормула отклонена: множитель 0.01–1000; наценка 0–1000%.");
                    else sender.sendMessage("§aФормула /ah установлена: "+String.format(Locale.US,"%.3f",multiplier)+"×; +"+
                        String.format(Locale.US,"%.3f",premium)+"% базовой цены за каждый следующий предмет.");
                } catch(NumberFormatException ex) { sender.sendMessage("§cМножитель и процент должны быть числами."); }
                return true;
            }
            if(args.length==2 && args[1].equalsIgnoreCase("status")) {
                sender.sendMessage("§7Формула /ah: "+String.format(Locale.US,"%.3f",core.getAhBaseMultiplier())+"× + "+
                    String.format(Locale.US,"%.3f",core.getAhBulkPremiumPercent())+"% за каждый следующий предмет.");
                return true;
            }
            sender.sendMessage("§e/tmeconomy ah formula <multiplier> <premium-%> | ah status"); return true;
        }
        if(action.equals("luck")) {
            if(args.length!=3) { sender.sendMessage("§e/tmeconomy luck <level-1..5> <chance-%>"); return true; }
            int lv=parseInt(args[1],1,5); double percent;
            try { percent=Double.parseDouble(args[2]); }
            catch(NumberFormatException ex) { sender.sendMessage("§cШанс должен быть числом от 0 до 100."); return true; }
            if(lv<1 || !Double.isFinite(percent) || percent<0.0 || percent>100.0) { sender.sendMessage("§cУровень 1–5, шанс 0–100%."); return true; }
            cfg.set("upgrades.miner-luck-chance."+lv,percent/100.0);
            return saveEconomyConfig(sender,"Шанс Удачи шахтёра "+lv+" установлен: "+String.format(Locale.US,"%.2f",percent)+"%.");
        }
        sender.sendMessage("§e/tmeconomy status | set/free/disable | level | regen | ah | luck");
        return true;
    }

    private boolean handleQuestAdminCommand(CommandSender sender,String[] args) {
        if(args.length==0 || args[0].equalsIgnoreCase("list")) {
            List<String> ids=activeQuestIds();
            if(ids.isEmpty()) { sender.sendMessage("§7Активных заданий нет. Используй /tmeconomy quest set <id> <daily|weekly> <mine> <material|*> <target> <xp>."); return true; }
            for(String id:ids) {
                String base="quests."+id;
                sender.sendMessage("§e"+id+" §7— "+cfg.getString(base+".period")+" / "+cfg.getString(base+".mine")+" / "+
                    cfg.getString(base+".material")+" × "+cfg.getLong(base+".target")+" → "+cfg.getLong(base+".xp-reward")+" EXP");
            }
            return true;
        }
        if(args.length==2 && args[0].equalsIgnoreCase("disable")) {
            String id=args[1].toLowerCase(Locale.ROOT);
            if(!id.matches("[a-z0-9_-]{1,32}") || !cfg.contains("quests."+id)) { sender.sendMessage("§cЗадание не найдено."); return true; }
            cfg.set("quests."+id+".enabled",false);
            return saveEconomyConfig(sender,"Задание "+id+" отключено; сохранённый прогресс игроков не удалён.");
        }
        if(args.length!=7 || !args[0].equalsIgnoreCase("set")) {
            sender.sendMessage("§e/tmeconomy quest set <id> <daily|weekly> <mine> <material|*> <target> <xp> | quest disable <id> | quest list");
            return true;
        }
        String id=args[1].toLowerCase(Locale.ROOT),period=args[2].toLowerCase(Locale.ROOT),mineId=args[3].toLowerCase(Locale.ROOT);
        String materialName=args[4].toUpperCase(Locale.ROOT);
        MineDef mine=mines.get(mineId);
        long target=parseLong(args[5],1L,1_000_000L),reward=parseLong(args[6],1L,1_000_000L);
        Material material="*".equals(materialName)?null:Material.matchMaterial(materialName);
        if(!id.matches("[a-z0-9_-]{1,32}") || !Set.of("daily","weekly").contains(period) || mine==null
            || target<1L || reward<1L || (!"*".equals(materialName) && (material==null || !mine.blocks.containsKey(material)))) {
            sender.sendMessage("§cПроверь ID, период, шахту, блок, цель 1–1000000 и награду EXP 1–1000000.");
            return true;
        }
        String base="quests."+id;
        int revision=Math.max(0,cfg.getInt(base+".revision",0))+1;
        cfg.set(base+".name",id);
        cfg.set(base+".period",period);
        cfg.set(base+".mine",mineId);
        cfg.set(base+".material",materialName);
        cfg.set(base+".target",target);
        cfg.set(base+".xp-reward",reward);
        cfg.set(base+".revision",revision);
        cfg.set(base+".enabled",true);
        return saveEconomyConfig(sender,"Задание "+id+" опубликовано: "+target+" блоков, награда "+reward+" EXP. Новая версия начинает прогресс заново.");
    }

    private String resolveEconomyPricePath(String[] args,String action) {
        if(args.length<3) return null;
        String category=args[1].toLowerCase(Locale.ROOT);
        int required=action.equals("set")?4:3;
        if(category.equals("upgrade")) required++;
        if(args.length!=required) return null;
        return switch(category) {
            case "block" -> {
                Material material=Material.matchMaterial(args[2]);
                yield material!=null && isAllowedResource(material)?"prices.blocks."+material.name():null;
            }
            case "tool","pass" -> {
                String mine=args[2].toLowerCase(Locale.ROOT);
                yield approvedToolMines().contains(mine)?"prices."+category+"."+mine:null;
            }
            case "warehouse" -> {
                int lv=parseInt(args[2],2,10); yield lv>0?"prices.warehouse."+lv:null;
            }
            case "upgrade" -> {
                String key=args[2].toLowerCase(Locale.ROOT); int index=Arrays.asList(UPGRADE_KEYS).indexOf(key);
                int lv=index<0?-1:parseInt(args[3],1,UPGRADE_MAX[index]);
                yield lv>0?"prices.upgrades."+key+"."+lv:null;
            }
            default -> null;
        };
    }

    private boolean handleBlockWeightsCommand(CommandSender sender,String[] args) {
        if(args.length==0 || args[0].equalsIgnoreCase("list")) {
            String filter=args.length>1?args[1].toLowerCase(Locale.ROOT):"";
            for(MineDef mine:mines.values()) {
                if(!filter.isEmpty() && !filter.equals(mine.id)) continue;
                ConfigurationSection section=cfg.getConfigurationSection("mining.block-weights."+mine.id);
                if(section==null || section.getKeys(false).isEmpty()) {
                    sender.sendMessage("§e"+mine.id+": §7случайная замена выключена — исходный блок восстанавливается.");
                    continue;
                }
                List<Material> materials=new ArrayList<>(mine.blocks.keySet());
                long[] weights=new long[materials.size()];
                for(int i=0;i<materials.size();i++) {
                    Material material=materials.get(i);
                    weights[i]=section.contains(material.name())?Math.max(0L,Math.min(BlockWeightMath.MAX_WEIGHT_PER_BLOCK,section.getLong(material.name(),0L))):1L;
                }
                long total=BlockWeightMath.totalWeight(weights);
                sender.sendMessage("§6"+mine.id+" §7— весовые вероятности регенерации:");
                for(int i=0;i<materials.size();i++) if(weights[i]>0L)
                    sender.sendMessage("§7"+materials.get(i).name()+": §e"+String.format(Locale.US,"%.2f",BlockWeightMath.percentage(weights,i))+"% §8(вес "+weights[i]+")");
                if(total<=0L) sender.sendMessage("§cВсе веса равны нулю; исходный блок будет восстановлен.");
            }
            return true;
        }
        if(args.length==2 && args[0].equalsIgnoreCase("reset")) {
            String mine=args[1].toLowerCase(Locale.ROOT);
            if(!mines.containsKey(mine)) { sender.sendMessage("§cНеизвестная шахта."); return true; }
            cfg.set("mining.block-weights."+mine,null);
            return saveEconomyConfig(sender,"Вероятности шахты "+mine+" сброшены; восстанавливается исходный блок.");
        }
        if(args.length!=3) {
            sender.sendMessage("§e/tmeconomy blocks list [mine] | blocks reset <mine> | blocks <mine> <MATERIAL> <weight>");
            return true;
        }
        String mineId=args[0].toLowerCase(Locale.ROOT); MineDef mine=mines.get(mineId);
        if(mine==null) { sender.sendMessage("§cНеизвестная шахта."); return true; }
        Material material=Material.matchMaterial(args[1]);
        if(material==null || !mine.blocks.containsKey(material)) { sender.sendMessage("§cМатериал не входит в список блоков шахты "+mineId+"."); return true; }
        long weight=parseLong(args[2],0L,BlockWeightMath.MAX_WEIGHT_PER_BLOCK);
        if(weight<0L) { sender.sendMessage("§cВес должен быть целым числом от 0 до 1000000."); return true; }
        cfg.set("mining.block-weights."+mineId+"."+material.name(),weight);
        return saveEconomyConfig(sender,"Вес "+material.name()+" в шахте "+mineId+" установлен: "+weight+". Остальные ненастроенные блоки имеют вес 1.");
    }

    private int parseInt(String raw,int min,int max) { try { int value=Integer.parseInt(raw); return value>=min && value<=max?value:-1; } catch(Exception ex) { return -1; } }
    private long parseLong(String raw,long min,long max) { try { long value=Long.parseLong(raw); return value>=min && value<=max?value:-1L; } catch(Exception ex) { return -1L; } }
    private boolean saveEconomyConfig(CommandSender sender,String success) {
        try { saveAtomic(cfg,gameFile); sender.sendMessage("§a"+success); }
        catch(IOException ex) { cfg=YamlConfiguration.loadConfiguration(gameFile); sender.sendMessage("§cgame.yml не сохранён; изменение не подтверждено."); core.getLogger().severe("Economy config failed: "+ex.getMessage()); }
        return true;
    }
    private void sendEconomyStatus(CommandSender sender) {
        List<Material> allowed=resourceMaterials.stream().filter(this::isAllowedResource).toList();
        long priced=allowed.stream().filter(m->salePrice(m)>0L).count();
        int toolCount=0,passCount=0,upgradeCount=0,upgradeTotal=0,warehouseCount=0;
        for(String mine:approvedToolMines()) {
            if(priceConfigured("prices.tools."+mine)) toolCount++;
            if(priceConfigured("prices.passes."+mine)) passCount++;
        }
        for(int i=0;i<UPGRADE_KEYS.length;i++) for(int lv=1;lv<=UPGRADE_MAX[i];lv++) {
            upgradeTotal++;
            if(priceConfigured("prices.upgrades."+UPGRADE_KEYS[i]+"."+lv)) upgradeCount++;
        }
        for(int lv=2;lv<=10;lv++) if(priceConfigured("prices.warehouse."+lv)) warehouseCount++;
        sender.sendMessage("§6§lTerraMine • Экономика TM");
        sender.sendMessage("§7Продажа блоков: §e"+priced+"/"+allowed.size()+"; инструменты: §e"+toolCount+"/"+approvedToolMines().size()+
            "; пропуски: §e"+passCount+"/"+approvedToolMines().size());
        sender.sendMessage("§7Улучшения: §e"+upgradeCount+"/"+upgradeTotal+"; склад: §e"+warehouseCount+"/9 уровней");
        sender.sendMessage("§7/ah: §e"+String.format(Locale.US,"%.2f",core.getAhBaseMultiplier())+"× + "+String.format(Locale.US,"%.2f",core.getAhBulkPremiumPercent())+"%/предмет");
        sender.sendMessage("§7Регенерация по умолчанию: §e"+Math.max(1,cfg.getLong("warehouse.regen-ticks",6000L)/20L)+" сек.");
        sender.sendMessage("§7Активные задания: §e"+activeQuestIds().size());
        sendEconomyUsage(sender);
    }
    private void sendEconomyUsage(CommandSender sender) {
        sender.sendMessage("§e/tmeconomy set block <MATERIAL> <TM>");
        sender.sendMessage("§e/tmeconomy set tool|pass <mine> <TM> | set warehouse <2-10> <TM> | set upgrade <id> <level> <TM>");
        sender.sendMessage("§e/tmeconomy free|disable <category> ...");
        sender.sendMessage("§e/tmeconomy level mine <mine> <level> | level upgrade <id> <level> <player-level>");
        sender.sendMessage("§e/tmeconomy regen <default|mine> <seconds> | regen reset <mine>");
        sender.sendMessage("§e/tmeconomy blocks list|reset|<mine> <material> <weight>");
        sender.sendMessage("§e/tmeconomy quest set|disable|list ...");
        sender.sendMessage("§e/tmeconomy ah formula <multiplier> <premium-%> | ah status | luck <level> <chance-%>");
    }

    public boolean handleCommand(Player p,String command,String[] args) {
        if (command.equalsIgnoreCase("tmfishroad")) {
            if (!core.isAuthenticated(p)) { p.sendMessage("§cСначала войди в аккаунт."); return true; }
            String action=args.length==0?"give":args[0].toLowerCase(Locale.ROOT);
            if(action.equals("setspawn")) {
                if(!p.isOp()) {
                    p.sendMessage("§cТочка входа на рыбалку настраивается только OP.");
                    return true;
                }
                Location landing=p.getLocation();
                if(!isSafeFishingLanding(landing)) {
                    p.sendMessage("§cВстань на безопасную площадку внутри зоны «Рыбалка» (полный блок под ногами и два свободных блока сверху).");
                    return true;
                }
                core.getConfig().set("fishing.entry.auto-teleport",true);
                core.getConfig().set("fishing.entry.world",landing.getWorld().getName());
                core.getConfig().set("fishing.entry.x",landing.getX());
                core.getConfig().set("fishing.entry.y",landing.getY());
                core.getConfig().set("fishing.entry.z",landing.getZ());
                core.getConfig().set("fishing.entry.yaw",landing.getYaw());
                core.getConfig().set("fishing.entry.pitch",landing.getPitch());
                core.saveConfig();
                p.sendMessage("§aБезопасная точка входа в шахту «Рыбалка» сохранена. Портал fishing будет вести сюда.");
                return true;
            }
            if (action.equals("give")) {
                if (!p.isOp() && !mineUnlocked(p,"fishing")) {
                    p.sendMessage("§cУдочка выдаётся после покупки пропуска и инструмента шахты «Рыбалка».");
                    return true;
                }
                if(!hasTool(p,"fishing") || !holdingTool(p,"fishing")) {
                    ItemStack[] prepared=prepareStorageForToolSwitch(p,"fishing");
                    if(prepared==null) {
                        p.sendMessage("§cНе удалось подготовить инвентарь для персональной удочки. Освободи место.");
                        return true;
                    }
                    players.set(uid(p)+".tools.fishing",true);
                    players.set(uid(p)+".passes.fishing",true);
                    players.set(uid(p)+".current-tool","fishing");
                    players.set(uid(p)+".current-tool-efficiency",0);
                    players.set(uid(p)+".upgrades.efficiency",0);
                    try {
                        saveAtomic(players,playersFile);
                        applyToolSwitch(p,"fishing",prepared);
                    } catch(IOException ex) {
                        players=YamlConfiguration.loadConfiguration(playersFile);
                        p.sendMessage("§cНе удалось сохранить выдачу удочки. Проверь консоль.");
                        core.getLogger().severe("Fishing tool issue failed for "+p.getUniqueId()+": "+ex.getMessage());
                        return true;
                    }
                }
                if(!holdingTool(p,"fishing")) {
                    p.sendMessage("§cПерсональная удочка не стала активным инструментом.");
                    return true;
                }
                fishingMode.put(p.getUniqueId(),true);
                p.sendMessage("§aПерсональная удочка TerraMine выдана или уже есть. Разрешённая рыбалка включена.");
                return true;
            }
            if (action.equals("status")) {
                p.sendMessage("§bРежим рыбалки: "+(Boolean.TRUE.equals(fishingMode.get(p.getUniqueId()))?"§aВКЛ":"§cВЫКЛ"));
                return true;
            }
            if (action.equals("off")) {
                fishingMode.put(p.getUniqueId(),false); p.sendMessage("§eРежим рыбалки выключен."); return true;
            }
            if (action.equals("on") || action.equals("toggle")) {
                if (!p.isOp() && !mineUnlocked(p,"fishing")) {
                    p.sendMessage("§cРыбалка закрыта. Нужен пропуск шахты и удочка TerraMine."); return true;
                }
                boolean on=action.equals("toggle")?!Boolean.TRUE.equals(fishingMode.get(p.getUniqueId())):true;
                fishingMode.put(p.getUniqueId(),on);
                p.sendMessage(on?"§aРежим рыбалки включён. Лови только разрешённые предметы из списка TerraMine.":"§eРежим рыбалки выключен.");
                return true;
            }
            p.sendMessage("§eИспользование: /tmfishroad [give|on|off|status|setspawn]");
            return true;
        }
        if (command.equalsIgnoreCase("bur")) {
            if (!core.isAuthenticated(p)) { p.sendMessage("§cСначала войди в аккаунт."); return true; }
            String action=args.length==0?"toggle":args[0].toLowerCase(Locale.ROOT);
            if(action.equals("menu") || action.equals("select")) { openBurMenu(p); return true; }
            if(action.equals("on") || action.equals("off") || action.equals("toggle")) { toggleBur(p,action); return true; }
            p.sendMessage("§eИспользование: /bur [on|off|menu]");
            return true;
        }
        if (command.equalsIgnoreCase("tmfinder")) {
            if (!core.isAuthenticated(p)) { p.sendMessage("§cСначала войди в аккаунт."); return true; }
            int lv=upgrade(p,"finder");
            if (lv<=0) { p.sendMessage("§cСначала открой улучшение «Искатель» в /menu."); return true; }
            useFinder(p,lv);
            return true;
        }
        if (command.equalsIgnoreCase("tmtool")) {
            if (!p.isOp()) { p.sendMessage("§cКоманда доступна только OP."); return true; }
            if (args.length!=3 || !args[0].equalsIgnoreCase("give")) {
                p.sendMessage("§eИспользование: /tmtool give <игрок> <earth|stone|depths|logging|wool|hoe|fishing>"); return true;
            }
            Player target=Bukkit.getPlayerExact(args[1]);
            if (target==null) { p.sendMessage("§cИгрок не найден онлайн."); return true; }
            String mine=args[2].toLowerCase(Locale.ROOT);
            if (!mines.containsKey(mine)) { p.sendMessage("§cНеизвестная шахта."); return true; }
            if (mine.equals("depths")) { p.sendMessage("§eИнструмент шахты «Глубины» ещё не утверждён."); return true; }
            giveTool(target,mine);
            p.sendMessage("§aВыдан инструмент шахты "+mine+" игроку "+target.getName()+".");
            return true;
        }
        if (command.equalsIgnoreCase("tmgame")) {
            if (!p.isOp()) { p.sendMessage("§cКоманда доступна только OP."); return true; }
            if (args.length==1 && args[0].equalsIgnoreCase("reload")) {
                cfg=YamlConfiguration.loadConfiguration(gameFile);
                p.sendMessage("§agame.yml перезагружен.");
            } else p.sendMessage("§eИспользование: /tmgame reload");
            return true;
        }
        return false;
    }

    private boolean isFishingCatchAllowed(ItemStack stack) {
        if (stack==null || stack.getType().isAir()) return false;
        Material type=stack.getType();
        if (type==Material.POTION) {
            if (!(stack.getItemMeta() instanceof PotionMeta meta)) return false;
            PotionData data=meta.getBasePotionData();
            return data!=null && data.getType()==PotionType.WATER
                && !data.isExtended() && !data.isUpgraded() && !meta.hasCustomEffects();
        }
        return fishingMaterials.contains(type);
    }

    private Material randomFishLoot() {
        double r=ThreadLocalRandom.current().nextDouble(100.0);
        Rarity rarity;
        double c=cfg.getDouble("fishing.rarity-chances.common",65);
        double u=cfg.getDouble("fishing.rarity-chances.uncommon",20);
        double ra=cfg.getDouble("fishing.rarity-chances.rare",9);
        double vr=cfg.getDouble("fishing.rarity-chances.very_rare",4);
        double le=cfg.getDouble("fishing.rarity-chances.legendary",1.5);
        double my=cfg.getDouble("fishing.rarity-chances.mythic",0.49);
        if (r<c) rarity=Rarity.COMMON;
        else if ((r-=c)<u) rarity=Rarity.UNCOMMON;
        else if ((r-=u)<ra) rarity=Rarity.RARE;
        else if ((r-=ra)<vr) rarity=Rarity.VERY_RARE;
        else if ((r-=vr)<le) rarity=Rarity.LEGENDARY;
        else if ((r-=le)<my) rarity=Rarity.MYTHIC;
        else rarity=Rarity.SECRET;
        List<Material> pool=switch(rarity) {
            case COMMON -> List.of(Material.COD,Material.SALMON);
            case UNCOMMON -> List.of(Material.PUFFERFISH,Material.LEATHER,Material.BOWL);
            case RARE -> List.of(Material.STRING,Material.STICK,Material.POTION);
            case VERY_RARE -> List.of(Material.BONE,Material.SADDLE);
            case LEGENDARY -> List.of(Material.TROPICAL_FISH);
            case MYTHIC -> List.of(Material.LEATHER_BOOTS);
            case SECRET -> List.of(Material.ROTTEN_FLESH);
        };
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void onFish(PlayerFishEvent e) {
        Player p=e.getPlayer();
        PlayerFishEvent.State state=e.getState();

        if(hasPendingTransaction(p.getUniqueId())) {
            if(state==PlayerFishEvent.State.FISHING || state==PlayerFishEvent.State.CAUGHT_FISH
                || state==PlayerFishEvent.State.CAUGHT_ENTITY) {
                e.setCancelled(true);
                Entity pendingCatch=e.getCaught();
                if(pendingCatch instanceof Item) pendingCatch.remove();
                p.sendMessage("§eЗавершается восстановление операции TM. Перезайди на сервер.");
            }
            return;
        }

        // A fishing rod must never hook or pull another player, even inside the fishing mine.
        if(state==PlayerFishEvent.State.CAUGHT_ENTITY
            && !FishingAccessPolicy.canHookPlayer(e.getCaught() instanceof Player)) {
            e.setCancelled(true);
            p.sendMessage("§cЗацеплять и притягивать других игроков удочкой запрещено.");
            return;
        }

        if(state!=PlayerFishEvent.State.FISHING && state!=PlayerFishEvent.State.CAUGHT_FISH) return;

        MineDef fishing=mines.get("fishing");
        Location hookLocation=e.getHook()==null?null:e.getHook().getLocation();
        boolean playerInside=fishing!=null && fishing.contains(p.getLocation());
        boolean hookInside=fishing!=null && hookLocation!=null && fishing.contains(hookLocation);
        boolean modeEnabled=Boolean.TRUE.equals(fishingMode.get(p.getUniqueId()));
        boolean hasPersonalRod=holdingTool(p,"fishing");
        if(!FishingAccessPolicy.canFish(playerInside,hookInside,modeEnabled,hasPersonalRod,p.isOp())) {
            e.setCancelled(true);
            if(state==PlayerFishEvent.State.CAUGHT_FISH) {
                Entity invalidCatch=e.getCaught();
                if(invalidCatch!=null) invalidCatch.remove();
            }
            p.sendMessage("§cЗаброс и улов разрешены только внутри зоны шахты «Рыбалка» с активным режимом /tmfishroad и персональной удочкой.");
            return;
        }
        // Casting is validated above; the custom loot pipeline runs only for a valid catch.
        if(state==PlayerFishEvent.State.FISHING) return;

        if (!p.getWorld().getName().equalsIgnoreCase(MAP_WORLD)) { e.setCancelled(true); Entity invalidCatch=e.getCaught(); if (invalidCatch!=null) invalidCatch.remove(); return; }
        Entity caught=e.getCaught();
        if (!(caught instanceof Item item)) { e.setCancelled(true); if (caught!=null) caught.remove(); return; }
        ItemStack originalStack=item.getItemStack().clone();
        Material original=originalStack.getType();
        boolean allowedVanillaCatch=isFishingCatchAllowed(originalStack);
        if (!allowedVanillaCatch) {
            e.setCancelled(true);
            item.remove();
            e.setExpToDrop(0);
            players.set(uid(p)+".stats.fishing-trash",players.getLong(uid(p)+".stats.fishing-trash",0)+1);
            save(players,playersFile);
            long trash=Math.max(0,cfg.getLong("fishing.trash-tm",0));
            if (trash>0 && txSucceeded(p,transact(p,"Компенсация за мусорную поклёвку ("+original+")",trash,Collections.emptyMap()))) {
                p.sendMessage("§7Мусорный улов обменян на §e"+fmt(trash)+" TM§7.");
            } else {
                p.sendMessage("§7Мусорная поклёвка отклонена. Компенсация пока не настроена.");
            }
            return;
        }
        Material loot=randomFishLoot();
        ItemStack lootStack=new ItemStack(loot,1);
        String destination="";

        if(hasWarehouseSpace(p,loot,1)) {
            // Do not create a second copy if a warehouse write has an ambiguous result.
            if(!addWarehouse(p,loot,1)) {
                e.setCancelled(true);
                p.sendMessage("§cНе удалось подтвердить сохранение улова. Предмет оставлен на месте; проверь склад.");
                return;
            }
            destination="склад";
        } else if(fitsInPlayerInventory(p,lootStack)) {
            ItemStack[] before=p.getInventory().getStorageContents();
            for(int i=0;i<before.length;i++) if(before[i]!=null) before[i]=before[i].clone();
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(lootStack.clone());
            if(overflow.isEmpty()) {
                p.saveData();
                destination="инвентарь";
            } else {
                // Undo any partial insertion. Keep the vanilla catch entity intact below.
                p.getInventory().setStorageContents(before);
                p.saveData();
            }
        }

        if(destination.isEmpty()) {
            // Do not remove the vanilla caught entity when both destinations are full.
            // It remains an allowed fishing item and can be collected once space is freed.
            e.setCancelled(true);
            p.sendMessage("§cСклад и инвентарь заполнены. Улов оставлен рядом с тобой — освободи место.");
            return;
        }

        item.remove();
        e.setExpToDrop(0);
        players.set(uid(p)+".stats.fish-caught",ProgressionMath.saturatedAdd(
            players.getLong(uid(p)+".stats.fish-caught",0L),1L,Long.MAX_VALUE/2L));
        save(players,playersFile);
        addXp(p,Math.max(0,cfg.getLong("xp.fishing",0)),"Рыбалка");
        p.sendMessage("§bУлов: §f"+pretty(loot)+" §7— отправлен в "+destination+".");
    }


    private void collectMagnetItem(Player p,Item item) {
        if(item==null || item.isDead() || !item.isValid()) return;
        ResourceDeliveryPlan.Destination destination=deliverItemEntity(p,item,"magnet");
        if(destination==ResourceDeliveryPlan.Destination.INVENTORY) {
            Location target=p.getLocation().add(0,0.65,0);
            org.bukkit.util.Vector velocity=target.toVector().subtract(item.getLocation().toVector());
            if(velocity.lengthSquared()>0.01) item.setVelocity(velocity.normalize().multiply(0.35));
        } else if(!resourceDelivered(destination) && item.isValid()) {
            p.sendMessage("§eМагнит не смог сохранить предмет. Предмет оставлен на земле.");
        }
    }

    private void tickMagnet() {
        for (Player p:Bukkit.getOnlinePlayers()) {
            if (!p.getWorld().getName().equalsIgnoreCase(MAP_WORLD) || !core.isAuthenticated(p)) continue;
            int lv=customEnchantLevel(p,"magnet");
            if(lv<=0) continue;
            int radius=lv==1?2:lv==2?4:lv==3?6:8;
            for (Entity entity:p.getNearbyEntities(radius,radius,radius)) {
                if (!(entity instanceof Item item) || item.isDead()) continue;
                Material type=item.getItemStack().getType();
                if (!isAllowedResource(type)) continue;
                if (lv>=4) {
                    collectMagnetItem(p,item);
                } else {
                    Location target=p.getLocation().add(0,0.65,0);
                    org.bukkit.util.Vector velocity=target.toVector().subtract(item.getLocation().toVector());
                    if (velocity.lengthSquared()>0.01) item.setVelocity(velocity.normalize().multiply(0.28));
                }
            }
        }
    }

    private void flushPlaytime(Player player) {
        UUID id=player.getUniqueId();
        Long started=sessionStarted.get(id);
        if(started==null) return;
        long elapsed=Math.max(0L,System.currentTimeMillis()-started);
        String path=uid(player)+".stats.playtime-ms";
        long total=players.getLong(path,0L);
        try {
            players.set(path,Math.addExact(total,elapsed));
            players.set(uid(player)+".name",player.getName());
            saveAtomic(players,playersFile);
            sessionStarted.put(id,System.currentTimeMillis());
        } catch (Exception ex) {
            core.getLogger().severe("Playtime save failed for "+id+": "+ex.getMessage());
        }
    }

    public void shutdown() {
        for(Player player:Bukkit.getOnlinePlayers()) flushPlaytime(player);
        save(players,playersFile);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        flushPlaytime(e.getPlayer());
        fishingMode.remove(e.getPlayer().getUniqueId());
        sessionStarted.remove(e.getPlayer().getUniqueId());
    }

    public boolean isFishingRegion(Location location) {
        MineDef fishing=mines.get("fishing");
        return fishing!=null && fishing.contains(location);
    }

    public boolean isSafeFishingLanding(Location location) {
        if(location==null || location.getWorld()==null || !isFishingRegion(location)) return false;
        Block feet=location.getBlock();
        Block head=feet.getRelative(0,1,0);
        Block floor=feet.getRelative(0,-1,0);
        return FishingAccessPolicy.isSafeLanding(true,feet.isPassable(),head.isPassable(),
            floor.getType().isSolid(),feet.isLiquid() || head.isLiquid() || floor.isLiquid());
    }

    public boolean isMineRegion(Location location) { return mineAt(location)!=null; }
}
