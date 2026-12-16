package com.evaderaid.hcf;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * 1.61.0: the items John OK'd from the 51-page "Complete HCF Server Guide" (Dec 16, "All but 8"). Each one has a switch
 * under guide51.* (default on unless noted) so any of them can be turned off with /hcf reload.
 * <ul>
 * <li>1 loot protection: for 5 s after a kill only the killer and the killer's team can pick up the drops.</li>
 * <li>2 /f menu: the whole team in one menu.</li>
 * <li>11 iron golems spawned by villagers (iron farms) don't spawn on the HCF map.</li>
 * <li>12 per-chunk caps on the HCF map: hoppers, observers, pistons.</li>
 * <li>13 no rain on the HCF map.</li>
 * <li>16 Discord roles: Faction Leader and each season's champions (through EvadeDiscord, if it's installed).</li>
 * <li>18 /mentor: veterans volunteer, new players get one; the mentor earns shards when the new player sticks around.</li>
 * <li>19 F-Top feed: posts the faction leaderboard to the website every 5 minutes (off until a URL and token are set).</li>
 * <li>21 auto key-all: a new player-count record gives everyone online one Common Key.</li>
 * <li>23 back-from-the-dead kit: free stone tools and food after a death, when you come back with an empty inventory.</li>
 * <li>24 no shulker boxes on the HCF map.</li>
 * <li>25 crowbars: mine a spawner in the wilderness or your own land and place it in your own claim (max 8 per claim).</li>
 * </ul>
 * Builds (Ore Mountain, road markers, End portals) are in Guide51Builds, events (Kill the King, Dragon, Winter) in Guide51Events.
 */
final class Guide51 implements Listener {
    final EvadeHCF hcf;
    final Guide51Builds builds;
    final Guide51Events events;
    final Guide51Plus plus; // 1.62.0: re-audit items (EOTW finale, debuff caps, piglins, deathban DM, F-Top file)
    private final NamespacedKey crowbarKey, spawnerKey;
    private final File file;
    private final YamlConfiguration data;

    Guide51(EvadeHCF hcf) {
        this.hcf = hcf;
        crowbarKey = new NamespacedKey(hcf, "crowbar");
        spawnerKey = new NamespacedKey(hcf, "spawner_type");
        file = new File(hcf.getDataFolder(), "guide51.yml");
        data = YamlConfiguration.loadConfiguration(file);
        builds = new Guide51Builds(this);
        events = new Guide51Events(this);
        Bukkit.getPluginManager().registerEvents(builds, hcf);
        Bukkit.getPluginManager().registerEvents(events, hcf);
        plus = new Guide51Plus(this);
        Bukkit.getPluginManager().registerEvents(plus, hcf);
        Bukkit.getScheduler().runTaskTimer(hcf, this::minute, 20L * 30, 20L * 60);
        Bukkit.getScheduler().runTaskTimer(hcf, this::checkRecord, 20L * 20, 20L * 20);
        Bukkit.getScheduler().runTaskLater(hcf, this::weather, 100L);
    }

    boolean on(String key) {
        return hcf.getConfig().getBoolean("guide51." + key, true);
    }

    int cfg(String key, int def) {
        return hcf.getConfig().getInt("guide51." + key, def);
    }

    void saveData() {
        SafeStore.mark(data, file);
    }

    /** Writes guide51.yml straight away (for things a crash mustn't lose, like the ground under a Totem). */
    void saveNow() {
        try {
            data.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("guide51.yml: " + e);
        }
    }

    YamlConfiguration data() {
        return data;
    }

    static ItemStack item(Material m, String name, String... lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        im.displayName(EvadeHCF.c("&r" + name).decoration(TextDecoration.ITALIC, false));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c("&r" + s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        i.setItemMeta(im);
        return i;
    }

    /** The sidebar line for whatever guide event is running near this player, or null. */
    String hud(Player p) {
        String h = plus == null ? null : plus.hud(p);
        return h != null ? h : events.hud(p);
    }

    private void minute() {
        try {
            mentorTick();
        } catch (Throwable t) {
            hcf.getLogger().warning("mentor tick: " + t);
        }
        try {
            discordRoles();
        } catch (Throwable t) {
            hcf.getLogger().warning("discord roles: " + t);
        }
        if (++minutes % 5 == 0) siteSync();
        if (minutes % 60 == 0) weather();
    }

    private int minutes;

    // ================================================================ 1 loot protection

    private record Lock(UUID world, double x, double y, double z, UUID killer, String team, long until) {}

    private final List<Lock> locks = new ArrayList<>();

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        if (!on("loot-protection") || k == null || k == v || !hcf.hcfRealm(v.getWorld()) || e.getKeepInventory() || e.getDrops().isEmpty()) return;
        Team t = hcf.team(k);
        Location l = v.getLocation();
        long now = System.currentTimeMillis();
        locks.removeIf(x -> x.until < now);
        locks.add(new Lock(l.getWorld().getUID(), l.getX(), l.getY(), l.getZ(), k.getUniqueId(), t == null ? null : t.id, now + cfg("loot-protection-seconds", 5) * 1000L));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLootPickup(EntityPickupItemEvent e) {
        if (locks.isEmpty() || !(e.getEntity() instanceof Player p)) return;
        long now = System.currentTimeMillis();
        Location l = e.getItem().getLocation();
        for (Lock k : locks) {
            if (k.until < now || !k.world.equals(l.getWorld().getUID())) continue;
            double dx = l.getX() - k.x, dy = l.getY() - k.y, dz = l.getZ() - k.z;
            if (dx * dx + dy * dy + dz * dz > 64) continue;
            // only items that dropped with that death (they're less than the lock's age old)
            if (e.getItem().getTicksLived() > cfg("loot-protection-seconds", 5) * 20 + 10) continue;
            if (p.getUniqueId().equals(k.killer)) return;
            Team t = hcf.team(p);
            if (t != null && t.id.equals(k.team)) return;
            e.setCancelled(true);
            long left = (k.until - now + 999) / 1000;
            if (now - lastLootMsg.getOrDefault(p.getUniqueId(), 0L) > 1500) {
                lastLootMsg.put(p.getUniqueId(), now);
                p.sendActionBar(EvadeHCF.c("&cLoot protected for the killer's team: &f" + left + "s"));
            }
            return;
        }
    }

    private final Map<UUID, Long> lastLootMsg = new HashMap<>();

    // ================================================================ 2 /f menu

    static final class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Runnable> acts = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void teamMenu(Player p) {
        Team t = hcf.team(p);
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, 54, EvadeHCF.c(t == null ? "&8Team: &cnone" : "&8Team: &4" + t.name));
        ItemStack red = item(Material.RED_STAINED_GLASS_PANE, " "), black = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) {
            int r = i / 9, c = i % 9;
            if (r == 0 || r == 5 || c == 0 || c == 8) m.inv.setItem(i, (r + c) % 2 == 0 ? red : black);
        }
        if (t == null) {
            m.inv.setItem(4, item(Material.WHITE_BANNER, "&f&lNo team yet", "&7Teams of " + hcf.roster + ". Make one or find one."));
            put(m, 20, item(Material.LIME_BANNER, "&a&lCreate a team", "&7Type &f/f create <name>&7.", "", "&eClick for the command"), () -> {
                p.closeInventory();
                p.sendMessage(EvadeHCF.c("&a» Click to start: &f/f create ").clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/f create ")));
            });
            put(m, 22, item(Material.SPYGLASS, "&b&lLooking for a team", "&7List yourself on &f/lff&7 so", "&7leaders can invite you.", "", "&eClick to open"), () -> run(p, "lff"));
            put(m, 24, item(Material.PAPER, "&f&lInvites", "&7Accept with &f/f join <team>&7.", "", "&eClick for the command"), () -> {
                p.closeInventory();
                p.sendMessage(EvadeHCF.c("&a» Click to start: &f/f join ").clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/f join ")));
            });
            put(m, 31, item(Material.EMERALD, "&a&lFind a mentor", "&7A veteran shows you the ropes.", "&7Free, for new players.", "", "&eClick: /mentor"), () -> run(p, "mentor"));
            put(m, 49, item(Material.BARRIER, "&cClose"), p::closeInventory);
            p.openInventory(m.inv);
            return;
        }
        UUID u = p.getUniqueId();
        boolean officer = t.isOfficer(u), leader = t.leader.equals(u);
        String dtr = (t.raidable() ? "&4&l" : t.dtr < hcf.maxDtr(t) ? "&e" : "&a") + EvadeHCF.dtr(t.dtr) + "&7/" + EvadeHCF.dtr(hcf.maxDtr(t));
        m.inv.setItem(4, item(t.raidable() ? Material.RED_BANNER : Material.WHITE_BANNER, "&4&l" + t.name,
                "&7Members: &f" + t.members.size() + "/" + hcf.roster + " &8(" + hcf.onlineCount(t) + " online)",
                "&7DTR: " + dtr + (t.raidable() ? " &4RAIDABLE" : ""),
                "&7Points: &c" + hcf.extras.points(t) + " &8| &7Kills: &f" + t.kills,
                "&7Home: " + (t.home == null ? "&cnot set" : "&f" + t.home.getBlockX() + ", " + t.home.getBlockZ()),
                "&7Claims: &f" + t.claims.size()));
        int slot = 10;
        for (Map.Entry<UUID, Team.Role> e : t.members.entrySet()) {
            if (slot > 16) break;
            OfflinePlayer op = Bukkit.getOfflinePlayer(e.getKey());
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(op);
            head.setItemMeta(sm);
            boolean online = op.isOnline();
            String role = switch (e.getValue()) {
                case LEADER -> "&6Leader";
                case CAPTAIN -> "&eCaptain";
                default -> "&7Member";
            };
            ItemStack named = item(Material.PLAYER_HEAD, (online ? "&a" : "&7") + op.getName(), role, online ? "&aOnline" : "&8Offline",
                    leader && !e.getKey().equals(u) ? "&eLeft-click: promote/demote" : "", leader && !e.getKey().equals(u) ? "&cShift-right: kick" : "");
            named.setType(Material.PLAYER_HEAD);
            ItemMeta nm = named.getItemMeta();
            if (nm instanceof SkullMeta s2) s2.setOwningPlayer(op);
            named.setItemMeta(nm);
            String name = op.getName();
            int at = slot;
            m.inv.setItem(at, named);
            if (leader && !e.getKey().equals(u) && name != null) {
                Team.Role r = e.getValue();
                m.acts.put(at, () -> run(p, "f " + (r == Team.Role.CAPTAIN ? "demote " : "promote ") + name));
                m.acts.put(at + 1000, () -> run(p, "f kick " + name)); // shift-right
            }
            slot++;
        }
        put(m, 28, item(Material.RED_BED, "&c&lGo home", "&7Teleports after a short warmup.", "&8Moving or getting hit cancels it.", "", "&eClick: /f home"), () -> run(p, "f home"));
        put(m, 29, item(Material.COMPASS, "&f&lMap", "&7Claims near you.", "", "&eClick: /f map"), () -> run(p, "f map"));
        put(m, 30, item(Material.BOOK, "&f&lTeam info", "&7Members, DTR and home.", "", "&eClick: /f who"), () -> run(p, "f who"));
        put(m, 31, item(Material.GOLDEN_HOE, "&6&lClaim land", officer ? "&7Gets the claiming wand." : "&7Captains and the leader claim.", "", "&eClick: /f claim"), () -> run(p, "f claim"));
        put(m, 32, item(Material.WRITABLE_BOOK, "&a&lTeam chat", "&7Switch chat between team and public.", "", "&eClick: /f chat"), () -> run(p, "f chat"));
        put(m, 33, item(Material.TARGET, "&c&lFocus", "&7Mark an enemy for your team.", "", "&eClick for the command"), () -> suggest(p, "/f focus "));
        put(m, 34, item(Material.BEACON, "&b&lRally", "&7Mark where you stand for your team.", "", "&eClick: /f rally"), () -> run(p, "f rally"));
        put(m, 37, item(Material.PAPER, "&f&lInvite", officer ? "&7Invite a player." : "&7Captains and the leader invite.", "", "&eClick for the command"), () -> suggest(p, "/f invite "));
        put(m, 38, item(Material.LIGHT_WEIGHTED_PRESSURE_PLATE, "&e&lSet home", officer ? "&7Sets home where you stand (in your claim)." : "&7Captains and the leader set it.", "", "&eClick: /f sethome"), () -> run(p, "f sethome"));
        put(m, 39, item(Material.ENDER_PEARL, "&5&lStuck", "&7Out of someone's land after a long warmup.", "", "&eClick: /f stuck"), () -> run(p, "f stuck"));
        put(m, 40, item(Material.IRON_SWORD, "&c&lRaid log", "&7Who hit your base, and when.", "", "&eClick: /f raidlog"), () -> run(p, "f raidlog"));
        put(m, 41, item(Material.GOLD_INGOT, "&6&lTeam top", "&7Every team by points.", "", "&eClick: /f top"), () -> run(p, "f top"));
        put(m, 42, item(Material.MAP, "&f&lTeam quests", "&7Weekly goals for the team.", "", "&eClick: /f quests"), () -> run(p, "f quests"));
        put(m, 43, item(Material.OAK_DOOR, leader ? "&c&lDisband" : "&c&lLeave team", leader ? "&7Ends the team for good." : "&7Leave " + t.name + ".", "", "&cShift-click to confirm"),
                null);
        m.acts.put(43 + 2000, () -> run(p, leader ? "f disband" : "f leave"));
        put(m, 49, item(Material.BARRIER, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    private void put(Menu m, int slot, ItemStack it, Runnable r) {
        m.inv.setItem(slot, it);
        if (r != null) m.acts.put(slot, r);
    }

    private void run(Player p, String cmd) {
        p.closeInventory();
        p.performCommand(cmd);
    }

    private void suggest(Player p, String cmd) {
        p.closeInventory();
        p.sendMessage(EvadeHCF.c("&a» Click to start: &f" + cmd).clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand(cmd)));
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Runnable r;
        if (e.getClick().isShiftClick() && e.getClick().isRightClick() && m.acts.containsKey(e.getSlot() + 1000)) r = m.acts.get(e.getSlot() + 1000);
        else if (e.getClick().isShiftClick() && m.acts.containsKey(e.getSlot() + 2000)) r = m.acts.get(e.getSlot() + 2000);
        else r = m.acts.get(e.getSlot());
        if (r == null) return;
        if (e.getWhoClicked() instanceof Player p) p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        r.run();
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    // ================================================================ 11 golems, 12 chunk caps, 13 weather, 24 shulkers

    @EventHandler(ignoreCancelled = true)
    public void onGolem(CreatureSpawnEvent e) {
        if (on("no-villager-golems") && e.getEntityType() == EntityType.IRON_GOLEM && e.getSpawnReason() == CreatureSpawnEvent.SpawnReason.VILLAGE_DEFENSE
                && hcf.hcfRealm(e.getLocation().getWorld())) e.setCancelled(true);
    }

    private static final Map<Material, String> CAPPED = Map.of(Material.HOPPER, "hopper", Material.OBSERVER, "observer",
            Material.PISTON, "piston", Material.STICKY_PISTON, "piston");

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceCapped(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        Material m = b.getType();
        Player p = e.getPlayer();
        if (!hcf.hcfRealm(b.getWorld()) || EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE) return;
        if (m.name().endsWith("SHULKER_BOX") && on("no-shulkers")) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "Shulker boxes are turned off on the HCF map.");
            return;
        }
        if (m == Material.SPAWNER) {
            placeSpawner(e);
            return;
        }
        String kind = CAPPED.get(m);
        if (kind == null || !on("chunk-caps")) return;
        int max = cfg("chunk-caps." + kind, kind.equals("hopper") ? 32 : kind.equals("observer") ? 48 : 64);
        int have = count(b.getChunk(), kind) - 1; // the block being placed is already in the world
        if (have >= max) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "This chunk already has " + max + " " + kind + "s (the most allowed, to keep the server smooth).");
        }
    }

    private int count(Chunk c, String kind) {
        if (kind.equals("hopper")) {
            int n = 0;
            for (BlockState s : c.getTileEntities(b -> b.getType() == Material.HOPPER, false)) n++;
            return n;
        }
        ChunkSnapshot s = c.getChunkSnapshot(false, false, false);
        World w = c.getWorld();
        int n = 0;
        for (int x = 0; x < 16; x++)
            for (int z = 0; z < 16; z++) {
                int top = Math.min(w.getMaxHeight() - 1, s.getHighestBlockYAt(x, z) + 1);
                for (int y = w.getMinHeight(); y <= top; y++) {
                    Material m = s.getBlockType(x, y, z);
                    if (kind.equals("observer") ? m == Material.OBSERVER : m == Material.PISTON || m == Material.STICKY_PISTON) n++;
                }
            }
        return n;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCraftShulker(CraftItemEvent e) {
        if (!on("no-shulkers") || !(e.getWhoClicked() instanceof Player p) || !hcf.hcfRealm(p.getWorld())) return;
        if (e.getRecipe().getResult().getType().name().endsWith("SHULKER_BOX")) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "Shulker boxes are turned off on the HCF map.");
        }
    }

    void weather() {
        if (!on("no-rain")) return;
        for (World w : Bukkit.getWorlds()) {
            if (!w.getName().equals(hcf.worldName)) continue;
            w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
            w.setStorm(false);
            w.setThundering(false);
            w.setClearWeatherDuration(20 * 60 * 60 * 24);
        }
    }

    // ================================================================ 23 back-from-the-dead kit

    private final Set<UUID> diedOnMap = new HashSet<>();

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathMark(PlayerDeathEvent e) {
        if (on("death-kit") && hcf.hcfRealm(e.getEntity().getWorld()) && !e.getKeepInventory()) {
            diedOnMap.add(e.getEntity().getUniqueId());
            data.set("death-kit.pending." + e.getEntity().getUniqueId(), true);
            saveData();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawnKit(PlayerRespawnEvent e) {
        later(e.getPlayer(), 20L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldKit(PlayerChangedWorldEvent e) {
        later(e.getPlayer(), 30L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoinKit(PlayerJoinEvent e) {
        later(e.getPlayer(), 60L);
    }

    private void later(Player p, long ticks) {
        if (!on("death-kit")) return;
        if (!diedOnMap.contains(p.getUniqueId()) && !data.getBoolean("death-kit.pending." + p.getUniqueId(), false)) return;
        Bukkit.getScheduler().runTaskLater(hcf, () -> deathKit(p), ticks);
    }

    static ItemStack[] deathKitItems() {
        return new ItemStack[]{new ItemStack(Material.STONE_SWORD), new ItemStack(Material.STONE_PICKAXE), new ItemStack(Material.STONE_AXE),
                new ItemStack(Material.STONE_SHOVEL), new ItemStack(Material.COOKED_BEEF, 16), new ItemStack(Material.TORCH, 16)};
    }

    void deathKit(Player p) {
        UUID u = p.getUniqueId();
        if (!p.isOnline() || p.isDead() || !p.getWorld().getName().equals(hcf.worldName)) return;
        if (!diedOnMap.contains(u) && !data.getBoolean("death-kit.pending." + u, false)) return;
        int used = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && !it.getType().isAir()) used++;
        if (used > 3) return; // they came back with their stuff (a revive, a life): no kit, keep the flag for next time
        long last = data.getLong("death-kit.last." + u, 0L), now = System.currentTimeMillis();
        diedOnMap.remove(u);
        data.set("death-kit.pending." + u, null);
        if (now - last < cfg("death-kit-cooldown-minutes", 30) * 60_000L) {
            saveData();
            return;
        }
        data.set("death-kit.last." + u, now);
        saveData();
        if (hcf.hcfLayouts != null) hcf.hcfLayouts.give(p, "deathkit", new ArrayList<>(List.of(deathKitItems())));
        else p.getInventory().addItem(deathKitItems());
        EvadeHCF.msg(p, "&aBack from the dead: free stone tools, 16 steak and torches. &8(once every " + cfg("death-kit-cooldown-minutes", 30) + " minutes)");
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.7f, 1.1f);
    }

    // ================================================================ 25 crowbars and spawners

    ItemStack crowbar() {
        ItemStack it = item(Material.IRON_HOE, "&6&lCrowbar", "&7Right-click a spawner to pick it up.", "&7Uses left: &f1",
                "&8Wilderness, your own land, or a raidable team's.", "&8Place it back only in your own claim.");
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(crowbarKey, PersistentDataType.INTEGER, 1);
        it.setItemMeta(im);
        return it;
    }

    private boolean isCrowbar(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(crowbarKey, PersistentDataType.INTEGER);
    }

    ItemStack spawnerItem(EntityType type) {
        String n = type == null ? "Empty" : pretty(type.name());
        ItemStack it = item(Material.SPAWNER, "&e" + n + " Spawner", "&7Place it in your own claim.", "&8Max " + cfg("spawners-per-claim", 8) + " per claim.");
        ItemMeta im = it.getItemMeta();
        if (type != null) im.getPersistentDataContainer().set(spawnerKey, PersistentDataType.STRING, type.name());
        it.setItemMeta(im);
        return it;
    }

    static String pretty(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.toLowerCase(Locale.ROOT).split("_")) if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCrowbar(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || !isCrowbar(e.getItem())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (!on("crowbars")) {
            EvadeHCF.bad(p, "Crowbars are turned off.");
            return;
        }
        if (b.getType() != Material.SPAWNER) {
            EvadeHCF.bad(p, "Crowbars only pick up spawners.");
            return;
        }
        if (!hcf.overworld(b.getLocation()) || !b.getWorld().getName().equals(hcf.worldName)) {
            EvadeHCF.bad(p, "Crowbars only work on the HCF overworld. The Nether and End spawners stay where they are.");
            return;
        }
        EvadeHCF.Zone z = hcf.zone(b.getLocation());
        Team owner = hcf.claimAt(b.getLocation());
        Team mine = hcf.team(p);
        boolean ok = z == EvadeHCF.Zone.WILDERNESS || z == EvadeHCF.Zone.CLAIM && owner != null && (owner == mine || owner.raidable());
        if (!ok) {
            EvadeHCF.bad(p, z == EvadeHCF.Zone.CLAIM ? "That spawner is in " + (owner == null ? "someone's" : owner.name + "'s") + " land." : "You can't take spawners from spawn or the warzone.");
            return;
        }
        if (hcf.hasPvpTimer(p) && owner != null && owner != mine) {
            EvadeHCF.bad(p, "Not with a PvP timer.");
            return;
        }
        EntityType type = b.getState() instanceof CreatureSpawner cs ? cs.getSpawnedType() : null;
        b.setType(Material.AIR);
        b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), spawnerItem(type));
        b.getWorld().playSound(b.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 1.4f);
        b.getWorld().spawnParticle(Particle.BLOCK, b.getLocation().add(0.5, 0.5, 0.5), 30, 0.3, 0.3, 0.3, Material.SPAWNER.createBlockData());
        ItemStack bar = e.getItem();
        ItemMeta im = bar.getItemMeta();
        int uses = im.getPersistentDataContainer().getOrDefault(crowbarKey, PersistentDataType.INTEGER, 1) - 1;
        if (uses <= 0) {
            bar.setAmount(bar.getAmount() - 1);
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1f);
        } else {
            im.getPersistentDataContainer().set(crowbarKey, PersistentDataType.INTEGER, uses);
            bar.setItemMeta(im);
        }
        EvadeHCF.msg(p, "&ePicked up a " + (type == null ? "spawner" : pretty(type.name()) + " spawner") + "&7. Place it in your own claim.");
        hcf.getLogger().info("[crowbar] " + p.getName() + " took a " + type + " spawner at " + b.getX() + " " + b.getY() + " " + b.getZ());
    }

    private void placeSpawner(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlockPlaced();
        if (EvadeHCF.staff(p) && p.getGameMode() == GameMode.CREATIVE) return;
        Team mine = hcf.team(p), owner = hcf.claimAt(b.getLocation());
        if (!b.getWorld().getName().equals(hcf.worldName) || mine == null || owner != mine) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "Spawners can only go in your own team's claim on the HCF overworld.");
            return;
        }
        int max = cfg("spawners-per-claim", 8), have = 0;
        Team.Claim cl = null;
        for (Team.Claim c : mine.claims) if (c.contains(b.getX(), b.getZ())) cl = c;
        if (cl != null) {
            for (int cx = cl.x1() >> 4; cx <= cl.x2() >> 4; cx++)
                for (int cz = cl.z1() >> 4; cz <= cl.z2() >> 4; cz++) {
                    if (!b.getWorld().isChunkLoaded(cx, cz)) continue;
                    for (BlockState s : b.getWorld().getChunkAt(cx, cz).getTileEntities(x -> x.getType() == Material.SPAWNER, false)) {
                        Team.Claim fc = cl;
                        if (fc.contains(s.getX(), s.getZ()) && !s.getLocation().equals(b.getLocation())) have++;
                    }
                }
        }
        if (have >= max) {
            e.setCancelled(true);
            EvadeHCF.bad(p, "Your claim already has " + max + " spawners (the most allowed).");
            return;
        }
        String t = e.getItemInHand().hasItemMeta() ? e.getItemInHand().getItemMeta().getPersistentDataContainer().get(spawnerKey, PersistentDataType.STRING) : null;
        if (t == null) return;
        EntityType type;
        try {
            type = EntityType.valueOf(t);
        } catch (IllegalArgumentException ex) {
            return;
        }
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (b.getState() instanceof CreatureSpawner cs) {
                cs.setSpawnedType(type);
                cs.update(true, false);
            }
        });
        EvadeHCF.msg(p, "&aPlaced a " + pretty(type.name()) + " spawner &7(" + (have + 1) + "/" + max + " in this claim).");
    }

    /** A spawner broken by hand in your own claim drops itself again (so you can move it inside your base). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakOwnSpawner(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getType() != Material.SPAWNER || !on("crowbars") || !b.getWorld().getName().equals(hcf.worldName)) return;
        Team mine = hcf.team(e.getPlayer());
        if (mine == null || hcf.claimAt(b.getLocation()) != mine) return;
        EntityType type = b.getState() instanceof CreatureSpawner cs ? cs.getSpawnedType() : null;
        e.setExpToDrop(0);
        b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), spawnerItem(type));
    }

    void crowbarCommand(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.msg(s, "&6Crowbars &7are sold by the &fMerchant &7at spawn for shards. Right-click a spawner with one to pick it up.");
            return;
        }
        Player to = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : s instanceof Player p ? p : null;
        if (to == null) {
            EvadeHCF.bad(s, "/crowbar give <player>");
            return;
        }
        to.getInventory().addItem(crowbar());
        EvadeHCF.msg(s, "Gave " + to.getName() + " a crowbar.");
    }

    // ================================================================ 21 auto key-all on a new player record

    private void checkRecord() {
        if (!on("record-keyall")) return;
        int online = Bukkit.getOnlinePlayers().size(), record = data.getInt("record.online", 0);
        if (online <= record) return;
        data.set("record.online", online);
        data.set("record.at", System.currentTimeMillis());
        saveData();
        long last = data.getLong("record.last-keyall", 0L);
        if (online < cfg("record-keyall-min", 10) || System.currentTimeMillis() - last < cfg("record-keyall-hours", 6) * 3_600_000L) return;
        data.set("record.last-keyall", System.currentTimeMillis());
        saveData();
        Bukkit.broadcast(EvadeHCF.c("&c&lEVADE &8» &6&lNEW RECORD! &f" + online + " &7players online. Everyone gets a &fCommon Key&7. Thank you!"));
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "keyall hcf common 1");
        EvadeHCF.discord(":tada: New player record on Evade Network: **" + online + "** online. Everyone online got a Common Key.");
    }

    // ================================================================ 16 Discord roles (through EvadeDiscord)

    private String lastLeaders = "", lastChamps = "";

    private void discordRoles() {
        if (!on("discord-roles") || !Bukkit.getPluginManager().isPluginEnabled("EvadeDiscord")) return;
        // the leaders/champions hooks came in EvadeDiscord 1.4.0; older ones would just print their status
        String v = Bukkit.getPluginManager().getPlugin("EvadeDiscord").getPluginMeta().getVersion();
        if (v.compareTo("1.4") < 0) return;
        List<String> ids = new ArrayList<>();
        for (Team t : hcf.teams.values()) ids.add(t.leader.toString());
        Collections.sort(ids);
        String l = String.join(",", ids);
        if (!l.equals(lastLeaders) || minutes % 30 == 0) {
            lastLeaders = l;
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "evadediscord leaders " + (l.isEmpty() ? "-" : l));
        }
        if (hcf.hall == null) return;
        StringBuilder c = new StringBuilder();
        for (var e : hcf.hall.championsBySeason().entrySet()) {
            if (e.getValue().isEmpty()) continue;
            String cmd = "evadediscord champions " + e.getKey() + " " + String.join(",", e.getValue());
            c.append(cmd).append('\n');
        }
        String cs = c.toString();
        if (!cs.equals(lastChamps) || minutes % 30 == 0) {
            lastChamps = cs;
            for (String cmd : cs.split("\n")) if (!cmd.isBlank()) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        }
    }

    // ================================================================ 18 /mentor

    void mentorCommand(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            EvadeHCF.bad(s, "Players only.");
            return;
        }
        if (!on("mentors")) {
            EvadeHCF.bad(p, "Mentors are turned off.");
            return;
        }
        UUID u = p.getUniqueId();
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        int needH = cfg("mentor-min-hours", 10), newH = cfg("mentee-max-hours", 3);
        switch (sub) {
            case "join", "volunteer" -> {
                if (Ranks.hours(p) < needH) {
                    EvadeHCF.bad(p, "Mentors need " + needH + " hours of playtime first (you have " + Ranks.hours(p) + ").");
                    return;
                }
                data.set("mentor.volunteers." + u, p.getName());
                saveData();
                EvadeHCF.msg(p, "&aYou're a mentor now. &7New players who type &f/mentor &7can get paired with you. You get &b"
                        + cfg("mentor-shards", 30) + " shards &7when someone you mentor plays " + cfg("mentor-pay-hours", 2) + " hours. &8(/mentor quit)");
            }
            case "quit", "stop" -> {
                data.set("mentor.volunteers." + u, null);
                saveData();
                EvadeHCF.msg(p, "You're not a mentor any more.");
            }
            case "leave" -> {
                String m = data.getString("mentor.of." + u);
                if (m == null) {
                    EvadeHCF.bad(p, "You don't have a mentor.");
                    return;
                }
                data.set("mentor.of." + u, null);
                saveData();
                EvadeHCF.msg(p, "You left your mentor.");
            }
            case "list" -> {
                List<String> on = new ArrayList<>();
                for (Player o : Bukkit.getOnlinePlayers()) if (data.contains("mentor.volunteers." + o.getUniqueId())) on.add(o.getName());
                EvadeHCF.msg(p, "&7Mentors online: &f" + (on.isEmpty() ? "none right now" : String.join(", ", on)));
            }
            default -> {
                String cur = data.getString("mentor.of." + u);
                if (cur != null) {
                    OfflinePlayer m = Bukkit.getOfflinePlayer(UUID.fromString(cur));
                    EvadeHCF.msg(p, "&7Your mentor is &a" + m.getName() + (m.isOnline() ? " &7(online: &f/msg " + m.getName() + "&7)" : " &8(offline)") + "&7. &8/mentor leave");
                    return;
                }
                if (data.contains("mentor.volunteers." + u)) {
                    int n = 0;
                    var sec = data.getConfigurationSection("mentor.of");
                    if (sec != null) for (String k : sec.getKeys(false)) if (u.toString().equals(sec.getString(k))) n++;
                    EvadeHCF.msg(p, "&7You're a mentor with &f" + n + " &7player" + (n == 1 ? "" : "s") + ". &8/mentor quit to stop");
                    return;
                }
                if (Ranks.hours(p) >= newH) {
                    EvadeHCF.msg(p, "&7Mentors are for brand-new players. With " + needH + "+ hours you can &f/mentor join &7and help them.");
                    return;
                }
                Player best = null;
                int bestN = Integer.MAX_VALUE;
                String myIp = ip(p);
                for (Player o : Bukkit.getOnlinePlayers()) {
                    if (o == p || !data.contains("mentor.volunteers." + o.getUniqueId()) || Objects.equals(ip(o), myIp)) continue;
                    int n = 0;
                    var sec = data.getConfigurationSection("mentor.of");
                    if (sec != null) for (String k : sec.getKeys(false)) if (o.getUniqueId().toString().equals(sec.getString(k))) n++;
                    if (n < bestN) {
                        bestN = n;
                        best = o;
                    }
                }
                if (best == null) {
                    EvadeHCF.msg(p, "&7No mentor is online right now. Try again later, or ask in chat. &8(/mentor list)");
                    return;
                }
                data.set("mentor.of." + u, best.getUniqueId().toString());
                data.set("mentor.since." + u, Ranks.minutes(p));
                saveData();
                EvadeHCF.msg(p, "&aYour mentor is &f" + best.getName() + "&a. &7Say hi with &f/msg " + best.getName() + " hi&7. They can help with teams, claims, classes and events.");
                EvadeHCF.msg(best, "&a" + p.getName() + " &7is new and was paired with you. Say hi with &f/msg " + p.getName() + "&7!");
                best.playSound(best.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            }
        }
    }

    private static String ip(Player p) {
        var a = p.getAddress();
        return a == null || a.getAddress() == null ? null : a.getAddress().getHostAddress();
    }

    private void mentorTick() {
        if (!on("mentors")) return;
        var sec = data.getConfigurationSection("mentor.of");
        if (sec == null) return;
        int payH = cfg("mentor-pay-hours", 2);
        for (String k : new ArrayList<>(sec.getKeys(false))) {
            Player mentee = Bukkit.getPlayer(UUID.fromString(k));
            if (mentee == null || data.getBoolean("mentor.paid." + k, false)) continue;
            if (Ranks.minutes(mentee) < payH * 60L) continue;
            data.set("mentor.paid." + k, true);
            saveData();
            UUID mu = UUID.fromString(sec.getString(k));
            Player mentor = Bukkit.getPlayer(mu);
            if (mentor != null && Objects.equals(ip(mentor), ip(mentee))) continue;
            int n = cfg("mentor-shards", 30);
            if (mentor != null) {
                hcf.shop.add(mentor, n, "mentor: " + mentee.getName());
                EvadeHCF.msg(mentor, "&a" + mentee.getName() + " &7has played " + payH + " hours. Thanks for mentoring! &b+" + n + " shards");
            } else {
                data.set("mentor.owed." + mu, data.getInt("mentor.owed." + mu, 0) + n);
                saveData();
            }
        }
    }

    @EventHandler
    public void onMentorJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        int owed = data.getInt("mentor.owed." + p.getUniqueId(), 0);
        if (owed > 0) {
            data.set("mentor.owed." + p.getUniqueId(), null);
            saveData();
            Bukkit.getScheduler().runTaskLater(hcf, () -> {
                if (p.isOnline()) hcf.shop.add(p, owed, "mentoring");
            }, 60L);
        }
        if (!on("mentors") || p.hasPlayedBefore()) return;
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (p.isOnline()) EvadeHCF.msg(p, "&7New here? Type &a/mentor &7and a veteran player will show you the ropes.");
        }, 20L * 40);
    }

    // ================================================================ 19 F-Top feed for the website

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    String ftopJson() {
        List<Team> l = new ArrayList<>(hcf.teams.values());
        l.sort((x, y) -> hcf.extras.points(y) - hcf.extras.points(x));
        StringBuilder b = new StringBuilder("{\"updated\":").append(System.currentTimeMillis()).append(",\"teams\":[");
        for (int i = 0; i < Math.min(25, l.size()); i++) {
            Team t = l.get(i);
            if (i > 0) b.append(',');
            b.append("{\"rank\":").append(i + 1).append(",\"name\":\"").append(json(t.name)).append("\",\"points\":").append(hcf.extras.points(t))
                    .append(",\"kills\":").append(t.kills).append(",\"koth\":").append(hcf.extras.kothWins.getOrDefault(t.id, 0))
                    .append(",\"members\":").append(t.members.size()).append(",\"online\":").append(hcf.onlineCount(t))
                    .append(",\"raidable\":").append(t.raidable()).append('}');
        }
        b.append("],\"killers\":[");
        List<Object[]> k = hcf.progress == null ? List.of() : hcf.progress.topKillers(10);
        for (int i = 0; i < k.size(); i++) {
            if (i > 0) b.append(',');
            b.append("{\"rank\":").append(i + 1).append(",\"name\":\"").append(json(String.valueOf(k.get(i)[1]))).append("\",\"kills\":").append(k.get(i)[2]).append('}');
        }
        b.append("],\"online\":").append(Bukkit.getOnlinePlayers().size()).append('}');
        return b.toString();
    }

    private static String json(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private void siteSync() {
        String url = hcf.getConfig().getString("guide51.site-sync.url", ""), token = hcf.getConfig().getString("guide51.site-sync.token", "");
        if (url == null || url.isBlank() || token == null || token.isBlank()) return;
        String body = ftopJson();
        Bukkit.getScheduler().runTaskAsynchronously(hcf, () -> {
            try {
                HttpRequest r = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                        .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() / 100 != 2) hcf.getLogger().warning("F-Top site sync: HTTP " + res.statusCode());
            } catch (Exception ex) {
                hcf.getLogger().warning("F-Top site sync failed: " + ex.getMessage());
            }
        });
    }

    // ================================================================ claims near the guide's server builds

    /** Null, or why this claim can't go there (too close to an End portal or the Ore Mountain). */
    String claimProblem(Team.Claim cl) {
        return builds.claimProblem(cl);
    }

    // ================================================================ 15 HCF grid tab list (TAB layout placeholders)

    /** %evadehcf_ftop_1..10%, %evadehcf_member_1..8%, home, coords, facing, points, shards, lives, next_event, eotw. */
    String tab(OfflinePlayer op, Player p, Team t, String id) {
        if (id.startsWith("ftop_")) {
            int n = parseInt(id.substring(5)) - 1;
            List<Team> l = new ArrayList<>(hcf.teams.values());
            l.sort((x, y) -> hcf.extras.points(y) - hcf.extras.points(x));
            if (n < 0 || n >= l.size()) return "&8-";
            Team x = l.get(n);
            return (x == t ? "&a" : "&f") + x.name + " &c" + hcf.extras.points(x);
        }
        if (id.startsWith("member_")) {
            int n = parseInt(id.substring(7)) - 1;
            if (t == null || n < 0) return n == 0 && t == null ? "&7No team &8(/f create)" : "";
            List<UUID> l = new ArrayList<>(t.members.keySet());
            l.sort(Comparator.comparingInt((UUID u) -> t.members.get(u).ordinal()).reversed()
                    .thenComparing(u -> Bukkit.getPlayer(u) == null));
            if (n >= l.size()) return "";
            UUID u = l.get(n);
            Player m = Bukkit.getPlayer(u);
            String name = m != null ? m.getName() : Bukkit.getOfflinePlayer(u).getName();
            String star = t.members.get(u) == Team.Role.LEADER ? "**" : t.members.get(u).ordinal() > 0 ? "*" : "";
            return (m != null ? "&a" : "&7") + star + (name == null ? "?" : name);
        }
        switch (id) {
            case "home":
                return t == null || t.home == null ? "&7Not set" : t.home.getBlockX() + ", " + t.home.getBlockZ();
            case "coords":
                return p == null ? "" : p.getLocation().getBlockX() + ", " + p.getLocation().getBlockY() + ", " + p.getLocation().getBlockZ();
            case "facing": {
                if (p == null) return "";
                float y = (p.getLocation().getYaw() % 360 + 360) % 360;
                return new String[]{"S", "SW", "W", "NW", "N", "NE", "E", "SE"}[Math.round(y / 45f) % 8];
            }
            case "points":
                return t == null ? "0" : String.valueOf(hcf.extras.points(t));
            case "shards":
                return String.valueOf(hcf.shop.get(op.getUniqueId()));
            case "lives":
                return String.valueOf(hcf.extras.lives.getOrDefault(op.getUniqueId(), 0));
            case "eotw": {
                long left = hcf.seasons == null ? 0 : hcf.seasons.secsUntil("eotw-schedule");
                return left > 0 ? EvadeHCF.time(left) : "&7Not set";
            }
            default:
                return null;
        }
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
