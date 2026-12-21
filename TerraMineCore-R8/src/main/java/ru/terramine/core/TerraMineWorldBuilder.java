package ru.terramine.core;

import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import net.kyori.adventure.util.TriState;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Integrated TerraMine map builder. It is part of TerraMineCore (not a second plugin).
 * Creates only a separately named, empty-generated TerraMine world.
 */
public final class TerraMineWorldBuilder implements CommandExecutor, Listener {
    private static final String WORLD_NAME = "TerraMine";
    private static final int FLOOR = 80;
    private static final int MINE_RADIUS = 390;
    private final TerraMineCore plugin;
    private final NamespacedKey worldMarker;
    private final List<Op> operations = new ArrayList<>();
    private int opIndex, x, y, z, completed;
    private boolean running;
    private BukkitTask task;
    private CommandSender requester;
    private World buildWorld;

    private record Op(int x1,int y1,int z1,int x2,int y2,int z2,Material material,
                      boolean hollow, boolean earthMix) {}
    private record Mine(String id,String title,Material floor,Material wall,Material trim,
                        Material light,Material ore,Material accent,Biome biome) {}

    private final Mine[] mines = {
        new Mine("earth","Земля",Material.MOSS_BLOCK,Material.STONE_BRICKS,Material.MOSSY_STONE_BRICKS,Material.LANTERN,Material.DIRT,Material.ROOTED_DIRT,Biome.PLAINS),
        new Mine("stone","Камень",Material.STONE,Material.DEEPSLATE_BRICKS,Material.POLISHED_ANDESITE,Material.LANTERN,Material.STONE,Material.COBBLESTONE,Biome.STONY_PEAKS),
        new Mine("depths","Глубины",Material.DEEPSLATE,Material.POLISHED_DEEPSLATE,Material.CRYING_OBSIDIAN,Material.SOUL_LANTERN,Material.DEEPSLATE,Material.SCULK,Biome.DEEP_DARK),
        new Mine("logging","Лесорубка",Material.MOSS_BLOCK,Material.MOSSY_COBBLESTONE,Material.SPRUCE_LOG,Material.SHROOMLIGHT,Material.OAK_LOG,Material.MOSS_BLOCK,Biome.FOREST),
        new Mine("wool","Шерстяной рай",Material.WHITE_WOOL,Material.WHITE_TERRACOTTA,Material.PURPLE_WOOL,Material.SEA_LANTERN,Material.WHITE_WOOL,Material.YELLOW_WOOL,Biome.MEADOW),
        new Mine("hoe","Мотыга",Material.MOSS_BLOCK,Material.MOSSY_STONE_BRICKS,Material.HAY_BLOCK,Material.SHROOMLIGHT,Material.HAY_BLOCK,Material.SCULK,Biome.PLAINS),
        new Mine("fishing","Рыбалка",Material.PRISMARINE_BRICKS,Material.PRISMARINE,Material.DARK_PRISMARINE,Material.SEA_LANTERN,Material.WATER,Material.SEA_LANTERN,Biome.RIVER),
        new Mine("desert","Пустыня",Material.SANDSTONE,Material.CUT_SANDSTONE,Material.SMOOTH_SANDSTONE,Material.SEA_LANTERN,Material.SAND,Material.RED_SAND,Biome.DESERT),
        new Mine("ice","Лёд",Material.PACKED_ICE,Material.BLUE_ICE,Material.PACKED_ICE,Material.SEA_LANTERN,Material.PACKED_ICE,Material.SNOW_BLOCK,Biome.SNOWY_PLAINS),
        new Mine("cave","Пещера",Material.TUFF,Material.COBBLED_DEEPSLATE,Material.CALCITE,Material.GLOWSTONE,Material.TUFF,Material.DRIPSTONE_BLOCK,Biome.DRIPSTONE_CAVES),
        new Mine("crystal","Кристаллы",Material.AMETHYST_BLOCK,Material.PURPUR_BLOCK,Material.PURPUR_PILLAR,Material.SEA_LANTERN,Material.AMETHYST_BLOCK,Material.BUDDING_AMETHYST,Biome.END_HIGHLANDS),
        new Mine("lost","Затерянная шахта",Material.COBBLESTONE,Material.MOSSY_STONE_BRICKS,Material.CHAIN,Material.LANTERN,Material.COBBLESTONE,Material.COBWEB,Biome.LUSH_CAVES)
    };

    public TerraMineWorldBuilder(TerraMineCore plugin) {
        this.plugin=plugin;
        this.worldMarker=new NamespacedKey(plugin,"void_world_v1");
        Bukkit.getPluginManager().registerEvents(this,plugin);
        PluginCommand cmd=plugin.getCommand("tmworld");
        if(cmd!=null) cmd.setExecutor(this);
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if(!sender.hasPermission("terramine.admin")) { sender.sendMessage("§cНедостаточно прав."); return true; }
        if(args.length==0 || args[0].equalsIgnoreCase("help")) {
            sender.sendMessage("§6/tmworld build §7— создать карту в отдельном пустотном мире");
            sender.sendMessage("§6/tmworld status §7— прогресс постройки");
            sender.sendMessage("§6/tmworld cancel §7— остановить постройку");
            sender.sendMessage("§6/tmworld register §7— привязать порталы к уже установленному миру TerraMine");
            return true;
        }
        if(args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(running ? "§eСтроится TerraMine: "+completed+" блоков обработано; операция "+(opIndex+1)+"/"+operations.size()+"." : "§aПостроитель не работает.");
            return true;
        }
        if(args[0].equalsIgnoreCase("cancel")) {
            if(task!=null) task.cancel();
            task=null; running=false; operations.clear();
            sender.sendMessage("§cПостроение остановлено. Уже записанные блоки сохранены; продолжение не предусмотрено.");
            return true;
        }
        if(args[0].equalsIgnoreCase("register") && args.length==1) {
            World existing=Bukkit.getWorld(WORLD_NAME);
            if(existing==null) { sender.sendMessage("§cМир TerraMine не загружен."); return true; }
            if(!existing.getPersistentDataContainer().has(worldMarker,PersistentDataType.BYTE)) {
                sender.sendMessage("§cМир не помечен как TerraMine void-world этого строителя; регистрация отменена.");
                return true;
            }
            existing.getWorldBorder().setCenter(0,0);
            existing.getWorldBorder().setSize(1100);
            // Do not overwrite an administrator's saved /setspawn location on register.
            if (!plugin.getConfig().getBoolean("spawn-protection.spawn-initialized", false))
                existing.setSpawnLocation(0,FLOOR+2,-30);
            configurePortals();
            existing.save();
            sender.sendMessage("§aНастройки TerraMine обновлены: WorldBorder, спавн и 12 порталов зарегистрированы.");
            return true;
        }
        if(!args[0].equalsIgnoreCase("build") || args.length>1) {
            sender.sendMessage("§eИспользование: /tmworld build | status | cancel"); return true;
        }
        if(running) { sender.sendMessage("§cПостроение уже выполняется."); return true; }

        World world=Bukkit.getWorld(WORLD_NAME);
        if(world==null) {
            WorldCreator wc=new WorldCreator(WORLD_NAME);
            wc.environment(World.Environment.NORMAL).type(WorldType.NORMAL)
              .generator(new VoidGenerator()).generateStructures(false)
              .keepSpawnLoaded(TriState.FALSE);
            world=Bukkit.createWorld(wc);
            if(world==null) { sender.sendMessage("§cНе удалось создать пустотный мир TerraMine."); return true; }
            world.getPersistentDataContainer().set(worldMarker,PersistentDataType.BYTE,(byte)1);
        } else if(!world.getPersistentDataContainer().has(worldMarker,PersistentDataType.BYTE)) {
            sender.sendMessage("§cМир TerraMine уже существует и не помечен как пустотный мир этого строителя.");
            sender.sendMessage("§eЯ не буду менять его автоматически. Сначала сделай резервную копию и отдельно реши, куда перенести старую папку.");
            return true;
        }
        if(!world.getPlayers().isEmpty()) { sender.sendMessage("§cВыведи игроков из TerraMine перед построением."); return true; }

        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE,false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE,false);
        world.setGameRule(GameRule.DO_MOB_SPAWNING,false);
        world.setGameRule(GameRule.DO_FIRE_TICK,false);
        world.setGameRule(GameRule.KEEP_INVENTORY,true);
        world.setTime(6000); world.setStorm(false); world.setThundering(false);
        world.getWorldBorder().setCenter(0,0);
        world.getWorldBorder().setSize(1100);
        world.setSpawnLocation(0,FLOOR+2,-30);

        operations.clear(); completed=0; buildWorld=world;
        buildCastle(); buildPortalCourt();
        for(int i=0;i<7;i++) {
            double angle=-Math.PI/2.0+Math.PI*2.0*i/mines.length;
            int cx=(int)Math.round(Math.cos(angle)*MINE_RADIUS);
            int cz=(int)Math.round(Math.sin(angle)*MINE_RADIUS);
            buildMine(mines[i],cx,cz);
        }
        opIndex=0;
        if(!operations.isEmpty()) { Op first=operations.get(0); x=first.x1(); y=first.y1(); z=first.z1(); }
        requester=sender; running=true;
        sender.sendMessage("§aСтроительство TerraMine запущено в пустотном мире. Операций: "+operations.size()+".");
        sender.sendMessage("§eНе запускай сборку повторно. Игроков не пускай до окончания.");
        task=Bukkit.getScheduler().runTaskTimer(plugin,()->tickBuild(),1L,1L);
        return true;
    }

    private void tickBuild() {
        int budget=60; // conservative per-tick budget to keep the live server responsive
        while(budget>0 && opIndex<operations.size()) {
            Op op=operations.get(opIndex);
            while(budget>0) {
                boolean edge=x==op.x1()||x==op.x2()||y==op.y1()||y==op.y2()||z==op.z1()||z==op.z2();
                if(!op.hollow()||edge) {
                    Material material=op.material();
                    if(op.earthMix()) material=earthMaterial();
                    buildWorld.getBlockAt(x,y,z).setType(material,false);
                    completed++;
                }
                budget--;
                z++;
                if(z>op.z2()){z=op.z1();y++;}
                if(y>op.y2()){y=op.y1();x++;}
                if(x>op.x2()) break;
            }
            if(x>op.x2()) {
                opIndex++;
                if(opIndex<operations.size()){Op next=operations.get(opIndex);x=next.x1();y=next.y1();z=next.z1();}
            }
        }
        if(opIndex>=operations.size()) {
            running=false; if(task!=null)task.cancel(); task=null;
            buildWorld.setSpawnLocation(0,FLOOR+2,-30);
            configurePortals();
            Material spawnFloor=buildWorld.getBlockAt(0,FLOOR,-30).getType();
            Material spawnFeet=buildWorld.getBlockAt(0,FLOOR+2,-30).getType();
            Material spawnHead=buildWorld.getBlockAt(0,FLOOR+3,-30).getType();
            if(!spawnFeet.isAir() || !spawnHead.isAir()) {
                plugin.getLogger().warning("Spawn safety check failed: floor="+spawnFloor+", feet="+spawnFeet+", head="+spawnHead);
                requester.sendMessage("§cВНИМАНИЕ: проверь точку спавна — обнаружен блок в пространстве игрока.");
            } else {
                plugin.getLogger().info("Spawn safety check OK: floor="+spawnFloor+", feet/head clear.");
            }
            buildWorld.save();
            requester.sendMessage("§aПостроение завершено. Блоков обработано: §f"+completed+"§a. Мир сохранён.");
            requester.sendMessage("§eПортальные рамки пока декоративные. Телепортации и экономика подключаются отдельно.");
            if(requester instanceof Player p) p.teleport(new Location(buildWorld,0,FLOOR+2,-30));
            plugin.getLogger().info("TerraMine map built: "+completed+" blocks.");
        }
    }

    private Material earthMaterial() {
        int r=ThreadLocalRandom.current().nextInt(100);
        if(r<30)return Material.DIRT;
        if(r<48)return Material.GRASS_BLOCK;
        if(r<62)return Material.COARSE_DIRT;
        if(r<74)return Material.PODZOL;
        if(r<84)return Material.ROOTED_DIRT;
        if(r<91)return Material.MYCELIUM;
        if(r<96)return Material.MUD;
        if(r<98)return Material.CLAY;
        return Material.PACKED_MUD;
    }
    private void add(int x1,int y1,int z1,int x2,int y2,int z2,Material m) {
        operations.add(new Op(Math.min(x1,x2),Math.min(y1,y2),Math.min(z1,z2),Math.max(x1,x2),Math.max(y1,y2),Math.max(z1,z2),m,false,false));
    }
    private void addEarth(int x1,int y1,int z1,int x2,int y2,int z2) {
        operations.add(new Op(x1,y1,z1,x2,y2,z2,Material.DIRT,false,true));
    }
    private void shell(int x1,int y1,int z1,int x2,int y2,int z2,Material m) {
        int ax=Math.min(x1,x2), bx=Math.max(x1,x2);
        int ay=Math.min(y1,y2), by=Math.max(y1,y2);
        int az=Math.min(z1,z2), bz=Math.max(z1,z2);
        // Vertical walls only. Floors and roofs are placed explicitly by each structure.
        // The previous six-face shell also filled its entire bottom/top planes; on the
        // outer castle wall this accidentally created a low ceiling over the spawn courtyard.
        add(ax,ay,az,bx,by,az,m);
        add(ax,ay,bz,bx,by,bz,m);
        add(ax,ay,az,ax,by,bz,m);
        add(bx,ay,az,bx,by,bz,m);
    }

    private void buildCastle() {
        // Floating island, radial roads and central plaza.
        add(-150,FLOOR-1,-150,150,FLOOR-1,150,Material.STONE_BRICKS);
        add(-95,FLOOR,-13,95,FLOOR,13,Material.POLISHED_ANDESITE);
        add(-13,FLOOR,-95,13,FLOOR,95,Material.POLISHED_ANDESITE);
        add(-70,FLOOR,-70,70,FLOOR,70,Material.STONE_BRICKS);
        add(-58,FLOOR+1,-58,58,FLOOR+1,58,Material.SMOOTH_STONE);
        add(-19,FLOOR+2,-19,19,FLOOR+2,19,Material.QUARTZ_BLOCK);
        add(-5,FLOOR+3,-5,5,FLOOR+3,5,Material.SEA_LANTERN);
        // Outer defensive wall with four towers and open gate.
        shell(-58,FLOOR+2,-58,58,FLOOR+24,58,Material.STONE_BRICKS);
        add(-8,FLOOR+2,-59,8,FLOOR+15,-57,Material.AIR);
        for(int[] p:new int[][]{{-51,-51},{51,-51},{-51,51},{51,51}}) {
            shell(p[0]-7,FLOOR+2,p[1]-7,p[0]+7,FLOOR+39,p[1]+7,Material.DEEPSLATE_BRICKS);
            add(p[0]-5,FLOOR+40,p[1]-5,p[0]+5,FLOOR+40,p[1]+5,Material.DARK_PRISMARINE);
            add(p[0],FLOOR+41,p[1],p[0],FLOOR+44,p[1],Material.LIGHTNING_ROD);
        }
        // Keep/castle core with open interior and roof.
        shell(-23,FLOOR+2,-23,23,FLOOR+32,23,Material.POLISHED_DEEPSLATE);
        add(-19,FLOOR+3,-19,19,FLOOR+29,19,Material.AIR);
        add(-5,FLOOR+2,-24,5,FLOOR+10,-22,Material.AIR);
        add(-25,FLOOR+33,-25,25,FLOOR+33,25,Material.DARK_OAK_PLANKS);
        for(int[] p:new int[][]{{-17,-17},{17,-17},{-17,17},{17,17}}) {
            shell(p[0]-3,FLOOR+3,p[1]-3,p[0]+3,FLOOR+45,p[1]+3,Material.DEEPSLATE_TILES);
            add(p[0]-2,FLOOR+46,p[1]-2,p[0]+2,FLOOR+46,p[1]+2,Material.COPPER_BLOCK);
            add(p[0],FLOOR+47,p[1],p[0],FLOOR+50,p[1],Material.END_ROD);
        }
        // Gatehouse and bridge.
        shell(-19,FLOOR+2,-72,19,FLOOR+18,-58,Material.STONE_BRICKS);
        add(-19,FLOOR+18,-72,19,FLOOR+18,-58,Material.DARK_OAK_PLANKS);
        add(-8,FLOOR+2,-73,8,FLOOR+11,-57,Material.AIR);
        add(-8,FLOOR,-150,8,FLOOR,-59,Material.STONE_BRICK_SLAB);
        // Four town buildings: market, bank, forge and guild.
        building(-125,-40,-92,-5,Material.BRICKS,Material.DARK_OAK_PLANKS);
        building(92,-40,125,-5,Material.CUT_SANDSTONE,Material.SPRUCE_PLANKS);
        building(-125,5,-92,40,Material.DEEPSLATE_BRICKS,Material.OAK_PLANKS);
        building(92,5,125,40,Material.POLISHED_ANDESITE,Material.BIRCH_PLANKS);
        // Additional residential houses fill the outer city blocks.
        building(-142,-142,-118,-116,Material.STONE_BRICKS,Material.SPRUCE_PLANKS);
        building(118,-142,142,-116,Material.MOSSY_STONE_BRICKS,Material.DARK_OAK_PLANKS);
        building(-142,116,-118,142,Material.BRICKS,Material.OAK_PLANKS);
        building(118,116,142,142,Material.CUT_SANDSTONE,Material.BIRCH_PLANKS);
        building(-142,-92,-120,-68,Material.POLISHED_ANDESITE,Material.SPRUCE_PLANKS);
        building(120,-92,142,-68,Material.DEEPSLATE_BRICKS,Material.DARK_OAK_PLANKS);
        building(-142,68,-120,92,Material.BRICKS,Material.OAK_PLANKS);
        building(120,68,142,92,Material.MOSSY_STONE_BRICKS,Material.BIRCH_PLANKS);
        // Gardens, separate ponds and rooted trees on soil patches.
        for(int sx:new int[]{-112,112}) for(int sz:new int[]{-112,112}) {
            add(sx-13,FLOOR,sz-13,sx+13,FLOOR,sz+13,Material.MOSS_BLOCK);
            add(sx-5,FLOOR+1,sz-5,sx+5,FLOOR+1,sz+5,Material.WATER);
            add(sx+8,FLOOR+1,sz+8,sx+12,FLOOR+1,sz+12,Material.DIRT);
            add(sx+10,FLOOR+2,sz+10,sx+10,FLOOR+8,sz+10,Material.OAK_LOG);
            add(sx+7,FLOOR+6,sz+7,sx+13,FLOOR+10,sz+13,Material.OAK_LEAVES);
        }
        // Main fountain.
        add(-9,FLOOR+2,-9,9,FLOOR+2,9,Material.QUARTZ_BRICKS);
        add(-5,FLOOR+3,-5,5,FLOOR+3,5,Material.WATER);
        add(0,FLOOR+4,0,0,FLOOR+10,0,Material.WATER);
        // Lamps along the four avenues.
        for(int k=-130;k<=130;k+=20) {
            if(Math.abs(k)<65)continue;
            add(k,FLOOR+1,-17,k,FLOOR+7,-17,Material.STONE_BRICK_WALL);
            add(k,FLOOR+8,-17,k,FLOOR+8,-17,Material.LANTERN);
            add(k,FLOOR+1,17,k,FLOOR+7,17,Material.STONE_BRICK_WALL);
            add(k,FLOOR+8,17,k,FLOOR+8,17,Material.LANTERN);
            add(-17,FLOOR+1,k,-17,FLOOR+7,k,Material.STONE_BRICK_WALL);
            add(-17,FLOOR+8,k,-17,FLOOR+8,k,Material.LANTERN);
            add(17,FLOOR+1,k,17,FLOOR+7,k,Material.STONE_BRICK_WALL);
            add(17,FLOOR+8,k,17,FLOOR+8,k,Material.LANTERN);
        }
    }
    private void building(int x1,int z1,int x2,int z2,Material wall,Material roof) {
        shell(x1,FLOOR+1,z1,x2,FLOOR+13,z2,wall);
        add(x1+1,FLOOR+2,z1+1,x2-1,FLOOR+12,z2-1,Material.AIR);
        add(x1-1,FLOOR+14,z1-1,x2+1,FLOOR+14,z2+1,roof);
        add((x1+x2)/2,FLOOR+1,z1,(x1+x2)/2,FLOOR+5,z1,Material.AIR);
        for(int xx=x1+3;xx<x2;xx+=6) {
            add(xx,FLOOR+4,z1,xx,FLOOR+8,z1,Material.GLASS);
            add(xx,FLOOR+4,z2,xx,FLOOR+8,z2,Material.GLASS);
        }
    }
    private void buildPortalCourt() {
        add(-34,FLOOR+1,66,34,FLOOR+1,138,Material.POLISHED_BLACKSTONE);
        add(-29,FLOOR+2,71,29,FLOOR+2,133,Material.DEEPSLATE_TILES);
        Material[] glass={Material.LIME_STAINED_GLASS,Material.GRAY_STAINED_GLASS,Material.ORANGE_STAINED_GLASS,
          Material.GREEN_STAINED_GLASS,Material.LIGHT_BLUE_STAINED_GLASS,Material.PURPLE_STAINED_GLASS,
          Material.CYAN_STAINED_GLASS,Material.RED_STAINED_GLASS,Material.BLUE_STAINED_GLASS,
          Material.MAGENTA_STAINED_GLASS,Material.YELLOW_STAINED_GLASS,Material.WHITE_STAINED_GLASS};
        for(int i=0;i<12;i++) {
            int px=-23+(i%4)*15,pz=82+(i/4)*18;
            shell(px-4,FLOOR+3,pz-1,px+4,FLOOR+16,pz+1,Material.POLISHED_BLACKSTONE_BRICKS);
            add(px-4,FLOOR+16,pz-1,px+4,FLOOR+16,pz+1,Material.POLISHED_BLACKSTONE_BRICKS);
            add(px-2,FLOOR+4,pz,px+2,FLOOR+14,pz,(i<7?glass[i]:Material.RED_STAINED_GLASS));
            add(px-5,FLOOR+2,pz-2,px+5,FLOOR+2,pz+2,Material.GILDED_BLACKSTONE);
            add(px,FLOOR+17,pz,px,FLOOR+19,pz,Material.END_ROD);
        }
    }
    private void configurePortals() {
        // Only mines 1-7 are active. Mines 8-12 remain Coming Soon.
        for(int i=7;i<mines.length;i++) plugin.getConfig().set("portals."+mines[i].id(),null);
        for(int i=0;i<7;i++) {
            double angle=-Math.PI/2.0+Math.PI*2.0*i/mines.length;
            int cx=(int)Math.round(Math.cos(angle)*MINE_RADIUS);
            int cz=(int)Math.round(Math.sin(angle)*MINE_RADIUS);
            int px=-23+(i%4)*15;
            int pz=82+(i/4)*18;
            String base="portals."+mines[i].id();
            plugin.getConfig().set(base+".source-world",WORLD_NAME);
            plugin.getConfig().set(base+".source-x",px+0.5);
            plugin.getConfig().set(base+".source-y",FLOOR+6.0);
            plugin.getConfig().set(base+".source-z",pz+0.5);
            plugin.getConfig().set(base+".target-world",WORLD_NAME);
            plugin.getConfig().set(base+".target-x",cx+0.5);
            plugin.getConfig().set(base+".target-y",FLOOR+1.0);
            plugin.getConfig().set(base+".target-z",cz+59.5);
            plugin.getConfig().set(base+".radius",1.8);
        }
        plugin.saveConfig();
    }

    private void buildMine(Mine m,int cx,int cz) {
        int x1=cx-80,x2=cx+79,z1=cz-40,z2=cz+39;
        add(x1,FLOOR,z1,x2,FLOOR,z2,m.floor());
        shell(x1,FLOOR+1,z1,x2,FLOOR+40,z2,m.wall());
        for(int xx=cx-64;xx<=cx+64;xx+=32) {
            add(xx,FLOOR+1,z1+2,xx,FLOOR+39,z1+2,m.trim());
            add(xx,FLOOR+1,z2-2,xx,FLOOR+39,z2-2,m.trim());
            add(xx,FLOOR+39,z1+2,xx,FLOOR+39,z2-2,m.trim());
            add(xx,FLOOR+37,z1+4,xx,FLOOR+37,z1+4,m.light());
            add(xx,FLOOR+37,z2-4,xx,FLOOR+37,z2-4,m.light());
        }
        // Close the hall roof; the mining core below is added afterward and remains exposed.
        add(x1,FLOOR+40,z1,x2,FLOOR+40,z2,m.wall());
        if(m.id().equals("earth")) addEarth(cx-20,FLOOR+1,cz-20,cx+19,FLOOR+40,cz+19);
        else if(m.id().equals("fishing")) {
            add(cx-20,FLOOR+1,cz-20,cx+19,FLOOR+3,cz+19,Material.WATER);
            add(cx-24,FLOOR+1,cz-24,cx+23,FLOOR+1,cz-21,Material.PRISMARINE_BRICKS);
            add(cx-24,FLOOR+1,cz+20,cx+23,FLOOR+1,cz+23,Material.PRISMARINE_BRICKS);
        } else add(cx-20,FLOOR+1,cz-20,cx+19,FLOOR+40,cz+19,m.ore());
        if(m.id().equals("fishing")) {
            add(cx-23,FLOOR+1,cz-23,cx+22,FLOOR+1,cz-21,m.accent());
            add(cx-23,FLOOR+1,cz+20,cx+22,FLOOR+1,cz+22,m.accent());
            add(cx-23,FLOOR+1,cz-20,cx-21,FLOOR+1,cz+19,m.accent());
            add(cx+20,FLOOR+1,cz-20,cx+22,FLOOR+1,cz+19,m.accent());
            add(cx-19,FLOOR+1,cz-24,cx-5,FLOOR+1,cz-22,Material.DARK_OAK_PLANKS);
        } else add(cx-23,FLOOR+1,cz-23,cx+22,FLOOR+1,cz+22,m.accent());
        // Entrance corridor and facade.
        add(cx-6,FLOOR+1,z2-1,cx+6,FLOOR+7,z2+1,Material.AIR);
        add(cx-6,FLOOR+1,z2+1,cx+6,FLOOR+7,z2+18,Material.AIR);
        add(cx-6,FLOOR,z2+1,cx+6,FLOOR,z2+18,m.floor());
        add(cx-7,FLOOR+1,z2+1,cx-7,FLOOR+7,z2+18,m.trim());
        add(cx+7,FLOOR+1,z2+1,cx+7,FLOOR+7,z2+18,m.trim());
        shell(cx-16,FLOOR+1,z2+18,cx+16,FLOOR+14,z2+22,m.wall());
        add(cx-5,FLOOR+1,z2+18,cx+5,FLOOR+9,z2+22,Material.AIR);
        add(cx-18,FLOOR+15,z2+18,cx+18,FLOOR+15,z2+22,m.accent());
        // Broad paired stairs leading down to the mining body.
        for(int i=0;i<20;i++) {
            add(cx-34+i,FLOOR+1+i,cz-28,cx-30+i,FLOOR+1+i,cz+28,m.trim());
            add(cx+30-i,FLOOR+1+i,cz-28,cx+34-i,FLOOR+1+i,cz+28,m.trim());
        }
        // Side lantern pylons.
        for(int px=x1+8;px<x2;px+=24) {
            add(px,FLOOR+1,z1+3,px,FLOOR+8,z1+3,m.trim());
            add(px,FLOOR+9,z1+3,px,FLOOR+9,z1+3,m.light());
            add(px,FLOOR+1,z2-3,px,FLOOR+8,z2-3,m.trim());
            add(px,FLOOR+9,z2-3,px,FLOOR+9,z2-3,m.light());
        }
        buildWorld.setBiome(cx,FLOOR,cz,m.biome());
    }

    private int[] mineCenter(int index) {
        double angle=-Math.PI/2.0+Math.PI*2.0*index/mines.length;
        return new int[]{(int)Math.round(Math.cos(angle)*MINE_RADIUS),(int)Math.round(Math.sin(angle)*MINE_RADIUS)};
    }
    @EventHandler(ignoreCancelled=true)
    public void onComingSoonPortalMove(PlayerMoveEvent e) {
        Player p=e.getPlayer();
        if(e.getTo()==null || !e.getTo().getWorld().getName().equals(WORLD_NAME)) return;
        if(e.getFrom().getBlockX()==e.getTo().getBlockX()
                && e.getFrom().getBlockY()==e.getTo().getBlockY()
                && e.getFrom().getBlockZ()==e.getTo().getBlockZ()) return;
        for(int i=7;i<12;i++) {
            int px=-23+(i%4)*15, pz=82+(i/4)*18;
            if(Math.abs(e.getTo().getX()-(px+0.5))<=2.2
                    && Math.abs(e.getTo().getY()-(FLOOR+6.0))<=2.2
                    && Math.abs(e.getTo().getZ()-(pz+0.5))<=1.8) {
                e.setTo(e.getFrom());
                p.sendMessage("§eЭта шахта скоро откроется. §7(Coming Soon)");
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled=true)
    public void onMineBreak(BlockBreakEvent e) {
        Player p=e.getPlayer();
        if(!p.getWorld().getName().equals(WORLD_NAME))return;
        Block b=e.getBlock(); int idx=-1;
        for(int i=0;i<mines.length;i++) {
            int[] c=mineCenter(i);
            if(b.getX()>=c[0]-20&&b.getX()<=c[0]+19&&b.getZ()>=c[1]-20&&b.getZ()<=c[1]+19&&b.getY()>=FLOOR+1&&b.getY()<=FLOOR+40){idx=i;break;}
        }
        if(idx<0) {
            if(!p.hasPermission("terramine.admin")) e.setCancelled(true);
            return;
        }
        Material type=b.getType();
        boolean allowed = switch(idx) {
            case 0 -> EnumSet.of(Material.DIRT,Material.GRASS_BLOCK,Material.COARSE_DIRT,Material.PODZOL,Material.ROOTED_DIRT,Material.MYCELIUM,Material.MUD,Material.CLAY,Material.PACKED_MUD).contains(type);
            case 1 -> EnumSet.of(Material.STONE,Material.COBBLESTONE,Material.GRANITE,Material.DIORITE,Material.ANDESITE,Material.TUFF,Material.CALCITE,Material.COPPER_ORE,Material.COAL_ORE,Material.IRON_ORE,Material.DIAMOND_ORE,Material.LAPIS_ORE,Material.EMERALD_ORE).contains(type);
            case 2 -> EnumSet.of(Material.DEEPSLATE,Material.COBBLED_DEEPSLATE,Material.POLISHED_DEEPSLATE,Material.DEEPSLATE_TILES,Material.DEEPSLATE_BRICKS,Material.CRACKED_DEEPSLATE_BRICKS,Material.DEEPSLATE_DIAMOND_ORE).contains(type);
            case 3 -> EnumSet.of(Material.OAK_LOG,Material.BIRCH_LOG,Material.SPRUCE_LOG,Material.DARK_OAK_LOG,Material.ACACIA_LOG,Material.JUNGLE_LOG,Material.MANGROVE_LOG,Material.CHERRY_LOG,Material.BAMBOO_BLOCK).contains(type);
            case 4 -> EnumSet.of(Material.WHITE_WOOL,Material.BROWN_WOOL,Material.BLACK_WOOL,Material.GREEN_WOOL,Material.BLUE_WOOL,Material.PURPLE_WOOL,Material.GRAY_WOOL,Material.YELLOW_WOOL,Material.RED_WOOL,Material.LIGHT_BLUE_WOOL).contains(type);
            case 5 -> EnumSet.of(Material.HAY_BLOCK,Material.MOSS_BLOCK,Material.TARGET,Material.SPONGE,Material.DRIED_KELP_BLOCK,Material.SCULK,Material.SHROOMLIGHT).contains(type);
            case 6 -> false; // fishing loot is handled by the fishing event, not block breaking
            case 7 -> EnumSet.of(Material.SAND,Material.RED_SAND,Material.SANDSTONE,Material.CUT_SANDSTONE,Material.SMOOTH_SANDSTONE).contains(type);
            case 8 -> EnumSet.of(Material.ICE,Material.PACKED_ICE,Material.BLUE_ICE,Material.SNOW_BLOCK).contains(type);
            case 9 -> EnumSet.of(Material.TUFF,Material.CALCITE,Material.DRIPSTONE_BLOCK,Material.POINTED_DRIPSTONE).contains(type);
            case 10 -> EnumSet.of(Material.AMETHYST_BLOCK,Material.CALCITE,Material.QUARTZ_BLOCK,Material.BUDDING_AMETHYST).contains(type);
            case 11 -> EnumSet.of(Material.COBBLESTONE,Material.MOSSY_COBBLESTONE,Material.MOSSY_STONE_BRICKS,Material.COBWEB).contains(type);
            default -> false;
        };
        if(!allowed){e.setCancelled(true);return;}
        BlockData original=b.getBlockData().clone();
        Location location=b.getLocation().clone();
        World world=b.getWorld();
        Bukkit.getScheduler().runTaskLater(plugin,()->{
            Block target=world.getBlockAt(location);
            if(target.getType().isAir())target.setBlockData(original,false);
        },6000L);
    }
    @EventHandler(ignoreCancelled=true)
    public void onPlace(BlockPlaceEvent e) {
        if(e.getBlock().getWorld().getName().equals(WORLD_NAME)&&!e.getPlayer().hasPermission("terramine.admin")) {
            e.setCancelled(true); e.getPlayer().sendMessage("§cСтроительство в мире шахт запрещено.");
        }
    }
    @EventHandler(ignoreCancelled=true)
    public void onFall(PlayerMoveEvent e) {
        Player player=e.getPlayer();
        if(e.getTo()==null || !player.getWorld().getName().equals(WORLD_NAME)) return;
        // /tmvoid on is the owner's deliberate opt-out from automatic recovery.
        if(player.hasMetadata("terramine:void_mode")) return;
        int returnBelowY=Math.max(74,plugin.getConfig().getInt("void.return-below-y",74));
        if(e.getTo().getY()<returnBelowY) {
            String spawnWorldName=plugin.getConfig().getString("spawn-protection.world",WORLD_NAME);
            World spawnWorld=Bukkit.getWorld(spawnWorldName);
            if(spawnWorld==null) spawnWorld=player.getWorld();
            Location saved=plugin.getConfig().getLocation("spawn-protection.location");
            Location fallback=spawnWorld.getSpawnLocation().clone().add(0.5,1.0,0.5);
            Location spawn=(saved!=null && saved.getWorld()!=null && saved.getWorld().equals(spawnWorld))
                ? saved.clone() : fallback;
            player.teleport(spawn);
            player.sendMessage("§eТы возвращён на сохранённый спавн TerraMine.");
        }
    }
    private static final class VoidGenerator extends ChunkGenerator {
        @Override public Location getFixedSpawnLocation(World world,Random random) {
            return new Location(world,0,FLOOR+2,-30);
        }
        @Override public ChunkData generateChunkData(World world,Random random,int chunkX,int chunkZ,BiomeGrid biome) {
            ChunkData data=createChunkData(world);
            for(int xx=0;xx<16;xx++)for(int zz=0;zz<16;zz++)biome.setBiome(xx,zz,Biome.PLAINS);
            // Paper searches for a safe initial spawn while creating a world.
            // A small temporary platform prevents the spawn search from scanning empty chunks.
            if(chunkX==0&&chunkZ==0) {
                for(int xx=4;xx<=11;xx++)for(int zz=4;zz<=11;zz++)
                    data.setBlock(xx,FLOOR,zz,Material.STONE_BRICKS);
            }
            return data;
        }
    }
}
