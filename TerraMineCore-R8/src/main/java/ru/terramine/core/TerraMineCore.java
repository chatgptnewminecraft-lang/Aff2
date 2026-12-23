package ru.terramine.core;

import org.bukkit.Bukkit;
import org.bukkit.BanList;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.Openable;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.SideEffectSet;
import com.sk89q.worldedit.session.ClipboardHolder;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.File;
import java.io.IOException;
import java.io.FileInputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;

public final class TerraMineCore extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final Set<UUID> authenticated = ConcurrentHashMap.newKeySet();
    private final Set<UUID> god = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> loginExpiry = new ConcurrentHashMap<>();
    private final Map<UUID, Long> portalCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, String> selectedLost = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lostPage = new ConcurrentHashMap<>();
    private final Set<UUID> ahPurchaseInFlight = ConcurrentHashMap.newKeySet();
    private NamespacedKey ahClaimKey;
    private File usersFile, reportsFile, balancesFile, lostFile, mutedFile;
    private YamlConfiguration users, reports, balances, lost, muted;
    private final Map<UUID, Long> muteUntil = new ConcurrentHashMap<>();
    private TerraMineWorldBuilder worldBuilder;
    private TerraMineGameService gameService;
    private boolean adminInteractEnabled = true;
    private final Set<UUID> voidMode = ConcurrentHashMap.newKeySet();
    private File waterBlocksFile;
    private YamlConfiguration waterBlocks;
    private File waterDisplaysFile;
    private YamlConfiguration waterDisplays;
    private NamespacedKey waterDisplayKey;
    private NamespacedKey waterproofItemKey;
    private NamespacedKey commandBlockItemKey;
    private NamespacedKey doorWandKey;
    private NamespacedKey portalWandKey;
    private final Map<UUID, Location> portalPos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> portalPos2 = new ConcurrentHashMap<>();
    private final Map<UUID, String> portalSelection = new ConcurrentHashMap<>();
    private File doorZonesFile;
    private YamlConfiguration doorZonesConfig;
    private final Map<UUID, Location> doorPos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> doorPos2 = new ConcurrentHashMap<>();
    private final Map<UUID, String> pendingAdminInput = new ConcurrentHashMap<>();
    private static final String VOID_METADATA_KEY = "terramine:void_mode";
    private final SecureRandom random = new SecureRandom();
    private static final long AUTH_TIMEOUT_TICKS = 20L * 60L * 7L;
    private static final long MAX_TM_BALANCE = EconomyPricePolicy.MAX_TM_BALANCE;
    private static final long ABSOLUTE_POWER_COOLDOWN_MS = 30L * 60L * 1000L;
    private static final String PREFIX = "§8[§bTerraMine§8] §f";

    @Override public void onEnable() {
        saveDefaultConfig();
        ahClaimKey = new NamespacedKey(this, "ah_claim");
        adminInteractEnabled = getConfig().getBoolean("spawn-protection.admin-interact-enabled", true);
        usersFile = new File(getDataFolder(), "users.yml");
        reportsFile = new File(getDataFolder(), "reports.yml");
        balancesFile = new File(getDataFolder(), "balances.yml");
        lostFile = new File(getDataFolder(), "lost.yml");
        mutedFile = new File(getDataFolder(), "muted.yml");
        waterBlocksFile = new File(getDataFolder(), "water-blocks.yml");
        waterBlocks = YamlConfiguration.loadConfiguration(waterBlocksFile);
        waterDisplaysFile = new File(getDataFolder(), "water-displays.yml");
        waterDisplays = YamlConfiguration.loadConfiguration(waterDisplaysFile);
        waterDisplayKey = new NamespacedKey(this, "water_display_key");
        waterproofItemKey = new NamespacedKey(this, "waterproof_item");
        commandBlockItemKey = new NamespacedKey(this, "command_block_item");
        doorWandKey = new NamespacedKey(this, "door_wand");
        portalWandKey = new NamespacedKey(this, "portal_wand");
        doorZonesFile = new File(getDataFolder(), "door-zones.yml");
        doorZonesConfig = YamlConfiguration.loadConfiguration(doorZonesFile);
        loadDoorZones();
        users = YamlConfiguration.loadConfiguration(usersFile);
        reports = YamlConfiguration.loadConfiguration(reportsFile);
        balances = YamlConfiguration.loadConfiguration(balancesFile);
        lost = YamlConfiguration.loadConfiguration(lostFile);
        reconcilePendingAhItems();
        muted = YamlConfiguration.loadConfiguration(mutedFile);
        ConfigurationSection muteSection = muted.getConfigurationSection("players");
        if (muteSection != null) for (String id : muteSection.getKeys(false)) {
            long until = muted.getLong("players." + id + ".until", 0L);
            if (until == 0L || until > System.currentTimeMillis()) {
                try { muteUntil.put(UUID.fromString(id), until); } catch (IllegalArgumentException ignored) {}
            } else muted.set("players." + id, null);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        for (String cmd : List.of("register", "login", "changepassword", "god", "fly", "flyspeed", "broadcast", "invsee", "report", "reports", "reportresolve", "tmportal", "tmgrant", "donate", "menu", "tmfishroad", "tmfinder", "tmtool", "tmgame", "bur", "ah", "ahadmin", "tmbalance", "tmlevel", "tmreset", "leaderboard", "setspawn", "setvoidheight", "tmimport", "tmgen", "mute", "unmute", "banip", "unban", "unban-ip", "tmadmininteract", "tmvoid", "tmwater", "tmcmd", "tmdoor", "adminpanel")) {
            PluginCommand pc = Objects.requireNonNull(getCommand(cmd), "Missing command " + cmd);
            pc.setExecutor(this);
            pc.setTabCompleter(this);
        }
        PluginCommand economyCommand=Objects.requireNonNull(getCommand("tmeconomy"),"Missing command tmeconomy");
        economyCommand.setExecutor(this); economyCommand.setTabCompleter(this);
        worldBuilder = new TerraMineWorldBuilder(this);
        PluginCommand worldCommand = Objects.requireNonNull(getCommand("tmworld"), "Missing command tmworld");
        worldCommand.setExecutor(worldBuilder);
        gameService = new TerraMineGameService(this);
        Bukkit.getScheduler().runTask(this, () -> {
            String spawnWorldName=getConfig().getString("spawn-protection.world","world");
            World spawnWorld=Bukkit.getWorld(spawnWorldName);
            if(spawnWorld==null) {
                getLogger().warning("Spawn world is not loaded: "+spawnWorldName);
                return;
            }
            // R12 default: the owner asked for 162 77 132. If an exact /setspawn
            // location already exists, preserve it. Otherwise migrate old world spawns
            // (including the old 162 135 122 map spawn) to the approved foot coordinate.
            if(!getConfig().getBoolean("spawn-protection.spawn-initialized",false)) {
                Location saved=getConfig().getLocation("spawn-protection.location");
                if(saved!=null && saved.getWorld()!=null && saved.getWorld().equals(spawnWorld)) {
                    spawnWorld.setSpawnLocation(saved.getBlockX(),saved.getBlockY(),saved.getBlockZ());
                    getLogger().info("Preserving saved /setspawn location during R12 migration: "+saved);
                } else {
                    saved=new Location(spawnWorld,162.5,77.0,132.5);
                    spawnWorld.setSpawnLocation(162,77,132);
                    getConfig().set("spawn-protection.location",saved);
                    getLogger().info("R12 default spawn set to 162 77 132.");
                }
                spawnWorld.save();
                getConfig().set("spawn-protection.world",spawnWorldName);
                getConfig().set("spawn-protection.spawn-initialized",true);
                saveConfig();
            } else {
                getLogger().info("Using configured spawn for world "+spawnWorldName+": "+spawnWorld.getSpawnLocation());
            }
        });
        Bukkit.getScheduler().runTaskTimer(this, this::publishOnlineList, 20L, 20L);
        publishOnlineList();
        getLogger().info("TerraMineCore 0.5.9-R12 включён. Авторизация, модерация, карта и игровые команды подключены.");
    }

    @Override public void onDisable() {
        if (gameService != null) gameService.shutdown();
        save(users, usersFile); save(reports, reportsFile); save(balances, balancesFile); save(lost, lostFile); save(muted, mutedFile);
        save(waterBlocks, waterBlocksFile); save(waterDisplays, waterDisplaysFile); save(doorZonesConfig, doorZonesFile);
        publishOnlineList();
    }

    private void save(YamlConfiguration y, File f) {
        try { if (f.getParentFile() != null) f.getParentFile().mkdirs(); y.save(f); }
        catch (Exception e) { getLogger().severe("Не удалось сохранить " + f.getName() + ": " + e.getMessage()); }
    }
    private String msg(String s) { return PREFIX + s; }
    private boolean admin(CommandSender s) { return s.hasPermission("terramine.admin"); }
    private boolean logged(Player p) { return authenticated.contains(p.getUniqueId()); }

    public boolean isAuthenticated(Player player) { return logged(player); }
    private void saveLostAtomic() throws IOException {
        File temp=new File(lostFile.getParentFile(),lostFile.getName()+".txn.tmp");
        lost.save(temp);
        try {
            Files.move(temp.toPath(),lostFile.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } catch(java.nio.file.AtomicMoveNotSupportedException ignored) {
            Files.move(temp.toPath(),lostFile.toPath(),StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Base price is per one item. The first unit costs 2x; each following
     * unit in the same stack receives a progressive percentage surcharge.
     * Returns -1 if the amount is invalid or the total overflows long.
     */
    private double ahBaseMultiplier() {
        double value=getConfig().getDouble("ah.base-multiplier",2.0);
        return AhPricing.isValidMultiplier(value)?value:-1.0;
    }
    private long calculateAhUnitPrice(long basePrice) {
        double multiplier=ahBaseMultiplier();
        return multiplier<0.0?-1L:AhPricing.unitPrice(basePrice,multiplier);
    }
    private double ahBulkPremiumPercent() {
        double value=getConfig().getDouble("ah.bulk-premium-percent-per-extra-item",1.0);
        return AhPricing.isValidPremium(value)?value:-1.0;
    }
    private long calculateAhTotalPrice(long basePrice,ItemStack stack) {
        if(stack==null || stack.getType().isAir()) return -1L;
        double multiplier=ahBaseMultiplier(),premium=ahBulkPremiumPercent();
        if(multiplier<0.0 || premium<0.0) return -1L;
        return AhPricing.totalPrice(basePrice,stack.getAmount(),multiplier,premium);
    }
    public boolean configureAhPricing(double multiplier,double premium) {
        if(!AhPricing.isValidMultiplier(multiplier) || !AhPricing.isValidPremium(premium)) return false;
        getConfig().set("ah.base-multiplier",multiplier);
        getConfig().set("ah.bulk-premium-percent-per-extra-item",premium);
        try { saveConfig(); return true; }
        catch(RuntimeException ex) { reloadConfig(); getLogger().severe("Could not save /ah pricing formula: "+ex.getMessage()); return false; }
    }
    public double getAhBaseMultiplier() { return ahBaseMultiplier()<0.0?2.0:ahBaseMultiplier(); }
    public double getAhBulkPremiumPercent() { return ahBulkPremiumPercent()<0.0?1.0:ahBulkPremiumPercent(); }

    private int emptyPlayerStorageSlots(Player p) {
        int empty=0;
        for(ItemStack item:p.getInventory().getStorageContents())
            if(item==null || item.getType().isAir()) empty++;
        return empty;
    }

    private boolean fitsInPlayerInventory(Player p,ItemStack stack) {
        ItemStack[] contents=p.getInventory().getStorageContents();
        for(int i=0;i<contents.length;i++) if(contents[i]!=null) contents[i]=contents[i].clone();
        Inventory simulation=Bukkit.createInventory(null,contents.length);
        simulation.setContents(contents);
        return simulation.addItem(stack.clone()).isEmpty();
    }

    private boolean hasAhClaim(Player p,String transactionId) {
        for(ItemStack item:p.getInventory().getContents()) {
            if(item==null || item.getType().isAir() || !item.hasItemMeta()) continue;
            String value=item.getItemMeta().getPersistentDataContainer().get(ahClaimKey,PersistentDataType.STRING);
            if(transactionId.equals(value)) return true;
        }
        return false;
    }

    private boolean deliverAhPurchaseToInventory(Player p,String transactionId,ItemStack stack) {
        if(hasAhClaim(p,transactionId)) return true;
        if(emptyPlayerStorageSlots(p)<2 || !fitsInPlayerInventory(p,stack)) return false;
        ItemStack claimed=stack.clone();
        ItemMeta meta=claimed.getItemMeta();
        meta.getPersistentDataContainer().set(ahClaimKey,PersistentDataType.STRING,transactionId);
        claimed.setItemMeta(meta);
        Map<Integer,ItemStack> overflow=p.getInventory().addItem(claimed);
        if(!overflow.isEmpty()) {
            // Remove any partially inserted claim-marked stack before retrying later.
            ItemStack[] contents=p.getInventory().getContents();
            boolean changed=false;
            for(int i=0;i<contents.length;i++) {
                ItemStack current=contents[i];
                if(current==null || current.getType().isAir() || !current.hasItemMeta()) continue;
                String value=current.getItemMeta().getPersistentDataContainer().get(ahClaimKey,PersistentDataType.STRING);
                if(transactionId.equals(value)) { contents[i]=null; changed=true; }
            }
            if(changed) p.getInventory().setContents(contents);
            return false;
        }
        p.saveData();
        return hasAhClaim(p,transactionId);
    }

    private boolean deliverAhPurchase(Player p,String transactionId,ItemStack stack) {
        if(gameService!=null && gameService.storeAhPurchase(p,transactionId,stack)) return true;
        return deliverAhPurchaseToInventory(p,transactionId,stack);
    }

    /**
     * Finish paid /ah deliveries after login or when /ah is opened again.
     * PREPARED records are reconciled against the durable balance before delivery.
     */
    private synchronized void reconcileAhPurchases(Player p) {
        ConfigurationSection section=lost.getConfigurationSection("purchases");
        if(section==null) return;
        String playerId=p.getUniqueId().toString();
        for(String transactionId:new ArrayList<>(section.getKeys(false))) {
            String base="purchases."+transactionId;
            if(!playerId.equals(lost.getString(base+".uuid",""))) continue;
            String status=lost.getString(base+".status","");
            if("PREPARED".equalsIgnoreCase(status)) {
                long before=lost.getLong(base+".balance-before",Long.MIN_VALUE);
                long after=lost.getLong(base+".balance-after",Long.MIN_VALUE);
                long current=getTMBalance(p.getUniqueId());
                AhPurchaseRecovery.Decision decision=AhPurchaseRecovery.inspect(before,after,current);
                if(decision==AhPurchaseRecovery.Decision.NOT_DEBITED) {
                    lost.set(base,null); // Debit never reached disk: keep the original listing.
                    try { saveLostAtomic(); } catch(IOException ex) { getLogger().severe("Could not clear unpaid /ah journal "+transactionId+": "+ex.getMessage()); }
                    continue;
                }
                if(decision==AhPurchaseRecovery.Decision.CONFLICT) {
                    p.sendMessage(msg("Покупка /ah ожидает проверки баланса. Не повторяй её и обратись к администрации."));
                    continue;
                }
                String entry=lost.getString(base+".entry","");
                if(!entry.isEmpty()) lost.set(playerId+".items."+entry,null);
                lost.set(base+".status","PAID");
                try { saveLostAtomic(); }
                catch(IOException ex) {
                    lost=YamlConfiguration.loadConfiguration(lostFile);
                    getLogger().severe("Could not advance /ah purchase journal "+transactionId+": "+ex.getMessage());
                    continue;
                }
                status="PAID";
            }
            if(!"PAID".equalsIgnoreCase(status)) continue;
            ItemStack stack=lost.getItemStack(base+".stack");
            if(stack==null || stack.getType().isAir()) {
                p.sendMessage(msg("Оплаченный предмет /ah требует проверки администрацией."));
                continue;
            }
            if(deliverAhPurchase(p,transactionId,stack)) {
                lost.set(base+".status","DELIVERED");
                lost.set(base+".delivered-at",System.currentTimeMillis());
                lost.set(base+".stack",null);
                try { saveLostAtomic(); }
                catch(IOException ex) {
                    lost=YamlConfiguration.loadConfiguration(lostFile);
                    getLogger().severe("Could not finalize /ah delivery "+transactionId+": "+ex.getMessage());
                }
            } else {
                p.sendMessage(msg("Покупка уже оплачена, предмет сохранён в доставке. Освободи 2 слота в инвентаре или складе и снова открой /ah."));
            }
        }
    }

    /**
     * Merge an already-journaled incoming stack into earlier lots for the same
     * player/material/base price. Pending source entries are never merge targets.
     * Returns the quantity still held by the incoming stack.
     */
    private int mergeAhStackIntoExisting(String playerId,ItemStack incoming,long basePrice,String excludedEntry) {
        int remaining=incoming.getAmount();
        ConfigurationSection items=lost.getConfigurationSection(playerId+".items");
        if(items==null) return remaining;
        double premium=ahBulkPremiumPercent();
        if(premium<0.0) return remaining;
        for(String candidate:new ArrayList<>(items.getKeys(false))) {
            if(candidate.equals(excludedEntry)) continue;
            String candidatePath=playerId+".items."+candidate;
            if(lost.getBoolean(candidatePath+".pending",false)
                || lost.getLong(candidatePath+".base-price",0L)!=basePrice) continue;
            ItemStack existing=lost.getItemStack(candidatePath+".stack");
            if(existing==null || existing.getType()!=incoming.getType()
                || existing.getAmount()>=existing.getMaxStackSize()) continue;
            int merge=AhPricing.maxMergeAmount(basePrice,existing.getAmount(),remaining,
                existing.getMaxStackSize(),ahBaseMultiplier(),premium);
            if(merge<=0) continue;
            existing.setAmount(existing.getAmount()+merge);
            lost.set(candidatePath+".stack",existing);
            remaining-=merge;
            if(remaining<=0) return 0;
        }
        return remaining;
    }

    /** Complete a durable pending entity journal and consolidate it into a same-material stack. */
    private void consolidatePendingAhEntry(String playerId,String entry) {
        String path=playerId+".items."+entry;
        ItemStack stack=lost.getItemStack(path+".stack");
        if(stack==null || stack.getType().isAir()) return;
        long basePrice=lost.getLong(path+".base-price",0L);
        int remaining=mergeAhStackIntoExisting(playerId,stack,basePrice,entry);
        if(remaining<=0) {
            lost.set(path,null);
            return;
        }
        stack.setAmount(remaining);
        lost.set(path+".stack",stack);
        lost.set(path+".pending",false);
        lost.set(path+".entity-id",null);
        lost.set(path+".world",null);
        lost.set(path+".chunk-x",null);
        lost.set(path+".chunk-z",null);
    }

    private void reconcilePendingAhItems() {
        boolean changed=false;
        for(String playerId:new ArrayList<>(lost.getKeys(false))) {
            ConfigurationSection items=lost.getConfigurationSection(playerId+".items");
            if(items==null) continue;
            for(String entry:new ArrayList<>(items.getKeys(false))) {
                String base=playerId+".items."+entry;
                if(!lost.getBoolean(base+".pending",false)) continue;
                String entityText=lost.getString(base+".entity-id","");
                UUID entityId;
                try { entityId=UUID.fromString(entityText); }
                catch(IllegalArgumentException invalidJournal) { continue; }
                String worldName=lost.getString(base+".world","");
                World sourceWorld=Bukkit.getWorld(worldName);
                if(sourceWorld==null) continue; // Keep journal pending until its source world is loaded.
                int chunkX=lost.getInt(base+".chunk-x");
                int chunkZ=lost.getInt(base+".chunk-z");
                for(Entity entity:sourceWorld.getChunkAt(chunkX,chunkZ).getEntities()) {
                    if(entity.getUniqueId().equals(entityId)) { entity.remove(); break; }
                }
                consolidatePendingAhEntry(playerId,entry);
                changed=true;
            }
        }
        if(changed) {
            try { saveLostAtomic(); }
            catch(IOException ex) {
                lost=YamlConfiguration.loadConfiguration(lostFile);
                getLogger().severe("Could not reconcile pending /ah items: "+ex.getMessage());
            }
        }
    }

    public synchronized boolean addOverflowStackToAh(Player player,ItemStack stack,long basePrice) {
        return addOverflowStackToAh(player,stack,basePrice,"mine-break");
    }

    public synchronized boolean addOverflowStackToAh(Player player,ItemStack stack,long basePrice,String source) {
        if(player==null || !player.isOnline() || stack==null || stack.getType().isAir()
            || basePrice<=0 || calculateAhTotalPrice(basePrice,stack)<0) return false;
        String id=player.getUniqueId().toString();
        // Keep one stable journal entry for this exact mined stack. Do not merge it
        // before commit: a failed/ambiguous save must be distinguishable from a
        // missing entry so the caller knows whether the source block can be restored.
        String entry=UUID.randomUUID().toString().replace("-","");
        String path=id+".items."+entry;
        lost.set(path+".stack",stack.clone());
        lost.set(path+".base-price",basePrice);
        lost.set(path+".created",System.currentTimeMillis());
        lost.set(path+".pending",false);
        lost.set(path+".source",source==null?"mine-break":source.replaceAll("[^a-z0-9_-]",""));
        try {
            // First commit the incoming stack as an independent recovery record.
            // Only after that succeeds do we merge it into an existing same-player,
            // same-material, same-base-price stack. If the second write fails, the
            // already-durable separate lot remains available and no block is restored.
            saveLostAtomic();
        } catch(IOException ex) {
            lost=YamlConfiguration.loadConfiguration(lostFile);
            ItemStack durable=lost.getItemStack(path+".stack");
            boolean committed=durable!=null && !durable.getType().isAir()
                && durable.getType()==stack.getType() && durable.getAmount()==stack.getAmount()
                && lost.getLong(path+".base-price",0L)==basePrice
                && (source==null?"mine-break":source.replaceAll("[^a-z0-9_-]","")).equals(lost.getString(path+".source",""));
            getLogger().log(committed?java.util.logging.Level.WARNING:java.util.logging.Level.SEVERE,
                "Mined /ah journal reported an error for "+id+"; durableCommit="+committed+": "+ex.getMessage());
            return committed;
        }

        try {
            consolidatePendingAhEntry(id,entry);
            saveLostAtomic();
        } catch(IOException ex) {
            lost=YamlConfiguration.loadConfiguration(lostFile);
            getLogger().log(java.util.logging.Level.WARNING,
                "Mined /ah stack consolidation was not committed; separate durable lot retained for "+id+": "+ex.getMessage());
        }
        return true;
    }

    public synchronized boolean addOverflowToAh(Player player, Item entity, long basePrice) {
        if (player==null || !player.isOnline() || entity==null || entity.isDead()
            || entity.getItemStack()==null || entity.getItemStack().getType().isAir()
            || basePrice<=0 || calculateAhTotalPrice(basePrice,entity.getItemStack())<0) return false;
        String id=player.getUniqueId().toString();
        String entityId=entity.getUniqueId().toString();
        String receipt="entity-receipts."+entityId;
        if(!lost.getString(receipt+".player","").isBlank()) {
            entity.remove();
            return true;
        }
        ConfigurationSection existing=lost.getConfigurationSection(id+".items");
        if(existing!=null) {
            for(String existingId:existing.getKeys(false)) {
                String existingPath=id+".items."+existingId;
                if(!entityId.equals(lost.getString(existingPath+".entity-id",""))) continue;
                ItemStack durable=lost.getItemStack(existingPath+".stack");
                if(durable==null || durable.getType().isAir()
                    || durable.getType()!=entity.getItemStack().getType()
                    || durable.getAmount()!=entity.getItemStack().getAmount()
                    || lost.getLong(existingPath+".base-price",0L)!=basePrice) continue;
                // The same item entity already has a durable /ah journal. A retry
                // after a crash only removes the original entity; it never creates
                // a second lot for the same world-item UUID.
                entity.remove();
                if(lost.getBoolean(existingPath+".pending",false)) {
                    consolidatePendingAhEntry(id,existingId);
                    try { saveLostAtomic(); }
                    catch(IOException ex) {
                        getLogger().warning("Existing /ah pickup journal remains pending for "+entityId+": "+ex.getMessage());
                    }
                }
                return true;
            }
        }
        String entry=UUID.randomUUID().toString().replace("-","");
        String path=id+".items."+entry;
        lost.set(path+".stack",entity.getItemStack().clone());
        lost.set(path+".base-price",basePrice);
        lost.set(path+".created",System.currentTimeMillis());
        lost.set(path+".pending",true);
        lost.set(path+".entity-id",entityId);
        lost.set(receipt+".player",id);
        lost.set(receipt+".material",entity.getItemStack().getType().name());
        lost.set(receipt+".amount",entity.getItemStack().getAmount());
        lost.set(receipt+".base-price",basePrice);
        lost.set(receipt+".created",System.currentTimeMillis());
        lost.set(path+".world",entity.getWorld().getName());
        lost.set(path+".chunk-x",entity.getLocation().getBlockX() >> 4);
        lost.set(path+".chunk-z",entity.getLocation().getBlockZ() >> 4);
        try {
            saveLostAtomic();
        } catch(IOException ex) {
            lost=YamlConfiguration.loadConfiguration(lostFile);
            ItemStack durable=lost.getItemStack(path+".stack");
            boolean committed=durable!=null && !durable.getType().isAir()
                && durable.getType()==entity.getItemStack().getType()
                && durable.getAmount()==entity.getItemStack().getAmount()
                && entity.getUniqueId().toString().equals(lost.getString(path+".entity-id",""))
                && lost.getBoolean(path+".pending",false);
            if(!committed) {
                lost.set(path,null);
                getLogger().severe("Could not save /ah overflow journal for "+id+": "+ex.getMessage());
                return false;
            }
            getLogger().warning("Pending /ah journal was durable despite a reported save error; removing source entity "+entity.getUniqueId());
        }
        entity.remove();
        consolidatePendingAhEntry(id,entry);
        try { saveLostAtomic(); }
        catch(IOException ex) {
            // The durable pending journal remains on disk; startup reconciliation
            // observes that the source entity is gone and safely merges the stored stack.
            getLogger().severe("Could not finalize /ah overflow journal for "+id+": "+ex.getMessage());
        }
        return true;
    }

    /**
     * A paid /ah item remains locked in the player's inventory until the
     * delivery journal reaches DELIVERED. This closes the crash window where
     * the player could move/place the item before the recovery record is saved.
     */
    public synchronized boolean isPendingAhClaimItem(ItemStack stack) {
        if(stack==null || stack.getType().isAir() || !stack.hasItemMeta() || ahClaimKey==null) return false;
        String transactionId=stack.getItemMeta().getPersistentDataContainer().get(ahClaimKey,PersistentDataType.STRING);
        if(transactionId==null || !transactionId.matches("[a-f0-9]{32}")) return false;
        String status=lost.getString("purchases."+transactionId+".status","");
        return "PREPARED".equalsIgnoreCase(status) || "PAID".equalsIgnoreCase(status);
    }

    private void saveBalancesAtomic() throws IOException {
        File parent=balancesFile.getParentFile();
        if(parent!=null && !parent.exists() && !parent.mkdirs()) throw new IOException("Cannot create "+parent);
        File temp=new File(parent,balancesFile.getName()+".txn.tmp");
        try {
            balances.save(temp);
            try { Files.move(temp.toPath(),balancesFile.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
            catch(java.nio.file.AtomicMoveNotSupportedException ignored) { Files.move(temp.toPath(),balancesFile.toPath(),StandardCopyOption.REPLACE_EXISTING); }
        } catch(IOException ex) { try { Files.deleteIfExists(temp.toPath()); } catch(IOException ignored) {} throw ex; }
    }
    public synchronized long getTMBalance(UUID playerId) {
        return Math.min(MAX_TM_BALANCE,Math.max(0L,balances.getLong(playerId.toString(),0L)));
    }
    public synchronized boolean takeTMBalance(UUID playerId,long amount) {
        if(amount<=0L || amount>MAX_TM_BALANCE) return false;
        long current=getTMBalance(playerId); if(current<amount) return false;
        balances.set(playerId.toString(),current-amount);
        try { saveBalancesAtomic(); return true; }
        catch(IOException ex) { balances=YamlConfiguration.loadConfiguration(balancesFile); getLogger().severe("TM debit save failed: "+ex.getMessage()); return false; }
    }
    public synchronized void addTMBalance(UUID playerId,long amount) {
        if(amount<=0L || amount>MAX_TM_BALANCE) return;
        long next=EconomyPricePolicy.balanceAfter(getTMBalance(playerId),amount);
        if(next<0L) { getLogger().warning("TM credit exceeds allowed balance for "+playerId); return; }
        balances.set(playerId.toString(),next);
        try { saveBalancesAtomic(); }
        catch(IOException ex) { balances=YamlConfiguration.loadConfiguration(balancesFile); getLogger().severe("TM credit save failed: "+ex.getMessage()); }
    }
    public synchronized void setTMBalance(UUID playerId,long balance) throws IOException {
        if(balance<0L || balance>MAX_TM_BALANCE) throw new IllegalArgumentException("TM balance outside allowed range");
        long previous=getTMBalance(playerId);
        balances.set(playerId.toString(),balance);
        try { saveBalancesAtomic(); }
        catch(IOException ex) { balances.set(playerId.toString(),previous); throw ex; }
    }

    private void publishOnlineList() {
        List<String> names = Bukkit.getOnlinePlayers().stream().map(Player::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        StringBuilder json = new StringBuilder("{\"players\":[");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) json.append(',');
            json.append('"').append(jsonEscape(names.get(i))).append('"');
        }
        json.append("],\"max\":").append(Bukkit.getMaxPlayers()).append(",\"count\":").append(names.size()).append('}');
        Path target = new File(getDataFolder(), "online.json").toPath();
        try {
            Files.createDirectories(target.getParent());
            Path temp = target.resolveSibling("online.json.tmp");
            Files.writeString(temp, json.toString(), StandardCharsets.UTF_8);
            try { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (Exception ignored) { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING); }
        } catch (Exception e) { getLogger().warning("Не удалось обновить online.json: " + e.getMessage()); }
    }
    private String jsonEscape(String in) { return in.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r"); }

    private String hash(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 160000, 256);
        try { return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded()); }
        finally { spec.clearPassword(); }
    }
    private String salt() { byte[] b = new byte[16]; random.nextBytes(b); return Base64.getEncoder().encodeToString(b); }
    private boolean verify(String pass, String salt, String expected) {
        try { return java.security.MessageDigest.isEqual(hash(pass, Base64.getDecoder().decode(salt)).getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8)); }
        catch (Exception e) { return false; }
    }
    private void register(Player p, String pass) {
        String id = p.getUniqueId().toString();
        if (users.contains(id)) { p.sendMessage(msg("Ты уже зарегистрирован. Используй §e/login <пароль>§f.")); return; }
        if (pass.length() < 8 || pass.length() > 64) { p.sendMessage(msg("Пароль должен содержать от 8 до 64 символов.")); return; }
        String salt = salt();
        try {
            users.set(id + ".name", p.getName()); users.set(id + ".salt", salt); users.set(id + ".hash", hash(pass, Base64.getDecoder().decode(salt))); users.set(id + ".fails", 0);
            save(users, usersFile); authenticated.add(p.getUniqueId());
            if (gameService != null) gameService.afterAuthentication(p);
            reconcileAhPurchases(p);
            p.sendMessage(msg("Регистрация завершена. Добро пожаловать!"));
        } catch (Exception e) { p.sendMessage(msg("Ошибка сохранения аккаунта. Сообщи администрации.")); getLogger().severe(e.toString()); }
    }
    private void login(Player p, String pass) {
        String id = p.getUniqueId().toString();
        if (!users.contains(id)) { p.sendMessage(msg("Сначала зарегистрируйся: §e/register <пароль> <повтор>§f.")); return; }
        if (loginExpiry.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis()) { p.kickPlayer("Слишком много попыток входа. Попробуй позже."); return; }
        if (verify(pass, users.getString(id + ".salt", ""), users.getString(id + ".hash", ""))) {
            users.set(id + ".fails", 0); save(users, usersFile); authenticated.add(p.getUniqueId());
            if (gameService != null) gameService.afterAuthentication(p);
            reconcileAhPurchases(p);
            p.sendMessage(msg("Вход выполнен! Приятной игры."));
        } else {
            int fails = users.getInt(id + ".fails", 0) + 1; users.set(id + ".fails", fails);
            if (fails >= 5) { loginExpiry.put(p.getUniqueId(), System.currentTimeMillis() + 300000L); users.set(id + ".fails", 0); }
            save(users, usersFile); p.sendMessage(msg("Неверный пароль. Попытка " + Math.min(fails, 5) + " из 5."));
        }
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String cmd = c.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("register") && s instanceof Player p) {
            if (a.length != 2 || !a[0].equals(a[1])) { p.sendMessage(msg("Использование: §e/register <пароль> <повтор>")); return true; }
            register(p, a[0]); return true;
        }
        if (cmd.equals("login") && s instanceof Player p) { if (a.length != 1) p.sendMessage(msg("Использование: §e/login <пароль>")); else login(p, a[0]); return true; }
        if (cmd.equals("changepassword") && s instanceof Player p) {
            if (!logged(p)) { p.sendMessage(msg("Сначала войди в аккаунт.")); return true; }
            if (a.length != 2 || !a[0].equals(a[1]) || a[0].length() < 8 || a[0].length() > 64) { p.sendMessage(msg("Использование: §e/changepassword <новый> <повтор>, минимум 8 символов.")); return true; }
            String id = p.getUniqueId().toString(), newSalt = salt();
            try { users.set(id + ".salt", newSalt); users.set(id + ".hash", hash(a[0], Base64.getDecoder().decode(newSalt))); users.set(id + ".fails", 0); save(users, usersFile); p.sendMessage(msg("Пароль изменён.")); }
            catch (Exception ex) { p.sendMessage(msg("Не удалось сменить пароль.")); }
            return true;
        }
        if (cmd.equals("broadcast")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length == 0) { s.sendMessage(msg("Использование: §e/broadcast <сообщение>")); return true; }
            String text = String.join(" ", a).replaceAll("[\\r\\n\\x00-\\x1f]", " ");
            Bukkit.broadcastMessage("§6§l[ОБЪЯВЛЕНИЕ] §f" + text); getLogger().info("BROADCAST: " + text); return true;
        }
        if (cmd.equals("flyspeed")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            Player target; String raw;
            if (a.length == 1 && s instanceof Player p) { target = p; raw = a[0]; }
            else if (a.length == 2) { target = Bukkit.getPlayerExact(a[0]); raw = a[1]; }
            else { s.sendMessage(msg("Использование: §e/flyspeed <0.1–1.0> или /flyspeed <игрок> <0.1–1.0>")); return true; }
            if (target == null) { s.sendMessage(msg("Игрок не найден онлайн.")); return true; }
            try { float speed = Float.parseFloat(raw); if (speed < 0.1f || speed > 1.0f) throw new NumberFormatException(); target.setFlySpeed(speed); target.sendMessage(msg("Скорость полёта установлена: §e" + speed)); s.sendMessage(msg("Для " + target.getName() + " установлена скорость полёта " + speed + ".")); }
            catch (NumberFormatException ex) { s.sendMessage(msg("Скорость должна быть числом от 0.1 до 1.0.")); }
            return true;
        }
        if (cmd.equals("god") || cmd.equals("fly") || cmd.equals("invsee")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (cmd.equals("god") && s instanceof Player p) { if (god.remove(p.getUniqueId())) p.sendMessage(msg("Режим бога выключен.")); else { god.add(p.getUniqueId()); p.sendMessage(msg("Режим бога включён.")); } return true; }
            if (cmd.equals("fly") && s instanceof Player p) { boolean on = !p.getAllowFlight(); p.setAllowFlight(on); p.setFlying(on); p.sendMessage(msg("Полёт " + (on ? "включён." : "выключен."))); return true; }
            if (cmd.equals("invsee")) { if (a.length != 1) { s.sendMessage(msg("Использование: §e/invsee <игрок>")); return true; } Player t = Bukkit.getPlayerExact(a[0]); if (t == null) { s.sendMessage(msg("Игрок не найден или не в сети.")); return true; } if (s instanceof Player p) p.openInventory(t.getInventory()); else s.sendMessage(msg("Команда доступна в игре.")); return true; }
        }
        if (cmd.equals("report") && s instanceof Player p) {
            if (!logged(p)) { p.sendMessage(msg("Сначала войди в аккаунт.")); return true; }
            if (a.length < 2) { p.sendMessage(msg("Использование: §e/report <игрок> <причина>")); return true; }
            String target = a[0], reason = String.join(" ", Arrays.copyOfRange(a, 1, a.length)); int next = reports.getInt("next-id", 1); String key = String.valueOf(next);
            reports.set("next-id", next + 1); reports.set("items." + key + ".reporter", p.getName()); reports.set("items." + key + ".target", target); reports.set("items." + key + ".reason", reason); reports.set("items." + key + ".time", System.currentTimeMillis()); reports.set("items." + key + ".status", "Открыт"); save(reports, reportsFile);
            p.sendMessage(msg("Жалоба №" + key + " отправлена администрации.")); for (Player staff : Bukkit.getOnlinePlayers()) if (admin(staff)) staff.sendMessage(msg("§cНовая жалоба №" + key + " §fна §e" + target + "§f: " + reason)); return true;
        }
        if (cmd.equals("reports")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            ConfigurationSection sec = reports.getConfigurationSection("items"); int open = 0;
            if (sec != null) for (String key : sec.getKeys(false)) if ("Открыт".equals(reports.getString("items." + key + ".status"))) { open++; s.sendMessage("§e#" + key + " §f" + reports.getString("items." + key + ".reporter") + " → " + reports.getString("items." + key + ".target") + "§7: " + reports.getString("items." + key + ".reason")); }
            s.sendMessage(msg("Открытых жалоб: §e" + open)); return true;
        }
        if (cmd.equals("reportresolve")) { if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; } if (a.length != 1 || !reports.contains("items." + a[0])) { s.sendMessage(msg("Использование: §e/reportresolve <номер>")); return true; } reports.set("items." + a[0] + ".status", "Решена"); save(reports, reportsFile); s.sendMessage(msg("Жалоба №" + a[0] + " закрыта.")); return true; }
        if (cmd.equals("tmbalance")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length != 3 || !(a[0].equalsIgnoreCase("set") || a[0].equalsIgnoreCase("add"))) { s.sendMessage(msg("Использование: §e/tmbalance <set|add> <игрок> <TM>")); return true; }
            Player target = Bukkit.getPlayerExact(a[1]); if (target == null) { s.sendMessage(msg("Игрок должен быть онлайн.")); return true; }
            if(gameService==null) { s.sendMessage(msg("Игровая экономика ещё загружается.")); return true; }
            try {
                long amount=Long.parseLong(a[2]);
                if(amount<0L || amount>MAX_TM_BALANCE) throw new NumberFormatException();
                long desired=a[0].equalsIgnoreCase("set")?amount:EconomyPricePolicy.balanceAfter(getTMBalance(target.getUniqueId()),amount);
                if(desired<0L || desired>MAX_TM_BALANCE) throw new ArithmeticException("TM balance cap");
                String result=gameService.adminSetTMBalance(target,desired);
                if("SUCCESS".equals(result) || "UNCHANGED".equals(result)) {
                    s.sendMessage(msg("Баланс "+target.getName()+": "+getTMBalance(target.getUniqueId())+" TM. Запись внесена в историю TM."));
                    target.sendMessage(msg("Твой баланс TM изменён: §e"+getTMBalance(target.getUniqueId())+" TM."));
                } else if("PENDING".equals(result)) s.sendMessage(msg("Операция ожидает восстановления. Не повторяй команду до завершения восстановления."));
                else s.sendMessage(msg("Операция не выполнена: "+result));
            } catch(NumberFormatException | ArithmeticException ex) { s.sendMessage(msg("Некорректная сумма или переполнение баланса.")); }
            return true;
        }
        if (cmd.equals("mute")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length < 2) { s.sendMessage(msg("Использование: /mute <игрок> [минуты] <причина>")); return true; }
            OfflinePlayer target = Bukkit.getOfflinePlayer(a[0]);
            if (!target.hasPlayedBefore() && !target.isOnline()) { s.sendMessage(msg("Игрок не найден в истории сервера.")); return true; }
            int reasonIndex = 1; long until = 0L;
            try {
                long minutes = Long.parseLong(a[1]);
                if (minutes < 1 || minutes > 525600) throw new NumberFormatException();
                until = System.currentTimeMillis() + minutes * 60_000L; reasonIndex = 2;
            } catch (NumberFormatException ignored) {}
            if (a.length <= reasonIndex) { s.sendMessage(msg("Укажи причину мута.")); return true; }
            String reason = String.join(" ", Arrays.copyOfRange(a, reasonIndex, a.length));
            UUID id = target.getUniqueId();
            muteUntil.put(id, until);
            muted.set("players." + id + ".name", target.getName());
            muted.set("players." + id + ".until", until);
            muted.set("players." + id + ".reason", reason);
            save(muted, mutedFile);
            if (target.isOnline()) target.getPlayer().sendMessage(msg("Тебе запрещено писать в чат. Причина: " + reason));
            s.sendMessage(msg("Игрок " + target.getName() + " заглушён" + (until == 0L ? " навсегда." : " до " + new Date(until) + ".")));
            return true;
        }
        if (cmd.equals("unmute")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length != 1) { s.sendMessage(msg("Использование: /unmute <игрок>")); return true; }
            OfflinePlayer target = Bukkit.getOfflinePlayer(a[0]);
            UUID id = target.getUniqueId();
            muteUntil.remove(id); muted.set("players." + id, null); save(muted, mutedFile);
            if (target.isOnline()) target.getPlayer().sendMessage(msg("Мут снят."));
            s.sendMessage(msg("Мут снят для " + a[0] + "."));
            return true;
        }
        if (cmd.equals("unban") || cmd.equals("unban-ip")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length != 1) { s.sendMessage(msg("Использование: /" + cmd + " <ник или IP>")); return true; }
            BanList.Type type = cmd.equals("unban-ip") ? BanList.Type.IP : BanList.Type.NAME;
            Bukkit.getBanList(type).pardon(a[0]);
            s.sendMessage(msg("Блокировка снята: " + a[0] + "."));
            return true;
        }
        if (cmd.equals("banip")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length < 2 || !a[0].matches("[0-9a-fA-F:.]+") || (!a[0].contains(".") && !a[0].contains(":"))) {
                s.sendMessage(msg("Использование: /banip <IP> <причина>")); return true;
            }
            try {
                String ip = InetAddress.getByName(a[0]).getHostAddress();
                String reason = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
                Bukkit.getBanList(BanList.Type.IP).addBan(ip, reason, null, s.getName());
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (online.getAddress() != null && online.getAddress().getAddress().getHostAddress().equals(ip))
                        online.kickPlayer("Доступ запрещён: " + reason);
                }
                s.sendMessage(msg("IP заблокирован: " + ip));
            } catch (Exception ex) { s.sendMessage(msg("Некорректный IP-адрес.")); }
            return true;
        }
        if (cmd.equals("tmvoid")) { handleVoidCommand(s, a); return true; }
        if (cmd.equals("setspawn")) { handleSetSpawn(s, a); return true; }
        if (cmd.equals("setvoidheight")) { handleVoidHeight(s, a); return true; }
        if (cmd.equals("tmlevel")) { handleAdminLevel(s, a); return true; }
        if (cmd.equals("tmreset")) { handleAdminReset(s, a); return true; }
        if (cmd.equals("tmwater")) { handleWaterCommand(s, a); return true; }
        if (cmd.equals("tmcmd")) { handleCommandBlockGive(s, a); return true; }
        if (cmd.equals("tmdoor")) { handleDoorCommand(s, a); return true; }
        if (cmd.equals("donate")) {
            if (!(s instanceof Player p)) { s.sendMessage("Команда доступна в игре."); return true; }
            if (!logged(p)) { p.sendMessage(msg("Сначала войди в аккаунт.")); return true; }
            openDonateMenu(p); return true;
        }
        if (cmd.equals("adminpanel")) {
            if (!(s instanceof Player p) || !p.isOp()) { s.sendMessage(msg("Админ-панель доступна только OP.")); return true; }
            if (!logged(p)) { p.sendMessage(msg("Сначала войди в аккаунт.")); return true; }
            openAdminPanel(p); return true;
        }
        if (cmd.equals("tmfishroad") || cmd.equals("tmfinder") || cmd.equals("tmtool") || cmd.equals("tmgame") || cmd.equals("bur")) {
            if (!(s instanceof Player p)) { s.sendMessage("Команда доступна в игре."); return true; }
            if (gameService == null) { p.sendMessage(msg("Игровая система ещё не загружена.")); return true; }
            return gameService.handleCommand(p, cmd, a);
        }
        if(cmd.equals("tmeconomy")) { if(!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; } if(gameService==null) { s.sendMessage(msg("Экономика ещё загружается.")); return true; } return gameService.handleEconomyCommand(s,a); }
        if (cmd.equals("tmportal")) { handlePortalCommand(s, a); return true; }
        if (cmd.equals("tmgrant")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length!=4) { s.sendMessage(msg("Использование: /tmgrant <игрок> <шахта> <TM> <уровень>")); return true; }
            Player target=Bukkit.getPlayerExact(a[0]);
            if (target==null) { s.sendMessage(msg("Игрок должен быть онлайн.")); return true; }
            try {
                String mine=a[1].toLowerCase(Locale.ROOT);
                long balance=Long.parseLong(a[2]);
                int level=Integer.parseInt(a[3]);
                if (gameService==null || !gameService.adminGrant(target,mine,balance,level)) {
                    s.sendMessage(msg("Не удалось выдать прогресс. Проверь шахту, сумму, уровень и свободный слот."));
                } else {
                    s.sendMessage(msg("Игроку "+target.getName()+" выданы TM, уровень и доступ до шахты "+mine+"."));
                    target.sendMessage(msg("Администратор обновил твой прогресс TerraMine."));
                }
            } catch (NumberFormatException ex) { s.sendMessage(msg("TM и уровень должны быть целыми числами.")); }
            return true;
        }
        if (cmd.equals("menu")) { if (!(s instanceof Player p)) { s.sendMessage("Команда доступна в игре."); return true; } if (!logged(p)) { p.sendMessage(msg("Сначала войди в аккаунт.")); return true; }
            if (gameService==null) { p.sendMessage(msg("Меню пока загружается.")); return true; }
            gameService.openMainMenu(p); return true; }
        if (cmd.equals("tmimport")) { handleImportCommand(s, a); return true; }
        if (cmd.equals("tmgen")) { handleGenerateCommand(s, a); return true; }
        if (cmd.equals("tmadmininteract")) {
            if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return true; }
            if (a.length == 0 && label.equalsIgnoreCase("adminon")) a = new String[]{"on"};
            if (a.length != 1 || !(a[0].equalsIgnoreCase("on") || a[0].equalsIgnoreCase("off"))) { s.sendMessage(msg("Использование: /tmadmininteract on|off (или /adminon)")); return true; }
            adminInteractEnabled = a[0].equalsIgnoreCase("on");
            getConfig().set("spawn-protection.admin-interact-enabled", adminInteractEnabled); saveConfig();
            s.sendMessage(msg("Доступ операторов к взаимодействию в защищённой зоне: " + (adminInteractEnabled ? "§aВКЛ" : "§cВЫКЛ")));
            return true;
        }
        if (cmd.equals("ah")) { if (!(s instanceof Player p)) { s.sendMessage("Команда доступна в игре."); return true; } if (!logged(p)) { p.sendMessage(msg("Сначала войди в аккаунт.")); return true; } reconcileAhPurchases(p); openLostMenu(p, 0); return true; }
        if(cmd.equals("leaderboard")) { if(gameService==null) { s.sendMessage(msg("Игровая система ещё не загружена.")); return true; } return gameService.handleLeaderboardCommand(s,a); }
        if (cmd.equals("ahadmin")) { handleLostAdmin(s, a); return true; }
        return false;
    }

    private void handleImportCommand(CommandSender sender,String[] args) {
        if(!admin(sender)) { sender.sendMessage(msg("Недостаточно прав.")); return; }
        sender.sendMessage(msg("Legacy /tmimport отключён в R8: основной мир теперь устанавливается готовой картой Network. Для правок постройки используется отдельная проверенная схема импорта."));
        getLogger().warning("A user requested legacy /tmimport; no legacy implementation is included in R7 source.");
    }

    private void handleGenerateCommand(CommandSender sender,String[] args) {
        if(!admin(sender)) { sender.sendMessage(msg("Недостаточно прав.")); return; }
        sender.sendMessage(msg("Legacy /tmgen отключён в R8: генерация чанков не должна менять готовую карту Network."));
        getLogger().warning("A user requested legacy /tmgen; no legacy implementation is included in R7 source.");
    }

    private void handleLostAdmin(CommandSender sender,String[] args) {
        if(!admin(sender)) { sender.sendMessage(msg("Недостаточно прав.")); return; }
        sender.sendMessage(msg("/ah — личный список потерянных редких предметов. Лоты видит только их владелец; общей торговли между игроками нет."));
    }

    private boolean opOnly(CommandSender sender) {
        if (!(sender instanceof Player p) || !p.isOp()) {
            sender.sendMessage(msg("Команда доступна только оператору (OP) в игре."));
            return false;
        }
        return true;
    }

    private void handleVoidCommand(CommandSender sender, String[] args) {
        if (!opOnly(sender)) return;
        Player player = (Player) sender;
        if (args.length != 1 || !(args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("off"))) {
            player.sendMessage(msg("Использование: /tmvoid on|off")); return;
        }
        if (args[0].equalsIgnoreCase("on")) {
            voidMode.add(player.getUniqueId());
            player.setMetadata(VOID_METADATA_KEY, new FixedMetadataValue(this, true));
            player.sendMessage(msg("Режим пустоты включён. Автоматический возврат на спавн отключён; урон пустоты и обычная смерть остаются."));
        } else {
            voidMode.remove(player.getUniqueId());
            player.removeMetadata(VOID_METADATA_KEY, this);
            player.sendMessage(msg("Режим пустоты выключен. Автоматический возврат на спавн восстановлен."));
        }
    }

    private void handleSetSpawn(CommandSender sender,String[] args) {
        if(!admin(sender)) { sender.sendMessage(msg("Недостаточно прав.")); return; }
        if(!(sender instanceof Player player)) { sender.sendMessage(msg("Команда доступна в игре.")); return; }
        if(args.length!=0) { player.sendMessage(msg("Использование: /setspawn")); return; }
        Location location=player.getLocation();
        World world=location.getWorld();
        if(world==null) { player.sendMessage(msg("Не удалось определить мир.")); return; }
        int x=location.getBlockX(), y=location.getBlockY(), z=location.getBlockZ();
        if(y<=world.getMinHeight() || !world.getBlockAt(x,y,z).isPassable()
            || !world.getBlockAt(x,y+1,z).isPassable()
            || world.getBlockAt(x,y-1,z).isPassable()) {
            player.sendMessage(msg("Спавн не сохранён: встань на твёрдый блок так, чтобы два блока над ним были свободны."));
            return;
        }
        world.setSpawnLocation(x,y,z);
        world.save();
        getConfig().set("spawn-protection.world",world.getName());
        getConfig().set("spawn-protection.location", location.clone());
        getConfig().set("spawn-protection.spawn-initialized",true);
        saveConfig();
        player.sendMessage(msg("Точка спавна сохранена: §e"+world.getName()+" "+x+" "+y+" "+z+"§f. После рестарта координаты сохранятся."));
    }

    private void handleVoidHeight(CommandSender sender,String[] args) {
        sender.sendMessage(msg("Автовозврат из пустоты отключён. Порог больше не используется."));
    }
    
    private void handleAdminLevel(CommandSender sender,String[] args) {
        if(!admin(sender)) { sender.sendMessage(msg("Недостаточно прав.")); return; }
        if(args.length!=3 || !(args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("add"))) {
            sender.sendMessage(msg("Использование: /tmlevel <set|add> <игрок> <уровень>"));
            return;
        }
        Player target=Bukkit.getPlayerExact(args[1]);
        if(target==null) { sender.sendMessage(msg("Игрок должен быть онлайн.")); return; }
        if(gameService==null) { sender.sendMessage(msg("Игровая система ещё не загружена.")); return; }
        try {
            int amount=Integer.parseInt(args[2]);
            int next=args[0].equalsIgnoreCase("set")?amount:Math.addExact(gameService.adminLevel(target),amount);
            if(next<1 || next>10000 || amount<1 || amount>10000)
                throw new NumberFormatException();
            if(!gameService.adminSetLevel(target,next)) {
                sender.sendMessage(msg("Уровень не изменён. Проверь транзакции игрока и сохранение данных."));
                return;
            }
            sender.sendMessage(msg("Уровень игрока "+target.getName()+" установлен: §e"+next+"."));
            target.sendMessage(msg("Администратор установил твой уровень: §e"+next+"."));
        } catch(NumberFormatException | ArithmeticException ex) {
            sender.sendMessage(msg("Уровень должен быть целым числом от 1 до 10000."));
        }
    }

    private void handleAdminReset(CommandSender sender,String[] args) {
        if(!admin(sender)) { sender.sendMessage(msg("Недостаточно прав.")); return; }
        if(args.length!=2) {
            sender.sendMessage(msg("Использование: /tmreset <игрок> <locations|coins|levels>"));
            return;
        }
        Player target=Bukkit.getPlayerExact(args[0]);
        if(target==null) { sender.sendMessage(msg("Игрок должен быть онлайн.")); return; }
        String scope=args[1].toLowerCase(Locale.ROOT);
        try {
            switch(scope) {
                case "locations", "локации" -> {
                    if(gameService==null || !gameService.adminResetLocations(target)) {
                        sender.sendMessage(msg("Локации не сброшены. Проверь свободное место в инвентаре игрока."));
                        return;
                    }
                    sender.sendMessage(msg("Доступы и инструменты шахт сброшены до стартовой Земли для "+target.getName()+"."));
                    target.sendMessage(msg("Твои доступы к шахтам сброшены. Стартовый инструмент Земли восстановлен."));
                }
                case "coins", "монеты" -> {
                    setTMBalance(target.getUniqueId(),0L);
                    sender.sendMessage(msg("Баланс TM игрока "+target.getName()+" обнулён."));
                    target.sendMessage(msg("Твой баланс TM обнулён администрацией."));
                }
                case "levels", "уровни" -> {
                    if(gameService==null || !gameService.adminSetLevel(target,1)) {
                        sender.sendMessage(msg("Уровень не сброшен. Проверь транзакции и сохранение игрока."));
                        return;
                    }
                    sender.sendMessage(msg("Уровень игрока "+target.getName()+" сброшен до 1."));
                    target.sendMessage(msg("Твой игровой уровень сброшен до 1."));
                }
                default -> sender.sendMessage(msg("Раздел: locations, coins или levels."));
            }
        } catch(IOException ex) {
            getLogger().severe("Admin reset failed for "+target.getUniqueId()+": "+ex.getMessage());
            sender.sendMessage(msg("Не удалось сохранить сброс. Проверь журнал сервера."));
        }
    }

    private void handleWaterCommand(CommandSender sender, String[] args) {
        if (!opOnly(sender)) return;
        if (args.length != 4 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage(msg("Использование: /tmwater give <игрок> <БЛОК> <количество>")); return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) { sender.sendMessage(msg("Игрок не найден онлайн.")); return; }
        Material material = Material.matchMaterial(args[2]);
        if (material == null || !material.isBlock() || material.isAir() || material == Material.WATER || material == Material.LAVA) {
            sender.sendMessage(msg("Укажи существующий блок. Например: STONE_BUTTON.")); return;
        }
        // A real vanilla waterlogged block must expose the Waterlogged block-data
        // interface. Moss blocks/carpets do not in Minecraft 1.20.1; allowing them
        // here would replace the water with a solid block and create an air pocket.
        if (!(material.createBlockData() instanceof Waterlogged) && !isWaterDisplayMaterial(material)) {
            sender.sendMessage(msg("Блок " + material.name() + " не поддерживает Waterlogged в Minecraft 1.20.1. Выдача отменена: иначе вода исчезает и появляется воздушный карман. Поддерживаются блоки Waterlogged, а для декора в воде — MOSS_BLOCK и MOSS_CARPET."));
            return;
        }
        int amount;
        try { amount = Integer.parseInt(args[3]); if (amount < 1 || amount > 64) throw new NumberFormatException(); }
        catch (NumberFormatException ex) { sender.sendMessage(msg("Количество должно быть от 1 до 64.")); return; }
        ItemStack stack = new ItemStack(material, amount);
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(waterproofItemKey, PersistentDataType.BYTE, (byte) 1);
        if (isWaterDisplayMaterial(material)) {
            meta.setDisplayName("§b" + material.name() + " §7[§3TerraMine: подводный декор§7]");
            meta.setLore(List.of("§7Декоративный BlockDisplay", "§7Вода остаётся на месте", "§7Без коллизии; ЛКМ по воде — убрать"));
        } else {
            meta.setDisplayName("§b" + material.name() + " §7[§3TerraMine: Waterlogged§7]");
            meta.setLore(List.of("§7Специальный предмет TerraMine", "§7Метка NBT: waterproof_item", "§7Блок поддерживает Waterlogged"));
        }
        stack.setItemMeta(meta);
        Map<Integer, ItemStack> overflow = target.getInventory().addItem(stack);
        for (ItemStack extra : overflow.values()) target.getWorld().dropItemNaturally(target.getLocation(), extra);
        sender.sendMessage(msg("Выдано " + amount + " × " + material.name() + " игроку " + target.getName() + "."));
        target.sendMessage(msg(isWaterDisplayMaterial(material)
            ? "Ты получил подводный декоративный предмет: " + material.name() + " (без коллизии)."
            : "Ты получил Waterlogged-предмет: " + material.name() + "."));
    }

    private void handleCommandBlockGive(CommandSender sender, String[] args) {
        if (!opOnly(sender)) return;
        if ((args.length != 3 && args.length != 4) || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage(msg("Использование: /tmcmd give <игрок> <normal|chain|repeating> [количество]")); return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) { sender.sendMessage(msg("Игрок не найден онлайн.")); return; }
        if (!target.isOp()) { sender.sendMessage(msg("Командные блоки можно выдавать только игроку с OP.")); return; }
        Material material = switch (args[2].toLowerCase(Locale.ROOT)) {
            case "normal", "обычный" -> Material.COMMAND_BLOCK;
            case "chain", "цепной" -> Material.CHAIN_COMMAND_BLOCK;
            case "repeating", "повторяющийся", "повтор" -> Material.REPEATING_COMMAND_BLOCK;
            default -> null;
        };
        if (material == null) { sender.sendMessage(msg("Тип: normal, chain или repeating.")); return; }
        int amount;
        try { amount = Integer.parseInt(args.length > 3 ? args[3] : "1"); if (amount < 1 || amount > 64) throw new NumberFormatException(); }
        catch (NumberFormatException ex) { sender.sendMessage(msg("Количество должно быть от 1 до 64.")); return; }
        ItemStack commandBlockItem = new ItemStack(material, amount);
        ItemMeta commandBlockMeta = commandBlockItem.getItemMeta();
        commandBlockMeta.getPersistentDataContainer().set(commandBlockItemKey, PersistentDataType.BYTE, (byte) 1);
        commandBlockMeta.setDisplayName("§6" + material.name() + " §7[§cTerraMine OP§7]");
        commandBlockMeta.setLore(List.of("§7Выдано системой TerraMine", "§7NBT: terraminecore:command_block_item", "§cТолько для OP"));
        commandBlockItem.setItemMeta(commandBlockMeta);
        Map<Integer, ItemStack> overflow = target.getInventory().addItem(commandBlockItem);
        for (ItemStack extra : overflow.values()) target.getWorld().dropItemNaturally(target.getLocation(), extra);
        sender.sendMessage(msg("Выдано " + amount + " командных блоков типа " + args[2] + " игроку " + target.getName() + "."));
        target.sendMessage(msg("Тебе выданы командные блоки. Размещение в защищённом спавне по-прежнему запрещено."));
    }

    private ItemStack createDoorWand() {
        // Golden Hoe is intentionally used instead of GOLDEN_AXE: WorldLoader's
        // legacy /tmedit selector accepts any GOLDEN_AXE and would capture both tools.
        ItemStack item = new ItemStack(Material.GOLDEN_HOE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName("§6§lTerraMine • Door Wand");
        meta.setLore(List.of("§7Отдельный золотой инструмент дверных зон", "§eЛКМ по блоку: точка 1", "§eПКМ по блоку: точка 2", "§8Не заменяет /tmedit"));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(doorWandKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isDoorWand(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(doorWandKey, PersistentDataType.BYTE);
    }

    private void handleDoorCommand(CommandSender sender, String[] args) {
        if (!opOnly(sender)) return;
        Player player = (Player) sender;
        if (args.length == 0 || args[0].equalsIgnoreCase("wand")) {
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(createDoorWand());
            for (ItemStack extra : overflow.values()) player.getWorld().dropItemNaturally(player.getLocation(), extra);
            player.sendMessage(msg("Автоблокировка включена: обычные игроки не могут открывать двери, люки и калитки вне разрешённых зон. ЛКМ — точка 1, ПКМ — точка 2; затем /tmdoor allow <имя>."));
            return;
        }
        if (args[0].equalsIgnoreCase("allow") && args.length == 2) {
            String name = args[1].toLowerCase(Locale.ROOT);
            if (!name.matches("[a-z0-9_-]{1,32}")) { player.sendMessage(msg("Имя зоны: 1–32 символа a-z, 0-9, _ или -.")); return; }
            Location first = doorPos1.get(player.getUniqueId());
            Location second = doorPos2.get(player.getUniqueId());
            if (first == null || second == null) { player.sendMessage(msg("Сначала выбери обе точки инструментом /tmdoor.")); return; }
            if (first.getWorld() == null || second.getWorld() == null || !first.getWorld().equals(second.getWorld())) {
                player.sendMessage(msg("Обе точки должны находиться в одном мире.")); return;
            }
            String base = "zones." + name;
            doorZonesConfig.set(base + ".world", first.getWorld().getName());
            doorZonesConfig.set(base + ".min-x", Math.min(first.getBlockX(), second.getBlockX()));
            doorZonesConfig.set(base + ".max-x", Math.max(first.getBlockX(), second.getBlockX()));
            doorZonesConfig.set(base + ".min-y", Math.min(first.getBlockY(), second.getBlockY()));
            doorZonesConfig.set(base + ".max-y", Math.max(first.getBlockY(), second.getBlockY()));
            doorZonesConfig.set(base + ".min-z", Math.min(first.getBlockZ(), second.getBlockZ()));
            doorZonesConfig.set(base + ".max-z", Math.max(first.getBlockZ(), second.getBlockZ()));
            save(doorZonesConfig, doorZonesFile);
            player.sendMessage(msg("Зона дверей «" + name + "» сохранена в " + first.getWorld().getName() + ". Игрокам разрешено открывать/закрывать двери, люки и калитки только внутри этой зоны."));
            return;
        }
        if (args[0].equalsIgnoreCase("remove") && args.length == 2) {
            String name = args[1].toLowerCase(Locale.ROOT);
            if (!doorZonesConfig.contains("zones." + name)) { player.sendMessage(msg("Зона не найдена: " + name)); return; }
            doorZonesConfig.set("zones." + name, null); save(doorZonesConfig, doorZonesFile);
            player.sendMessage(msg("Зона дверей удалена: " + name)); return;
        }
        if (args[0].equalsIgnoreCase("list") && args.length == 1) {
            ConfigurationSection section = doorZonesConfig.getConfigurationSection("zones");
            if (section == null || section.getKeys(false).isEmpty()) { player.sendMessage(msg("Разрешённых зон дверей пока нет.")); return; }
            for (String name : section.getKeys(false)) player.sendMessage("§e" + name + " §7→ " + doorZonesConfig.getString("zones." + name + ".world", "?"));
            return;
        }
        player.sendMessage(msg("Использование: /tmdoor [wand] | allow <имя> | remove <имя> | list"));
    }

    private void loadDoorZones() {
        ConfigurationSection section = doorZonesConfig.getConfigurationSection("zones");
        if (section == null) return;
        for (String name : section.getKeys(false)) {
            String base = "zones." + name;
            String world = doorZonesConfig.getString(base + ".world", "");
            if (world.isBlank()) doorZonesConfig.set(base, null);
        }
    }

    private boolean isDoorBlock(Block block) {
        if (block == null || !(block.getBlockData() instanceof Openable)) return false;
        String material = block.getType().name();
        return material.endsWith("_DOOR") || material.endsWith("_TRAPDOOR") || material.endsWith("_FENCE_GATE");
    }

    private boolean isDoorZoneAllowed(Location location) {
        if (location == null || location.getWorld() == null) return false;
        ConfigurationSection section = doorZonesConfig.getConfigurationSection("zones");
        if (section == null) return false;
        for (String name : section.getKeys(false)) {
            String base = "zones." + name;
            if (!location.getWorld().getName().equalsIgnoreCase(doorZonesConfig.getString(base + ".world", ""))) continue;
            int x = location.getBlockX(), y = location.getBlockY(), z = location.getBlockZ();
            if (x >= doorZonesConfig.getInt(base + ".min-x") && x <= doorZonesConfig.getInt(base + ".max-x")
                && y >= doorZonesConfig.getInt(base + ".min-y") && y <= doorZonesConfig.getInt(base + ".max-y")
                && z >= doorZonesConfig.getInt(base + ".min-z") && z <= doorZonesConfig.getInt(base + ".max-z")) return true;
        }
        return false;
    }

    private String waterBlockKey(Location loc) {
        return loc.getWorld().getUID() + ":" + loc.getBlockX() + ":" + loc.getBlockY() + ":" + loc.getBlockZ();
    }

    private boolean isWaterproofItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(waterproofItemKey, PersistentDataType.BYTE);
    }

    // These two non-waterloggable blocks are offered only as visual underwater
    // decorations. The real water block remains in the world; the display entity
    // has no collision and does not displace water.
    private boolean isWaterDisplayMaterial(Material material) {
        return material == Material.MOSS_BLOCK || material == Material.MOSS_CARPET;
    }

    private void giveWaterDisplayItem(Player player, Material material) {
        ItemStack item = new ItemStack(material, 1);
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(waterproofItemKey, PersistentDataType.BYTE, (byte) 1);
        meta.setDisplayName("§b" + material.name() + " §7[§3TerraMine: декор под водой§7]");
        meta.setLore(List.of("§7Декоративный BlockDisplay", "§7Вода остаётся на месте", "§7Без коллизии: только визуальный декор"));
        item.setItemMeta(meta);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        for (ItemStack extra : overflow.values()) player.getWorld().dropItemNaturally(player.getLocation(), extra);
    }

    private void placeWaterDisplay(Player player, Block waterBlock, ItemStack held) {
        if (inProtectedSpawn(waterBlock.getLocation()) && !canAdminInteract(player)) {
            player.sendMessage(msg("В этой области установка декора запрещена защитой спавна."));
            return;
        }
        String key = waterBlockKey(waterBlock.getLocation());
        String base = "blocks." + key;
        if (waterDisplays.contains(base)) {
            String oldId = waterDisplays.getString(base + ".entity", "");
            Entity oldEntity = null;
            try { if (!oldId.isBlank()) oldEntity = Bukkit.getEntity(UUID.fromString(oldId)); }
            catch (IllegalArgumentException ignored) {}
            if (oldEntity == null) {
                for (Entity candidate : waterBlock.getChunk().getEntities()) {
                    String storedKey = candidate.getPersistentDataContainer().get(waterDisplayKey, PersistentDataType.STRING);
                    if (key.equals(storedKey)) { oldEntity = candidate; break; }
                }
            }
            if (oldEntity != null) {
                player.sendMessage(msg("В этой водной ячейке уже есть декоративный блок."));
                return;
            }
            // Clear stale bookkeeping if another plugin removed the display entity.
            waterDisplays.set(base, null);
        }
        Material material = held.getType();
        if (!isWaterDisplayMaterial(material)) return;
        BlockDisplay display = waterBlock.getWorld().spawn(waterBlock.getLocation(), BlockDisplay.class, entity -> {
            entity.setBlock(material.createBlockData());
            entity.setPersistent(true);
            entity.setInvulnerable(true);
            entity.setGravity(false);
            entity.setSilent(true);
            entity.getPersistentDataContainer().set(waterDisplayKey, PersistentDataType.STRING, key);
        });
        waterDisplays.set(base + ".world", waterBlock.getWorld().getName());
        waterDisplays.set(base + ".x", waterBlock.getX());
        waterDisplays.set(base + ".y", waterBlock.getY());
        waterDisplays.set(base + ".z", waterBlock.getZ());
        waterDisplays.set(base + ".material", material.name());
        waterDisplays.set(base + ".entity", display.getUniqueId().toString());
        save(waterDisplays, waterDisplaysFile);
        if (player.getGameMode() != GameMode.CREATIVE) {
            ItemStack mainHand = player.getInventory().getItemInMainHand();
            if (mainHand != null && mainHand.getType() == material && mainHand.getAmount() > 1) {
                mainHand.setAmount(mainHand.getAmount() - 1);
                player.getInventory().setItemInMainHand(mainHand);
            } else player.getInventory().setItemInMainHand(null);
        }
        player.playSound(waterBlock.getLocation(), org.bukkit.Sound.BLOCK_MOSS_PLACE, 0.8f, 1.0f);
        player.sendMessage(msg("Декор установлен под водой. Вода сохранена; блок декоративный и не имеет коллизии."));
    }

    private boolean removeWaterDisplay(Player player, Block waterBlock) {
        String key = waterBlockKey(waterBlock.getLocation());
        String base = "blocks." + key;
        if (!waterDisplays.contains(base)) return false;
        String materialName = waterDisplays.getString(base + ".material", "MOSS_BLOCK");
        String entityId = waterDisplays.getString(base + ".entity", "");
        Entity entity = null;
        try { if (!entityId.isBlank()) entity = Bukkit.getEntity(UUID.fromString(entityId)); }
        catch (IllegalArgumentException ignored) {}
        if (entity == null) {
            for (Entity candidate : waterBlock.getChunk().getEntities()) {
                String storedKey = candidate.getPersistentDataContainer().get(waterDisplayKey, PersistentDataType.STRING);
                if (key.equals(storedKey)) { entity = candidate; break; }
            }
        }
        if (entity != null) entity.remove();
        waterDisplays.set(base, null);
        save(waterDisplays, waterDisplaysFile);
        Material material = Material.matchMaterial(materialName);
        if (material != null && isWaterDisplayMaterial(material)) giveWaterDisplayItem(player, material);
        player.playSound(waterBlock.getLocation(), org.bukkit.Sound.BLOCK_MOSS_BREAK, 0.8f, 1.0f);
        player.sendMessage(msg("Подводный декор убран. Предмет возвращён."));
        return true;
    }

    private ItemStack createPortalWand() {
        ItemStack item=new ItemStack(Material.GOLDEN_AXE);
        ItemMeta meta=item.getItemMeta();
        meta.setDisplayName("§b§lTerraMine • Portal Wand");
        meta.setLore(List.of("§7Выделение зоны портала","§eЛКМ по блоку: первая точка","§eПКМ по блоку: вторая точка","§7Затем /tmportal bind <мир> <x> <y> <z>","§8Обратный вход настраивается автоматически"));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(portalWandKey,PersistentDataType.BYTE,(byte)1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isPortalWand(ItemStack item) {
        return item!=null && item.hasItemMeta()
            && item.getItemMeta().getPersistentDataContainer().has(portalWandKey,PersistentDataType.BYTE);
    }

    private void handlePortalCommand(CommandSender s, String[] a) {
        if (!admin(s)) { s.sendMessage(msg("Недостаточно прав.")); return; }
        if (a.length==0) {
            s.sendMessage(msg("/tmportal wand <шахта> — выдать топор выделения"));
            s.sendMessage(msg("ЛКМ/ПКМ — две точки; /tmportal bind <мир> <x> <y> <z> — назначение и обратный вход"));
            s.sendMessage(msg("Дополнительно: /tmportal set <id> <мир> <x> <y> <z> | delete <id> | list"));
            return;
        }
        if (a[0].equalsIgnoreCase("wand") && a.length==2) {
            if (!(s instanceof Player p)) { s.sendMessage(msg("Инструмент доступен только в игре.")); return; }
            String id=a[1].toLowerCase(Locale.ROOT);
            if (!Set.of("earth","stone","depths","logging","wool","hoe","fishing").contains(id)) {
                p.sendMessage(msg("Неизвестная шахта. Допустимо: earth, stone, depths, logging, wool, hoe, fishing."));
                return;
            }
            portalSelection.put(p.getUniqueId(),id);
            Map<Integer,ItemStack> overflow=p.getInventory().addItem(createPortalWand());
            for(ItemStack extra:overflow.values()) p.getWorld().dropItemNaturally(p.getLocation(),extra);
            p.sendMessage(msg("Portal Wand выдан для «"+id+"». ЛКМ/ПКМ по блокам — две точки зоны."));
            return;
        }
        if (a[0].equalsIgnoreCase("bind") && a.length==5) {
            if (!(s instanceof Player p)) { s.sendMessage(msg("Команда доступна в игре.")); return; }
            String id=portalSelection.get(p.getUniqueId());
            Location first=portalPos1.get(p.getUniqueId()),second=portalPos2.get(p.getUniqueId());
            if (id==null || first==null || second==null) { p.sendMessage(msg("Сначала выполни /tmportal wand <шахта> и выдели обе точки.")); return; }
            if (first.getWorld()==null || second.getWorld()==null || !first.getWorld().equals(second.getWorld())) {
                p.sendMessage(msg("Обе точки зоны портала должны быть в одном мире.")); return;
            }
            World destination=Bukkit.getWorld(a[1]);
            if(destination==null) { p.sendMessage(msg("Мир назначения не загружен.")); return; }
            try {
                double x=Double.parseDouble(a[2]),y=Double.parseDouble(a[3]),z=Double.parseDouble(a[4]);
                if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)) throw new NumberFormatException();
                String base="portals."+id;
                int minX=Math.min(first.getBlockX(),second.getBlockX()),maxX=Math.max(first.getBlockX(),second.getBlockX());
                int minY=Math.min(first.getBlockY(),second.getBlockY()),maxY=Math.max(first.getBlockY(),second.getBlockY());
                int minZ=Math.min(first.getBlockZ(),second.getBlockZ()),maxZ=Math.max(first.getBlockZ(),second.getBlockZ());
                double backX=(minX+maxX)/2.0+0.5,backY=minY+1.0,backZ=(minZ+maxZ)/2.0+0.5;
                getConfig().set(base+".source-world",first.getWorld().getName());
                getConfig().set(base+".source-min-x",minX); getConfig().set(base+".source-max-x",maxX);
                getConfig().set(base+".source-min-y",minY); getConfig().set(base+".source-max-y",maxY);
                getConfig().set(base+".source-min-z",minZ); getConfig().set(base+".source-max-z",maxZ);
                getConfig().set(base+".target-world",destination.getName());
                getConfig().set(base+".target-x",x); getConfig().set(base+".target-y",y); getConfig().set(base+".target-z",z);
                getConfig().set(base+".requires-pass",id);
                String back="portals."+id+"_return";
                getConfig().set(back+".source-world",destination.getName());
                getConfig().set(back+".source-min-x",Math.floor(x)-1); getConfig().set(back+".source-max-x",Math.floor(x)+1);
                getConfig().set(back+".source-min-y",Math.floor(y)-1); getConfig().set(back+".source-max-y",Math.floor(y)+3);
                getConfig().set(back+".source-min-z",Math.floor(z)-1); getConfig().set(back+".source-max-z",Math.floor(z)+1);
                getConfig().set(back+".target-world",first.getWorld().getName());
                getConfig().set(back+".target-x",backX); getConfig().set(back+".target-y",backY); getConfig().set(back+".target-z",backZ);
                getConfig().set(back+".requires-pass",id);
                saveConfig();
                portalPos1.remove(p.getUniqueId()); portalPos2.remove(p.getUniqueId()); portalSelection.remove(p.getUniqueId());
                p.sendMessage(msg("Портал «"+id+"» и обратный «"+id+"_return» сохранены. Проходка проверяется в обоих направлениях."));
            } catch(NumberFormatException ex) { p.sendMessage(msg("Координаты назначения должны быть конечными числами.")); }
            return;
        }
        if (a[0].equalsIgnoreCase("set") && a.length==6) {
            if (!(s instanceof Player p)) { s.sendMessage(msg("Команда доступна в игре.")); return; }
            World destination=Bukkit.getWorld(a[2]);
            if(destination==null) { s.sendMessage(msg("Мир назначения не загружен.")); return; }
            try {
                String id=a[1].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]","");
                if(id.isBlank()) throw new IllegalArgumentException();
                double x=Double.parseDouble(a[3]),y=Double.parseDouble(a[4]),z=Double.parseDouble(a[5]);
                if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)) throw new NumberFormatException();
                Location src=p.getLocation(); String base="portals."+id;
                getConfig().set(base+".source-world",src.getWorld().getName());
                getConfig().set(base+".source-x",src.getX()); getConfig().set(base+".source-y",src.getY()); getConfig().set(base+".source-z",src.getZ());
                getConfig().set(base+".target-world",destination.getName());
                getConfig().set(base+".target-x",x); getConfig().set(base+".target-y",y); getConfig().set(base+".target-z",z);
                getConfig().set(base+".radius",1.8); getConfig().set(base+".requires-pass",id); saveConfig();
                s.sendMessage(msg("Точечный портал «"+id+"» сохранён с проверкой проходки."));
            } catch(Exception ex) { s.sendMessage(msg("Неверные координаты или ID портала.")); }
            return;
        }
        if (a[0].equalsIgnoreCase("delete") && a.length==2) {
            getConfig().set("portals."+a[1],null);
            getConfig().set("portals."+a[1]+"_return",null);
            saveConfig(); s.sendMessage(msg("Портал и обратный выход удалены.")); return;
        }
        if (a[0].equalsIgnoreCase("list")) {
            ConfigurationSection sec=getConfig().getConfigurationSection("portals");
            if(sec==null || sec.getKeys(false).isEmpty()) { s.sendMessage(msg("Порталов пока нет.")); return; }
            for(String id:sec.getKeys(false)) s.sendMessage("§e"+id+" §7→ "+getConfig().getString("portals."+id+".target-world"));
            return;
        }
        s.sendMessage(msg("Использование: /tmportal wand <шахта> | bind <мир> <x> <y> <z> | set|delete|list"));
    }

    @EventHandler public void onPortalMove(PlayerMoveEvent e) {
        Player p=e.getPlayer();
        if(!logged(p) || e.getTo()==null) return;
        if(e.getFrom().getBlockX()==e.getTo().getBlockX() && e.getFrom().getBlockY()==e.getTo().getBlockY()
            && e.getFrom().getBlockZ()==e.getTo().getBlockZ()) return;
        if(portalCooldown.getOrDefault(p.getUniqueId(),0L)>System.currentTimeMillis()) return;
        ConfigurationSection sec=getConfig().getConfigurationSection("portals");
        if(sec==null) return;
        Location at=e.getTo();
        for(String id:sec.getKeys(false)) {
            String base="portals."+id;
            boolean dynamicFishingReturn=id.equalsIgnoreCase("fishing_return")
                && getConfig().getBoolean("fishing.entry.auto-teleport",true);
            if(!dynamicFishingReturn && !at.getWorld().getName().equals(getConfig().getString(base+".source-world",""))) continue;
            boolean inside;
            if(getConfig().contains(base+".source-min-x")) {
                inside=at.getBlockX()>=getConfig().getInt(base+".source-min-x")
                    && at.getBlockX()<=getConfig().getInt(base+".source-max-x")
                    && at.getBlockY()>=getConfig().getInt(base+".source-min-y")
                    && at.getBlockY()<=getConfig().getInt(base+".source-max-y")
                    && at.getBlockZ()>=getConfig().getInt(base+".source-min-z")
                    && at.getBlockZ()<=getConfig().getInt(base+".source-max-z");
            } else {
                double x=getConfig().getDouble(base+".source-x"),y=getConfig().getDouble(base+".source-y"),z=getConfig().getDouble(base+".source-z");
                double radius=getConfig().getDouble(base+".radius",1.8);
                inside=Math.abs(at.getX()-x)<=radius && Math.abs(at.getY()-y)<=3 && Math.abs(at.getZ()-z)<=radius;
            }
            if(dynamicFishingReturn) {
                String fishingWorldName=getConfig().getString("fishing.entry.world","world");
                World fishingWorld=Bukkit.getWorld(fishingWorldName);
                Location fishingLanding=fishingWorld==null?null:new Location(fishingWorld,
                    getConfig().getDouble("fishing.entry.x",289.5),
                    getConfig().getDouble("fishing.entry.y",110.0),
                    getConfig().getDouble("fishing.entry.z",6.5));
                inside=fishingLanding!=null && gameService!=null
                    && gameService.isSafeFishingLanding(fishingLanding)
                    && FishingAccessPolicy.isReturnTrigger(at.getWorld().equals(fishingWorld),
                        at.getX()-fishingLanding.getX(),at.getY()-fishingLanding.getY(),
                        at.getZ()-fishingLanding.getZ());
            }
            if(!inside) continue;
            String required=getConfig().getString(base+".requires-pass",id);
            if(gameService==null || !gameService.canUsePortal(p,required)) {
                portalCooldown.put(p.getUniqueId(),System.currentTimeMillis()+1500L);
                p.sendMessage(msg("Для этой шахты нужна соответствующая проходка."));
                return;
            }
            World destination=Bukkit.getWorld(getConfig().getString(base+".target-world",""));
            if(destination==null) { p.sendMessage(msg("Мир портала временно недоступен.")); return; }
            Location dest=new Location(destination,getConfig().getDouble(base+".target-x"),
                getConfig().getDouble(base+".target-y"),getConfig().getDouble(base+".target-z"));
            if(id.equalsIgnoreCase("fishing") && getConfig().getBoolean("fishing.entry.auto-teleport",true)) {
                String fishingWorldName=getConfig().getString("fishing.entry.world","world");
                World fishingWorld=Bukkit.getWorld(fishingWorldName);
                if(fishingWorld==null) {
                    p.sendMessage(msg("Мир для входа в шахту «Рыбалка» не загружен: "+fishingWorldName));
                    return;
                }
                Location fishingLanding=new Location(fishingWorld,
                    getConfig().getDouble("fishing.entry.x",289.5),
                    getConfig().getDouble("fishing.entry.y",110.0),
                    getConfig().getDouble("fishing.entry.z",6.5),
                    (float)getConfig().getDouble("fishing.entry.yaw",90.0),
                    (float)getConfig().getDouble("fishing.entry.pitch",0.0));
                if(gameService==null || !gameService.isSafeFishingLanding(fishingLanding)) {
                    p.sendMessage(msg("Безопасная точка входа в рыбалку не настроена или занята. OP: встань на сухую площадку шахты «Рыбалка» и выполни /tmfishroad setspawn."));
                    return;
                }
                dest=fishingLanding;
            }
            portalCooldown.put(p.getUniqueId(),System.currentTimeMillis()+2500L);
            p.teleport(dest);
            p.sendMessage(msg(id.equalsIgnoreCase("fishing")?"Перемещение прямо в рыболовную зону.":"Перемещение через портал: §e"+id));
            return;
        }
    }


    private static class DonateMenuHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private static class DonateConfirmHolder implements InventoryHolder {
        final String rank;
        final String url;
        DonateConfirmHolder(String rank,String url) { this.rank=rank; this.url=url; }
        @Override public Inventory getInventory() { return null; }
    }

    private void openDonateMenu(Player player) {
        Inventory inv=Bukkit.createInventory(new DonateMenuHolder(),54,"§6TerraMine • Привилегии");
        Material[] icons={Material.WHITE_DYE,Material.IRON_INGOT,Material.GOLD_INGOT,Material.DIAMOND,
            Material.BLACK_DYE,Material.AMETHYST_SHARD,Material.ECHO_SHARD,Material.NETHER_STAR};
        String[] ranks={"Медный","Железный","Золотой","Алмазный","Обсидиан","Кристалл","Титан","Терра"};
        int[] slots={10,12,14,16,19,21,23,25};
        boolean configured=getConfig().getString("donate.url","").matches("^https?://.+");
        for(int i=0;i<ranks.length;i++) {
            inv.setItem(slots[i],menuItem(icons[i],"§6"+ranks[i],List.of(
                "§7Привилегия TerraMine",
                "§eНажми для подтверждения перехода",
                configured?"§aСайт настроен":"§cСайт ещё не подключён"
            )));
        }
        inv.setItem(49,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        player.openInventory(inv);
    }

    private void openDonateConfirm(Player player,String rank) {
        String url=getConfig().getString("donate.url","").trim();
        Inventory inv=Bukkit.createInventory(new DonateConfirmHolder(rank,url),27,"§6Подтверждение перехода");
        inv.setItem(11,menuItem(Material.LIME_WOOL,"§aДа, перейти на сайт",List.of("§7Привилегия: §f"+rank,"§7Браузер спросит подтверждение открытия ссылки.")));
        inv.setItem(13,menuItem(Material.GOLD_INGOT,"§6"+rank,List.of("§7Покупка не происходит в Minecraft.","§7Проверь условия на сайте перед оплатой.")));
        inv.setItem(15,menuItem(Material.RED_WOOL,"§cНет, вернуться",List.of()));
        player.openInventory(inv);
    }

    @EventHandler public void onDonateMenuClick(InventoryClickEvent event) {
        InventoryHolder holder=event.getView().getTopInventory().getHolder();
        if (!(holder instanceof DonateMenuHolder) && !(holder instanceof DonateConfirmHolder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player) || !logged(player)) return;
        int slot=event.getRawSlot();
        if(holder instanceof DonateMenuHolder) {
            if(slot==49) { player.closeInventory(); return; }
            String[] ranks={"Медный","Железный","Золотой","Алмазный","Обсидиан","Кристалл","Титан","Терра"};
            int[] slots={10,12,14,16,19,21,23,25};
            for(int i=0;i<slots.length;i++) if(slot==slots[i]) { openDonateConfirm(player,ranks[i]); return; }
        } else if(holder instanceof DonateConfirmHolder confirm) {
            if(slot==15) { openDonateMenu(player); return; }
            if(slot==11) {
                if(confirm.url==null || !(confirm.url.startsWith("https://") || confirm.url.startsWith("http://"))) {
                    player.sendMessage(msg("Сайт доната ещё не настроен. Оплата отключена."));
                    return;
                }
                player.closeInventory();
                player.sendMessage(Component.text("TerraMine Support: открыть страницу привилегий — ")
                    .append(Component.text("перейти на сайт").color(NamedTextColor.GOLD)
                    .clickEvent(ClickEvent.openUrl(confirm.url))));
            }
        }
    }

    private static class AdminPanelHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    private void openAdminPanel(Player player) {
        if(!player.isOp()) { player.sendMessage(msg("Админ-панель доступна только OP.")); return; }
        Inventory inv=Bukkit.createInventory(new AdminPanelHolder(),54,"§6TerraMine • Админ-панель");
        fillAdminPanelFrame(inv);
        inv.setItem(4,menuItem(Material.NETHER_STAR,"§6§lTERRAMINE • АДМИНИСТРИРОВАНИЕ",List.of(
            "§7Только OP • изменения применяются сразу",
            "§8Личные ресурсы/уровни изменяются через отдельный ввод."
        )));
        inv.setItem(10,menuItem(Material.FIREWORK_STAR,"§6Портальная палочка",List.of(
            "§7Выдать инструмент выделения зоны",
            "§e/tmportal wand <шахта>"
        )));
        inv.setItem(12,menuItem(Material.END_PORTAL_FRAME,"§aНастроенные порталы",List.of(
            "§7Просмотреть список и назначения",
            "§e/tmportal list"
        )));
        inv.setItem(14,menuItem(Material.COMPARATOR,"§bСостояние карты",List.of(
            "§7Проверить карту и миры",
            "§e/tmworld status"
        )));
        inv.setItem(16,menuItem(Material.IRON_INGOT,"§6Дверные зоны",List.of(
            "§7Палочка дверей и список зон",
            "§e/tmdoor wand /tmdoor list"
        )));
        inv.setItem(19,menuItem(Material.EXPERIENCE_BOTTLE,"§aВыдать себе уровни",List.of(
            "§7Введи количество уровней в чат",
            "§eУвеличит текущий уровень"
        )));
        inv.setItem(21,menuItem(Material.GOLD_NUGGET,"§6Выдать себе TM",List.of(
            "§7Введи сумму TM в чат",
            "§eМонеты будут добавлены к балансу"
        )));
        inv.setItem(23,menuItem(Material.BLACK_DYE,"§cОбнулить свои локации",List.of(
            "§7Оставить Землю и стартовую лопату",
            "§8Баланс и уровень не изменятся"
        )));
        inv.setItem(25,menuItem(Material.RED_DYE,"§cОбнулить свои TM",List.of(
            "§7Установить баланс в 0",
            "§8Уровень и проходки не изменятся"
        )));
        inv.setItem(28,menuItem(Material.LAPIS_LAZULI,"§cОбнулить свой уровень",List.of(
            "§7Установить уровень 1 и 0 EXP",
            "§8Монеты и проходки не изменятся"
        )));
        inv.setItem(30,menuItem(Material.FIREWORK_STAR,"§bУстановить спавн",List.of(
            "§7Сохраняет точную безопасную точку под ногами",
            "§e/setspawn"
        )));
        inv.setItem(32,menuItem(Material.REDSTONE,"§eВзаимодействие в спавне",List.of(
            "§7Сейчас: "+(adminInteractEnabled?"§aВКЛ":"§cВЫКЛ"),
            "§eНажми для переключения"
        )));
        inv.setItem(34,menuItem(Material.GOLDEN_HELMET,"§6Таблица лидеров",List.of(
            "§7Открыть таблицу",
            "§e/leaderboard reset <ник> <тип>"
        )));
        inv.setItem(37,menuItem(Material.NETHER_STAR,"§eРежим бога",List.of("§7Переключить /god")));
        inv.setItem(39,menuItem(Material.CLOCK,"§bПолёт",List.of("§7Переключить /fly")));
        inv.setItem(41,menuItem(Material.PRISMARINE_SHARD,"§bВодостойкий декор",List.of(
            "§7Отдельная выдача декора через /tmwater"
        )));
        inv.setItem(42,menuItem(Material.GOLD_INGOT,"§6Экономика TM",List.of("§7Цены, уровни, регенерация","§e/tmeconomy status")));
        inv.setItem(44,menuItem(Material.COBBLESTONE,"§bВероятности блоков",List.of("§7Весовая замена при регенерации","§e/tmeconomy blocks list")));
        inv.setItem(43,menuItem(Material.PAPER,"§7Автовозврат VOID выключен",List.of(
            "§7При падении нет принудительной телепортации"
        )));
        inv.setItem(49,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        player.openInventory(inv);
    }

    private void fillAdminPanelFrame(Inventory inv) {
        ItemStack dark=new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta darkMeta=dark.getItemMeta(); darkMeta.setDisplayName("§8 "); dark.setItemMeta(darkMeta);
        ItemStack gold=new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta goldMeta=gold.getItemMeta(); goldMeta.setDisplayName("§6 "); gold.setItemMeta(goldMeta);
        for(int slot=0;slot<9;slot++) inv.setItem(slot,dark);
        for(int slot=45;slot<54;slot++) inv.setItem(slot,dark);
        for(int row=1;row<5;row++) { inv.setItem(row*9,dark); inv.setItem(row*9+8,dark); }
        inv.setItem(1,gold); inv.setItem(7,gold); inv.setItem(9,gold); inv.setItem(17,gold);
        inv.setItem(36,gold); inv.setItem(44,gold);
    }

    public void requestEconomyInput(Player player,String commandPrefix,String prompt) {
        if(player==null || !player.isOnline() || !player.isOp() || !player.hasPermission("terramine.admin")) return;
        pendingAdminInput.put(player.getUniqueId(),"economy_command|"+commandPrefix);
        player.closeInventory();
        player.sendMessage(msg(prompt+" Напиши cancel для отмены."));
    }

    private void askForZoneName(Player player, String action) {
        pendingAdminInput.put(player.getUniqueId(), action);
        player.closeInventory();
        player.sendMessage(msg(action.equals("zone_allow")
            ? "Введи имя зоны для /tmzone allow. Напиши cancel для отмены."
            : "Введи имя зоны для /tmzone remove. Напиши cancel для отмены."));
    }

    @EventHandler public void onAdminPanelClick(InventoryClickEvent event) {
        if(!(event.getView().getTopInventory().getHolder() instanceof AdminPanelHolder)) return;
        event.setCancelled(true);
        if(!(event.getWhoClicked() instanceof Player player)) return;
        if(!player.isOp()) { player.closeInventory(); player.sendMessage(msg("OP-права не обнаружены. Панель закрыта.")); return; }
        int slot=event.getRawSlot();
        switch(slot) {
            case 10 -> { player.closeInventory(); player.performCommand("tmportal wand earth"); }
            case 12 -> { player.closeInventory(); player.performCommand("tmportal list"); }
            case 14 -> { player.closeInventory(); player.performCommand("tmworld status"); }
            case 16 -> { player.closeInventory(); player.performCommand("tmdoor wand"); }
            case 19 -> {
                pendingAdminInput.put(player.getUniqueId(),"give_level_self");
                player.closeInventory();
                player.sendMessage(msg("Введи в чат число уровней для добавления (1–10000). cancel — отмена."));
            }
            case 21 -> {
                pendingAdminInput.put(player.getUniqueId(),"give_coins_self");
                player.closeInventory();
                player.sendMessage(msg("Введи сумму TM для добавления (1–9000000000000000). cancel — отмена."));
            }
            case 23 -> { player.closeInventory(); player.performCommand("tmreset "+player.getName()+" locations"); }
            case 25 -> { player.closeInventory(); player.performCommand("tmreset "+player.getName()+" coins"); }
            case 28 -> { player.closeInventory(); player.performCommand("tmreset "+player.getName()+" levels"); }
            case 30 -> { player.closeInventory(); player.performCommand("setspawn"); }
            case 32 -> { player.closeInventory(); player.performCommand("tmadmininteract "+(adminInteractEnabled?"off":"on")); }
            case 34 -> { player.closeInventory(); if(gameService!=null) gameService.openLeaderboardMenu(player); }
            case 37 -> { player.closeInventory(); player.performCommand("god"); }
            case 39 -> { player.closeInventory(); player.performCommand("fly"); }
            case 41 -> { player.closeInventory(); player.performCommand("tmwater give "+player.getName()+" STONE_BUTTON 8"); }
            case 42 -> { player.closeInventory(); if(gameService!=null) gameService.openEconomyAdminPanel(player); }
            case 44 -> { player.closeInventory(); if(gameService!=null) gameService.openBlockWeightsAdminPanel(player); }
            case 43 -> { player.closeInventory(); player.sendMessage(msg("Автовозврат из пустоты отключён.")); }
            case 49 -> player.closeInventory();
            default -> { }
        }
    }

    private static class LostMenuHolder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }
    private ItemStack menuItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        meta.setLore(lore);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES, org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS, org.bukkit.inventory.ItemFlag.HIDE_UNBREAKABLE);
        int model=MenuItemModels.customModelData(material,name);
        if(model>0) meta.setCustomModelData(model);
        item.setItemMeta(meta);
        return item;
    }
    private List<String> lostIds(UUID player) {
        ConfigurationSection sec = lost.getConfigurationSection(player + ".items"); if (sec == null) return new ArrayList<>();
        return sec.getKeys(false).stream().sorted(Comparator.comparingLong(id -> lost.getLong(player + ".items." + id + ".created"))).toList();
    }
    private void openLostMenu(Player p,int requestedPage) {
        List<String> ids=lostIds(p.getUniqueId());
        final int[] lotSlots={10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34};
        int pages=Math.max(1,(ids.size()+lotSlots.length-1)/lotSlots.length);
        int page=Math.max(0,Math.min(requestedPage,pages-1));
        lostPage.put(p.getUniqueId(),page);
        Inventory inv=Bukkit.createInventory(new LostMenuHolder(),54,"§6TerraMine • Аукцион");
        ItemStack dark=menuItem(Material.BLACK_STAINED_GLASS_PANE,"§8 ",List.of());
        ItemStack accent=menuItem(Material.PURPLE_STAINED_GLASS_PANE,"§5 ",List.of());
        for(int slot=0;slot<9;slot++){inv.setItem(slot,dark);inv.setItem(45+slot,dark);}
        for(int row=1;row<5;row++){inv.setItem(row*9,dark);inv.setItem(row*9+8,dark);}
        inv.setItem(1,accent);inv.setItem(7,accent);inv.setItem(9,accent);inv.setItem(17,accent);
        inv.setItem(4,menuItem(Material.GOLD_INGOT,"§6§lЛИЧНЫЕ ЛОТЫ",List.of(
            "§7Только твои предметы, не попавшие",
            "§7в склад и инвентарь.",
            "§8Это не общий рынок: другие игроки лоты не видят."
        )));
        String selected=selectedLost.get(p.getUniqueId());
        if(selected==null || !lost.contains(p.getUniqueId()+".items."+selected))
            selected=ids.isEmpty()?null:ids.get(Math.min(page*lotSlots.length,ids.size()-1));
        for(int i=0;i<lotSlots.length;i++) {
            int idx=page*lotSlots.length+i;
            if(idx>=ids.size()) break;
            String id=ids.get(idx),base=p.getUniqueId()+".items."+id;
            ItemStack stack=lost.getItemStack(base+".stack");
            if(stack==null || stack.getType().isAir()) continue;
            long total=calculateAhTotalPrice(lost.getLong(base+".base-price",0L),stack);
            ItemStack shown=stack.clone();
            ItemMeta meta=shown.getItemMeta();
            boolean isSelected=id.equals(selected);
            meta.setDisplayName((isSelected?"§d◆ ":"§f")+niceMaterial(stack.getType()));
            List<String> lore=new ArrayList<>();
            lore.add("§7Количество: §e"+stack.getAmount()+" шт.");
            lore.add("§6Цена: §e"+(total>0?String.format(Locale.US,"%,d",total)+" TM":"недоступно"));
            lore.add(isSelected?"§dВыбранный лот":"§eНажми, чтобы выбрать");
            meta.setLore(lore);
            shown.setItemMeta(meta);
            inv.setItem(lotSlots[i],shown);
        }
        if(selected!=null) {
            selectedLost.put(p.getUniqueId(),selected);
            inv.setItem(49,menuItem(Material.LIME_STAINED_GLASS_PANE,"§aВыкупить выбранный лот",List.of(
                "§7Выбран: §f"+niceMaterial(Optional.ofNullable(lost.getItemStack(p.getUniqueId()+".items."+selected+".stack"))
                    .map(ItemStack::getType).orElse(Material.BARRIER)),
                "§eНажми для подтверждения выкупа."
            )));
        } else {
            selectedLost.remove(p.getUniqueId());
            inv.setItem(49,menuItem(Material.GRAY_STAINED_GLASS_PANE,"§8Выбери предмет",List.of(
                "§7Пока нет доступных личных лотов."
            )));
        }
        inv.setItem(45,menuItem(Material.ARROW,"§eНазад",List.of("§7Предыдущая страница")));
        inv.setItem(46,menuItem(Material.PAPER,"§7Страница "+(page+1)+"/"+pages,List.of("§7Лотов: "+ids.size())));
        inv.setItem(47,menuItem(Material.GOLD_NUGGET,"§6Баланс TM",List.of(
            "§e"+String.format(Locale.US,"%,d",balances.getLong(p.getUniqueId().toString(),0))+" TM"
        )));
        inv.setItem(48,menuItem(Material.BARRIER,"§cЗакрыть",List.of()));
        if(page<pages-1) inv.setItem(51,menuItem(Material.ARROW,"§eВперёд",List.of("§7Следующая страница")));
        inv.setItem(53,menuItem(Material.ENDER_CHEST,"§bДоставка лота",List.of(
            "§7Цена каждого лота указана на его иконке.",
            "§7Выкуп возвращает предмет на склад,",
            "§7а при нехватке места — в инвентарь."
        )));
        p.openInventory(inv);
    }
    private int slotForLostIndex(int i) {
        int row=i/7,col=i%7;
        return (row+1)*9+(col+1);
    }
    private String niceMaterial(Material m) { String[] parts = m.name().toLowerCase(Locale.ROOT).split("_"); StringJoiner j = new StringJoiner(" "); for (String part : parts) j.add(Character.toUpperCase(part.charAt(0)) + part.substring(1)); return j.toString(); }
    @EventHandler public void onLostMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof LostMenuHolder)) return;
        e.setCancelled(true); if (!(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        if (raw == 48) { p.closeInventory(); return; }
        if (raw == 45) { openLostMenu(p,lostPage.getOrDefault(p.getUniqueId(),0)-1); return; }
        if (raw == 51) { openLostMenu(p,lostPage.getOrDefault(p.getUniqueId(),0)+1); return; }
        if (raw == 49) { purchaseLostItem(p); return; }
        int row=raw/9,col=raw%9;
        if(row>=1 && row<=3 && col>=1 && col<=7) {
            ItemStack clicked=e.getCurrentItem();
            if(clicked==null || clicked.getType().isAir()) return;
            int index=(row-1)*7+(col-1);
            List<String> ids=lostIds(p.getUniqueId());
            int idx=lostPage.getOrDefault(p.getUniqueId(),0)*21+index;
            if(idx>=0 && idx<ids.size()) {
                selectedLost.put(p.getUniqueId(),ids.get(idx));
                openLostMenu(p,lostPage.getOrDefault(p.getUniqueId(),0));
            }
        }
    }
    private synchronized void purchaseLostItem(Player p) {
        UUID playerId=p.getUniqueId();
        if(!ahPurchaseInFlight.add(playerId)) return;
        try {
            reconcileAhPurchases(p);
            ConfigurationSection purchases=lost.getConfigurationSection("purchases");
            if(purchases!=null) for(String tx: purchases.getKeys(false)) {
                String txBase="purchases."+tx;
                if(playerId.toString().equals(lost.getString(txBase+".uuid",""))
                    && ("PREPARED".equalsIgnoreCase(lost.getString(txBase+".status",""))
                        || "PAID".equalsIgnoreCase(lost.getString(txBase+".status","")))) {
                    p.sendMessage(msg("Предыдущая покупка /ah ещё обрабатывается. Не нажимай выкуп повторно."));
                    return;
                }
            }

            String entry=selectedLost.get(playerId);
            if(entry==null) { p.sendMessage(msg("Сначала выбери предмет.")); return; }
            String uid=playerId.toString();
            String itemPath=uid+".items."+entry;
            ItemStack stack=lost.getItemStack(itemPath+".stack");
            if(stack==null || stack.getType().isAir()) {
                p.sendMessage(msg("Предмет больше недоступен."));
                openLostMenu(p,lostPage.getOrDefault(playerId,0));
                return;
            }

            long unitBasePrice=lost.getLong(itemPath+".base-price",0L);
            long price=calculateAhTotalPrice(unitBasePrice,stack);
            if(price<=0) { p.sendMessage(msg("Цена лота не рассчитана или превышает лимит. Покупка отключена.")); return; }

            boolean warehouseReady=gameService!=null && gameService.canStoreAhPurchase(p,stack);
            boolean inventoryReady=emptyPlayerStorageSlots(p)>=2 && fitsInPlayerInventory(p,stack);
            if(!warehouseReady && !inventoryReady) {
                p.sendMessage(msg("Инвентарь/склад забиты или заняты! Освободи 2 слота и попробуй снова."));
                return;
            }

            long balance=getTMBalance(playerId);
            if(balance<price) {
                p.sendMessage(msg("Недостаточно TM. Нужно "+String.format(Locale.US,"%,d",price)+" TM."));
                return;
            }
            long after=balance-price;
            String txid=UUID.randomUUID().toString().replace("-","");
            String txBase="purchases."+txid;
            lost.set(txBase+".status","PREPARED");
            lost.set(txBase+".uuid",uid);
            lost.set(txBase+".entry",entry);
            lost.set(txBase+".stack",stack.clone());
            lost.set(txBase+".price",price);
            lost.set(txBase+".balance-before",balance);
            lost.set(txBase+".balance-after",after);
            lost.set(txBase+".destination",warehouseReady?"WAREHOUSE":"INVENTORY");
            lost.set(txBase+".created",System.currentTimeMillis());
            try {
                saveLostAtomic();
            } catch(IOException ex) {
                lost=YamlConfiguration.loadConfiguration(lostFile);
                getLogger().severe("Could not prepare /ah purchase "+txid+": "+ex.getMessage());
                // If PREPARED did reach disk, current balance is still balance-before;
                // reconciliation clears only that unpaid journal entry.
                reconcileAhPurchases(p);
                p.sendMessage(msg("Не удалось записать покупку. TM не списаны; исходный лот сохранён."));
                return;
            }

            try {
                setTMBalance(playerId,after);
            } catch(IOException ex) {
                // A failed return from the filesystem does not prove that the atomic
                // rename failed. Reload BOTH journals and recover from their durable
                // state; never refund/remove the lot based only on the exception.
                balances=YamlConfiguration.loadConfiguration(balancesFile);
                lost=YamlConfiguration.loadConfiguration(lostFile);
                getLogger().warning("TM debit reported an I/O error for /ah transaction "+txid+"; reconciling persisted balance and journal: "+ex.getMessage());
                long durableBalance=getTMBalance(playerId);
                reconcileAhPurchases(p);
                String state=lost.getString(txBase+".status","");
                if("DELIVERED".equalsIgnoreCase(state)) {
                    p.sendMessage(msg("Лот выкуплен и доставлен после проверки записи TM."));
                } else if(durableBalance==balance) {
                    p.sendMessage(msg("Списание TM не состоялось. Лот сохранён, повтори выкуп позже."));
                } else {
                    p.sendMessage(msg("Покупка ожидает сверки сохранённого баланса. Не нажимай выкуп повторно."));
                }
                return;
            }

            // The durable PREPARED record contains the exact item and both balances.
            // On a PAID-write error, both files are reloaded and recovery decides
            // from the durable balance/status whether to deliver or retain the lot.
            lost.set(itemPath,null);
            lost.set(txBase+".status","PAID");
            try {
                saveLostAtomic();
            } catch(IOException ex) {
                // The PAID record may already be durable even if the save call threw.
                // Re-read both files and let the PREPARED/PAID recovery logic decide.
                balances=YamlConfiguration.loadConfiguration(balancesFile);
                lost=YamlConfiguration.loadConfiguration(lostFile);
                getLogger().warning("PAID journal write reported an I/O error for /ah transaction "+txid+"; reconciling durable state: "+ex.getMessage());
                long durableBalance=getTMBalance(playerId);
                reconcileAhPurchases(p);
                String state=lost.getString(txBase+".status","");
                if("DELIVERED".equalsIgnoreCase(state)) {
                    p.sendMessage(msg("Лот выкуплен и доставлен после проверки журнала."));
                } else if(durableBalance==balance) {
                    p.sendMessage(msg("Списание не найдено в сохранённом балансе. Лот остаётся в списке."));
                } else {
                    p.sendMessage(msg("Покупка сохранена в журнале восстановления. Не нажимай выкуп повторно."));
                }
                return;
            }

            if(!deliverAhPurchase(p,txid,stack)) {
                p.sendMessage(msg("TM списаны, предмет сохранён в доставке. Освободи 2 слота в инвентаре или складе и открой /ah снова."));
                openLostMenu(p,lostPage.getOrDefault(playerId,0));
                return;
            }

            lost.set(txBase+".status","DELIVERED");
            lost.set(txBase+".delivered-at",System.currentTimeMillis());
            lost.set(txBase+".stack",null);
            try { saveLostAtomic(); }
            catch(IOException ex) {
                lost=YamlConfiguration.loadConfiguration(lostFile);
                getLogger().severe("Could not finalize /ah purchase "+txid+": "+ex.getMessage());
            }
            p.sendMessage(msg("Личный лот выкуплен за "+String.format(Locale.US,"%,d",price)+" TM и отправлен на склад или в инвентарь."));
            openLostMenu(p,lostPage.getOrDefault(playerId,0));
        } finally {
            ahPurchaseInFlight.remove(playerId);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBedEnter(PlayerBedEnterEvent event) {
        event.setCancelled(true);
        event.getPlayer().sendMessage(msg("Спать на кроватях нельзя. Точка возрождения остаётся на спавне."));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        String spawnName = getConfig().getString("spawn-protection.world", "TerraMineSpawn");
        World spawnWorld = Bukkit.getWorld(spawnName);
        if (spawnWorld != null) {
            Location saved = getConfig().getLocation("spawn-protection.location");
            Location fallback=spawnWorld.getSpawnLocation().clone().add(0,1.0,0);
            event.setRespawnLocation(saved != null && saved.getWorld() != null && saved.getWorld().equals(spawnWorld) ? saved : fallback);
        }
    }

    private boolean isVine(Material material) {
        return material == Material.VINE || material == Material.CAVE_VINES || material == Material.CAVE_VINES_PLANT
            || material == Material.WEEPING_VINES || material == Material.TWISTING_VINES;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVineGrow(BlockGrowEvent event) {
        if (isVine(event.getNewState().getType())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVineSpread(BlockSpreadEvent event) {
        if (isVine(event.getNewState().getType())) event.setCancelled(true);
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer(); authenticated.remove(p.getUniqueId()); voidMode.remove(p.getUniqueId()); pendingAdminInput.remove(p.getUniqueId()); doorPos1.remove(p.getUniqueId()); doorPos2.remove(p.getUniqueId()); p.removeMetadata(VOID_METADATA_KEY, this); publishOnlineList();
        if (users.contains(p.getUniqueId().toString())) p.sendMessage(msg("Войди: §e/login <пароль>§f.")); else p.sendMessage(msg("Создай аккаунт: §e/register <пароль> <повтор>§f."));
        p.sendMessage(msg("На авторизацию отведено 7 минут."));
        String packSite = getConfig().getString("resource-pack.site-url", "").trim();
        if (!packSite.isEmpty() && (packSite.startsWith("https://") || packSite.startsWith("http://"))) {
            p.sendMessage(Component.text("TerraMine: ").color(NamedTextColor.AQUA)
                .append(Component.text("открыть страницу ресурспака").color(NamedTextColor.GOLD)
                .clickEvent(ClickEvent.openUrl(packSite))));
        }
        Bukkit.getScheduler().runTaskLater(this, () -> { if (p.isOnline() && !logged(p)) p.kickPlayer("Время на авторизацию истекло. На вход отводится 7 минут."); }, AUTH_TIMEOUT_TICKS);
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { UUID id=e.getPlayer().getUniqueId(); authenticated.remove(id); god.remove(id); voidMode.remove(id); pendingAdminInput.remove(id); doorPos1.remove(id); doorPos2.remove(id); portalPos1.remove(id); portalPos2.remove(id); portalSelection.remove(id); e.getPlayer().removeMetadata(VOID_METADATA_KEY, this); portalCooldown.remove(id); publishOnlineList(); }
    @EventHandler public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer(); if (!users.contains(p.getUniqueId().toString()) || !logged(p)) {
            Location f = e.getFrom(), t = e.getTo(); if (t != null && (f.getBlockX() != t.getBlockX() || f.getBlockZ() != t.getBlockZ() || f.getBlockY() != t.getBlockY())) e.setTo(f);
        }
    }
    @EventHandler public void onChat(AsyncPlayerChatEvent e) {
        Player player = e.getPlayer();
        if (!logged(player)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(this, () -> player.sendMessage(msg("Сначала войди в аккаунт.")));
            return;
        }
        String pending = pendingAdminInput.remove(player.getUniqueId());
        if (pending != null) {
            e.setCancelled(true);
            String input = e.getMessage().trim();
            Bukkit.getScheduler().runTask(this, () -> {
                if (!player.isOnline()) return;
                if (!player.isOp()) { player.sendMessage(msg("OP-права отсутствуют. Команда не выполнена.")); return; }
                if(input.equalsIgnoreCase("cancel")) { player.sendMessage(msg("Действие отменено.")); return; }
                if(pending.startsWith("economy_command|")) {
                    String prefix=pending.substring("economy_command|".length());
                    if(!input.matches("[A-Za-z0-9_.*%+-]+( [A-Za-z0-9_.*%+-]+){0,7}")) {
                        player.sendMessage(msg("Недопустимый формат. Повтори действие в /adminpanel.")); return;
                    }
                    player.performCommand("tmeconomy "+prefix+" "+input);
                    if(gameService!=null && player.isOnline()) gameService.openEconomyAdminPanel(player);
                    return;
                }
                if(pending.equals("give_level_self")) {
                    try {
                        int amount=Integer.parseInt(input);
                        if(amount<1 || amount>10000) throw new NumberFormatException();
                        player.performCommand("tmlevel add "+player.getName()+" "+amount);
                    } catch(NumberFormatException ex) { player.sendMessage(msg("Введи целое число от 1 до 10000. Повтори действие в /adminpanel.")); }
                    return;
                }
                if(pending.equals("give_coins_self")) {
                    try {
                        long amount=Long.parseLong(input);
                        if(amount<1 || amount>9_000_000_000_000_000L) throw new NumberFormatException();
                        player.performCommand("tmbalance add "+player.getName()+" "+amount);
                    } catch(NumberFormatException ex) { player.sendMessage(msg("Введи целое число от 1 до 9000000000000000. Повтори действие в /adminpanel.")); }
                    return;
                }
                if(!input.matches("[A-Za-z0-9_-]{1,32}")) { player.sendMessage(msg("Неверное имя зоны. Разрешены A-Z, 0-9, _ и -.")); return; }
                String sub=pending.equals("zone_allow")?"allow":"remove";
                player.performCommand("tmzone "+sub+" "+input);
            });
            return;
        }
        Long until = muteUntil.get(player.getUniqueId());
        if (until != null && (until == 0L || until > System.currentTimeMillis())) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(this, () -> player.sendMessage(msg("Тебе запрещено писать в чат до окончания мута.")));
        } else if (until != null) {
            muteUntil.remove(player.getUniqueId());
            Bukkit.getScheduler().runTask(this, () -> { muted.set("players." + player.getUniqueId(), null); save(muted, mutedFile); });
        }
    }
    private boolean inProtectedSpawn(Location loc) {
        if (!getConfig().getBoolean("spawn-protection.enabled", true)) return false;
        String worldName = getConfig().getString("spawn-protection.world", "TerraMineSpawn");
        if (loc.getWorld() == null || !loc.getWorld().getName().equalsIgnoreCase(worldName)) return false;
        Location spawn = loc.getWorld().getSpawnLocation();
        int radius = Math.max(16, getConfig().getInt("spawn-protection.radius", 96));
        return Math.abs(loc.getBlockX() - spawn.getBlockX()) <= radius && Math.abs(loc.getBlockZ() - spawn.getBlockZ()) <= radius;
    }
    private boolean canAdminInteract(Player p) { return p.isOp() && adminInteractEnabled; }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void onBreak(BlockBreakEvent e) {
        if (!logged(e.getPlayer())) { e.setCancelled(true); return; }
        Material brokenType = e.getBlock().getType();
        if (!e.getPlayer().isOp() && isCommandBlockMaterial(brokenType)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(msg("Командные блоки доступны только OP."));
            return;
        }
        if(inProtectedSpawn(e.getBlock().getLocation())) {
            if(!canAdminInteract(e.getPlayer())) { e.setCancelled(true); return; }
            e.setCancelled(false);
        }
        String key = waterBlockKey(e.getBlock().getLocation());
        if (waterBlocks.contains("blocks." + key)) { waterBlocks.set("blocks." + key, null); save(waterBlocks, waterBlocksFile); }
    }
    private boolean isCommandBlockMaterial(Material material) {
        return material == Material.COMMAND_BLOCK || material == Material.CHAIN_COMMAND_BLOCK
            || material == Material.REPEATING_COMMAND_BLOCK;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        Block clicked = e.getBlockClicked();
        if (clicked == null) return;
        String path = "blocks." + waterBlockKey(clicked.getLocation());
        if (waterDisplays.contains(path)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(msg("Сначала убери декоративный блок ЛКМ по воде, затем забирай воду ведром."));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlace(BlockPlaceEvent e) {
        if (!logged(e.getPlayer())) { e.setCancelled(true); return; }
        if (!e.getPlayer().isOp() && isCommandBlockMaterial(e.getBlockPlaced().getType())) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(msg("Устанавливать командные блоки могут только OP."));
            return;
        }
        if(inProtectedSpawn(e.getBlock().getLocation())) {
            if(!canAdminInteract(e.getPlayer())) { e.setCancelled(true); return; }
            e.setCancelled(false);
        }
        if (!isWaterproofItem(e.getItemInHand())) return;

        Block placed = e.getBlockPlaced();
        boolean replacedWater = e.getBlockReplacedState().getType() == Material.WATER;
        if (replacedWater) {
            BlockData data = placed.getBlockData();
            if (!(data instanceof Waterlogged waterlogged)) {
                // Safety net for old already-issued items: cancel the vanilla place
                // event so the original water block is restored instead of leaving
                // an air pocket or a non-waterlogged solid block.
                e.setCancelled(true);
                e.getPlayer().sendMessage(msg("Этот предмет не поддерживает Waterlogged. Вода не будет заменена; предмет не установлен."));
                return;
            }
            waterlogged.setWaterlogged(true);
            placed.setBlockData(data, false);

            // Re-assert the state one tick later in case another listener applies
            // physics immediately after BlockPlaceEvent. Never overwrite a changed block.
            Material expectedType = placed.getType();
            Bukkit.getScheduler().runTask(this, () -> {
                if (placed.getType() != expectedType) return;
                BlockData current = placed.getBlockData();
                if (current instanceof Waterlogged currentWaterlogged && !currentWaterlogged.isWaterlogged()) {
                    currentWaterlogged.setWaterlogged(true);
                    placed.setBlockData(current, false);
                }
            });
        }

        String key = waterBlockKey(placed.getLocation());
        waterBlocks.set("blocks." + key + ".world", placed.getWorld().getName());
        waterBlocks.set("blocks." + key + ".x", placed.getX());
        waterBlocks.set("blocks." + key + ".y", placed.getY());
        waterBlocks.set("blocks." + key + ".z", placed.getZ());
        waterBlocks.set("blocks." + key + ".material", placed.getType().name());
        waterBlocks.set("blocks." + key + ".nbt", "terraminecore:waterproof_item");
        save(waterBlocks, waterBlocksFile);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent e) {
        Player player = e.getPlayer();
        if (!logged(player)) { e.setCancelled(true); return; }
        if (e.getHand() == EquipmentSlot.OFF_HAND) return;
        if (isPortalWand(e.getItem()) && e.getClickedBlock()!=null) {
            if(!player.isOp()) { e.setCancelled(true); player.sendMessage(msg("Portal Wand доступен только OP.")); return; }
            if(e.getAction()==Action.LEFT_CLICK_BLOCK) {
                portalPos1.put(player.getUniqueId(),e.getClickedBlock().getLocation().clone());
                e.setCancelled(true);
                player.sendMessage(msg("Первая точка портала: "+e.getClickedBlock().getX()+", "+e.getClickedBlock().getY()+", "+e.getClickedBlock().getZ()));
                return;
            }
            if(e.getAction()==Action.RIGHT_CLICK_BLOCK) {
                portalPos2.put(player.getUniqueId(),e.getClickedBlock().getLocation().clone());
                e.setCancelled(true);
                player.sendMessage(msg("Вторая точка портала: "+e.getClickedBlock().getX()+", "+e.getClickedBlock().getY()+", "+e.getClickedBlock().getZ()+". Выполни /tmportal bind <мир> <x> <y> <z>."));
                return;
            }
        }

        // Preserve the water block for moss decorations: vanilla moss blocks are not
        // waterloggable, so render them as persistent, non-colliding BlockDisplay entities.
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && e.getClickedBlock() != null
            && e.getClickedBlock().getType() == Material.WATER) {
            String displayPath = "blocks." + waterBlockKey(e.getClickedBlock().getLocation());
            if (waterDisplays.contains(displayPath)) {
                e.setCancelled(true);
                if (inProtectedSpawn(e.getClickedBlock().getLocation()) && !canAdminInteract(player)) {
                    player.sendMessage(msg("Удаление декора в этой области запрещено защитой спавна."));
                    return;
                }
                removeWaterDisplay(player, e.getClickedBlock());
                return;
            }
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null
            && e.getClickedBlock().getType() == Material.WATER && isWaterproofItem(e.getItem())) {
            Material heldType = e.getItem().getType();
            if (isWaterDisplayMaterial(heldType)) {
                e.setCancelled(true);
                placeWaterDisplay(player, e.getClickedBlock(), e.getItem());
                return;
            }
            if (!(heldType.createBlockData() instanceof Waterlogged)) {
                e.setCancelled(true);
                player.sendMessage(msg("Этот предмет нельзя установить в воду: блок не поддерживает Waterlogged. Вода сохранена."));
                return;
            }
        }

        // Separate custom wand: it never changes the /tmedit selection or block permissions.
        if (isDoorWand(e.getItem()) && e.getClickedBlock() != null) {
            if (!player.isOp()) { e.setCancelled(true); player.sendMessage(msg("Door Wand доступен только OP.")); return; }
            if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
                doorPos1.put(player.getUniqueId(), e.getClickedBlock().getLocation().clone());
                e.setCancelled(true); player.sendMessage(msg("Первая точка дверной зоны: " + formatLocation(e.getClickedBlock().getLocation()))); return;
            }
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
                doorPos2.put(player.getUniqueId(), e.getClickedBlock().getLocation().clone());
                e.setCancelled(true); player.sendMessage(msg("Вторая точка дверной зоны: " + formatLocation(e.getClickedBlock().getLocation()) + ". Теперь /tmdoor allow <имя>.")); return;
            }
        }

        Block clicked = e.getClickedBlock();
        boolean doorBlock = isDoorBlock(clicked);
        boolean explicitlyAllowedDoor = doorBlock && isDoorZoneAllowed(clicked.getLocation());
        if (clicked != null && inProtectedSpawn(clicked.getLocation()) && !canAdminInteract(player) && !explicitlyAllowedDoor) {
            e.setCancelled(true); return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && doorBlock) {
            // Default policy: normal players are locked out on every world unless the clicked block is inside a named /tmdoor zone.
            // OP may operate doors outside spawn; inside protected spawn the existing
            // admin-interact switch still controls staff interaction. Named door zones
            // are the sole narrow exception for ordinary players.
            boolean staffAllowedHere = player.isOp() && (!inProtectedSpawn(clicked.getLocation()) || adminInteractEnabled);
            if (!staffAllowedHere && !explicitlyAllowedDoor) {
                e.setCancelled(true);
                player.sendMessage(msg("Эту дверь можно открыть только в разрешённой зоне. Обратись к администрации."));
                return;
            }
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && clicked != null) {
            Material type = clicked.getType();
            // Grindstones are intentionally not blocked. They work as vanilla blocks.
            if (Set.of(Material.CRAFTING_TABLE, Material.STONECUTTER, Material.SMITHING_TABLE,
                Material.ANVIL, Material.CHIPPED_ANVIL, Material.DAMAGED_ANVIL).contains(type)) {
                e.setCancelled(true);
                player.sendMessage(msg("Для этого верстака используй личный интерфейс TerraMine."));
            }
        }
    }

    private String formatLocation(Location location) {
        return location.getWorld().getName() + " " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }
    @EventHandler public void onInventoryClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof LostMenuHolder
            || e.getView().getTopInventory().getHolder() instanceof AdminPanelHolder
            || e.getView().getTopInventory().getHolder() instanceof DonateMenuHolder
            || e.getView().getTopInventory().getHolder() instanceof DonateConfirmHolder) return;
        if (e.getWhoClicked() instanceof Player p && !logged(p)) e.setCancelled(true);
        // Ordinary inventory clicks, item movement, shift-click and drag are allowed.
    }

    @EventHandler public void onInventoryDrag(InventoryDragEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (holder instanceof LostMenuHolder || holder instanceof AdminPanelHolder
            || holder instanceof DonateMenuHolder || holder instanceof DonateConfirmHolder) {
            e.setCancelled(true); return;
        }
        if (e.getWhoClicked() instanceof Player p && !logged(p)) e.setCancelled(true);
        // Do not block normal player inventory drag-and-drop.
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        // Mob spawning is intentionally disabled for the current TerraMine phase.
        // Set mobs.enabled=true in config.yml when the owner is ready to re-enable it.
        if (!getConfig().getBoolean("mobs.enabled", false)) event.setCancelled(true);
    }

    @EventHandler public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID && voidMode.contains(p.getUniqueId())) return;
        if (god.contains(p.getUniqueId())) e.setCancelled(true);
    }
    @Override public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] args) {
        String name = c.getName().toLowerCase(Locale.ROOT);
        if (name.equals("tmportal") && args.length == 1) return List.of("set", "delete", "list").stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if ((name.equals("tmlevel") || name.equals("tmbalance")) && args.length == 1)
            return List.of("set","add").stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (name.equals("tmreset") && args.length == 2)
            return List.of("locations","coins","levels").stream().filter(x -> x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        if(name.equals("tmeconomy")) {
            if(args.length==1) return List.of("status","set","free","disable","level","regen","ah","luck","blocks","quest").stream().filter(x->x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
            if(args.length==2 && List.of("set","free","disable").contains(args[0].toLowerCase(Locale.ROOT))) return List.of("block","tool","pass","warehouse","upgrade").stream().filter(x->x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            if(args.length==2 && args[0].equalsIgnoreCase("level")) return List.of("mine","upgrade").stream().filter(x->x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            if(args.length==2 && args[0].equalsIgnoreCase("ah")) return List.of("formula","status").stream().filter(x->x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            if(args.length==2 && args[0].equalsIgnoreCase("quest")) return List.of("set","disable","list").stream().filter(x->x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            if(args.length==3 && args[0].equalsIgnoreCase("quest") && args[1].equalsIgnoreCase("set")) return List.of("daily","weekly").stream().filter(x->x.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
            if(args.length==4 && args[0].equalsIgnoreCase("quest") && args[1].equalsIgnoreCase("set")) return List.of("earth","stone","depths","logging","wool","hoe","fishing").stream().filter(x->x.startsWith(args[3].toLowerCase(Locale.ROOT))).toList();
            if(args.length==2 && args[0].equalsIgnoreCase("regen")) return List.of("default","earth","stone","depths","logging","wool","hoe","fishing","reset").stream().filter(x->x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            if(args.length==2 && args[0].equalsIgnoreCase("blocks")) return List.of("list","reset","earth","stone","depths","logging","wool","hoe","fishing").stream().filter(x->x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            if(args.length==3 && args[0].equalsIgnoreCase("blocks") && args[1].equalsIgnoreCase("reset")) return List.of("earth","stone","depths","logging","wool","hoe","fishing").stream().filter(x->x.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
            if(args.length==3 && args[0].equalsIgnoreCase("blocks") && args[1].equalsIgnoreCase("list")) return List.of("earth","stone","depths","logging","wool","hoe","fishing").stream().filter(x->x.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
            if(args.length==2 && args[0].equalsIgnoreCase("luck")) return List.of("1","2","3","4","5").stream().filter(x->x.startsWith(args[1])).toList();
        }
        if(name.equals("leaderboard") && args.length==1)
            return List.of("reset","restore").stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if(name.equals("leaderboard") && args.length==2)
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        if(name.equals("leaderboard") && args.length==3)
            return List.of("blocks","coins","level","playtime","all").stream().filter(x -> x.startsWith(args[2].toLowerCase(Locale.ROOT))).toList();
        if (name.equals("tmvoid") && args.length == 1) return List.of("on", "off").stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (name.equals("tmdoor") && args.length == 1) return List.of("wand", "allow", "remove", "list").stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (name.equals("tmwater") && args.length == 1) return List.of("give");
        if (name.equals("tmcmd") && args.length == 1) return List.of("give");
        if ((name.equals("tmwater") || name.equals("tmcmd")) && args.length == 2) return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        if ((name.equals("flyspeed") || name.equals("invsee") || name.equals("ahadmin") || name.equals("mute") || name.equals("unmute") || name.equals("unban") || name.equals("tmreset")) && args.length == 1)
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        if ((name.equals("tmlevel") || name.equals("tmbalance") || name.equals("tmcoin")) && args.length == 2)
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        return Collections.emptyList();
    }
}
