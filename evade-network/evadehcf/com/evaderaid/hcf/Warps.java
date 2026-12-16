package com.evaderaid.hcf;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.*;

/**
 * /warp (John, Dec 15): a menu of the places in the realm you're standing in. HCF lists the spawn districts (crates,
 * market with the Black Market, class hall, hall of fame, events, parkour); KitPvP and the Hub list their spawn plus any
 * warps staff add with /warp set. Warps never leave your realm, only work from that realm's safe spawn, need you out of
 * combat, and take a 3 second warm-up that moving or taking damage cancels.
 */
final class Warps implements TabExecutor, Listener {
    record Warp(String id, String name, Material icon, Location at) {
    }

    private static final int WARMUP_TICKS = 60;
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;
    private final Map<UUID, BukkitTask> pending = new HashMap<>();
    private final Map<UUID, Location> startAt = new HashMap<>();

    Warps(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "warps.yml");
        y = YamlConfiguration.loadConfiguration(file);
        for (String c : new String[]{"warp", "warps"}) {
            var pc = hcf.getCommand(c);
            if (pc != null) {
                pc.setExecutor(this);
                pc.setTabCompleter(this);
            }
        }
    }

    // ---------------------------------------------------------------- realms

    static String realm(World w) {
        if (w == null) return "hcf";
        if (w.getName().equals("kitpvp")) return "kitpvp";
        if (w.getName().equals(Hub.WORLD)) return "hub";
        return "hcf";
    }

    /** Is this spot inside the realm's safe spawn, where warps may start and land? */
    boolean safeSpot(Location l) {
        return switch (realm(l.getWorld())) {
            case "kitpvp" -> hcf.kitpvp != null && hcf.kitpvp.safe(l);
            case "hub" -> true;
            default -> l.getWorld() == hcf.world() && hcf.inSafezone(l);
        };
    }

    /** 1.60.6 (John): warps also start from inside your own team's claim (still 3 s, still not in combat). */
    boolean inOwnClaim(Player p) {
        if (!realm(p.getWorld()).equals("hcf")) return false;
        Team mine = hcf.team(p), at = hcf.claimAt(p.getLocation());
        return mine != null && at != null && at == mine;
    }

    /** Where a warp may start: the realm's safe spawn, or your own claim on the HCF map. */
    boolean startSpot(Player p) {
        return safeSpot(p.getLocation()) || inOwnClaim(p);
    }

    boolean inCombat(Player p) {
        if (hcf.tagged(p)) return true;
        if (hcf.kitpvp != null && hcf.kitpvp.tagged(p)) return true;
        return hcf.districts != null && hcf.districts.inFight(p);
    }

    List<Warp> list(String realm) {
        List<Warp> out = new ArrayList<>();
        switch (realm) {
            case "hcf" -> {
                if (hcf.districts != null)
                    for (SpawnDistricts.Area a : SpawnDistricts.AREAS)
                        if (!a.id().equals("duels")) out.add(new Warp(a.id(), a.name(), a.icon(), null));
                // the two dimension gates on the spawn's north side: land a few steps in front, facing the gate
                if (hcf.spawnPortals != null && hcf.world() != null) {
                    World ow = hcf.world();
                    out.add(new Warp("nether", "&c&lNether Gate &8(walk in)", Material.NETHERRACK,
                            new Location(ow, SpawnPortals.NETHER_X + 0.5, SpawnPortals.FLOOR, SpawnPortals.PLANE_Z + 6.5, 180f, 0)));
                    out.add(new Warp("end", "&5&lEnd Gate &8(walk in)", Material.END_STONE,
                            new Location(ow, SpawnPortals.END_X + 0.5, SpawnPortals.FLOOR, SpawnPortals.PLANE_Z + 6.5, 180f, 0)));
                }
            }
            case "kitpvp" -> {
                if (hcf.kitpvp != null) {
                    Location sp = hcf.kitpvp.spawn();
                    out.add(new Warp("island", "&c&lKitPvP Island", Material.IRON_SWORD, sp));
                    // the island's own NPCs and boards, found by their tags, so the warps follow them if they move
                    addAt(out, sp, "duels", "&c&lDuels Board &8(/duel queue)", Material.DIAMOND_SWORD, "evade_duel_board");
                    addAt(out, sp, "kits", "&e&lKit Pad", Material.IRON_CHESTPLATE, "evade_kpnpc_kit_");
                    addAt(out, sp, "shop", "&a&lShop", Material.EMERALD, "evade_kpnpc_shop");
                    addAt(out, sp, "crates", "&6&lCrates & Keys", Material.TRIPWIRE_HOOK, "evade_kpnpc_keys");
                    addAt(out, sp, "quests", "&b&lDaily Quests", Material.WRITABLE_BOOK, "evade_kpnpc_quests");
                    addAt(out, sp, "events", "&d&lArena Events", Material.CLOCK, "evade_kpnpc_events");
                    addAt(out, sp, "stats", "&6&lStats & Hall of Fame", Material.PAPER, "evade_kpnpc_stats");
                }
            }
            case "hub" -> {
                Location sp = hcf.hubSpawn();
                out.add(new Warp("hub", "&4&lHub Spawn", Material.NETHER_STAR, sp));
                addAt(out, sp, "hcf", "&4&lHCF Portal", Material.DIAMOND_CHESTPLATE, "evade_npc_hcf");
                addAt(out, sp, "kitpvp", "&c&lKitPvP Portal", Material.IRON_SWORD, "evade_npc_kitpvp");
            }
        }
        ConfigurationSection s = y.getConfigurationSection(realm);
        if (s != null)
            for (String id : s.getKeys(false)) {
                ConfigurationSection w = s.getConfigurationSection(id);
                if (w == null) continue;
                World wd = Bukkit.getWorld(w.getString("world", ""));
                if (wd == null) continue;
                Material m = Material.matchMaterial(w.getString("icon", "ENDER_PEARL"));
                out.removeIf(x -> x.id().equals(id));
                out.add(new Warp(id, w.getString("name", id), m == null ? Material.ENDER_PEARL : m,
                        new Location(wd, w.getDouble("x"), w.getDouble("y"), w.getDouble("z"), (float) w.getDouble("yaw"), 0)));
            }
        return out;
    }

    /** Adds a warp 2 blocks in front of the entity with this tag (or tag prefix), on the floor, facing it. */
    private void addAt(List<Warp> out, Location spawn, String id, String name, Material icon, String tag) {
        if (spawn == null || spawn.getWorld() == null) return;
        World w = spawn.getWorld();
        org.bukkit.entity.Entity hit = null;
        for (org.bukkit.entity.Entity e : w.getEntities()) {
            for (String t : e.getScoreboardTags())
                if (t.equals(tag) || (tag.endsWith("_") && t.startsWith(tag))) {
                    hit = e;
                    break;
                }
            if (hit != null) break;
        }
        if (hit == null) return;
        Location e = hit.getLocation();
        double dx = spawn.getX() - e.getX(), dz = spawn.getZ() - e.getZ(), len = Math.max(1, Math.sqrt(dx * dx + dz * dz));
        for (double r = 2.5; r <= 6; r += 0.5) {
            int x = (int) Math.floor(e.getX() + dx / len * r), z = (int) Math.floor(e.getZ() + dz / len * r);
            int y = hcf.standY(w, x, z, (int) Math.floor(e.getY()) + 1);
            if (y == Integer.MIN_VALUE || Math.abs(y - e.getY()) > 6) continue;
            Location l = new Location(w, x + 0.5, y, z + 0.5);
            if (!safeSpot(l)) continue;
            l.setYaw((float) Math.toDegrees(Math.atan2(-(e.getX() - l.getX()), e.getZ() - l.getZ())));
            out.add(new Warp(id, name, icon, l));
            return;
        }
    }

    // ---------------------------------------------------------------- menu

    private static final class Menu implements InventoryHolder {
        Inventory inv;
        final List<Warp> warps = new ArrayList<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    void open(Player p) {
        String realm = realm(p.getWorld());
        List<Warp> ws = list(realm);
        Menu h = new Menu();
        int rows = Math.max(3, Math.min(6, (ws.size() + 8) / 7 + 2));
        h.inv = Bukkit.createInventory(h, rows * 9, EvadeHCF.c("&4&lᴡᴀʀᴘꜱ &8» &0" + (realm.equals("hcf") ? "HCF" : realm.equals("kitpvp") ? "KitPvP" : "Hub")));
        ItemStack pane = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.displayName(EvadeHCF.c(" "));
        pane.setItemMeta(pm);
        for (int i = 0; i < rows * 9; i++) h.inv.setItem(i, pane);
        int slot = 10;
        for (Warp w : ws) {
            if (slot % 9 == 8) slot += 2;
            if (slot >= rows * 9 - 9) break;
            ItemStack it = new ItemStack(w.icon());
            ItemMeta m = it.getItemMeta();
            m.displayName(EvadeHCF.c(w.name()).decoration(TextDecoration.ITALIC, false));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            SpawnDistricts.Area a = SpawnDistricts.area(w.id());
            if (realm.equals("hcf") && a != null) lore.add(EvadeHCF.c("&7" + a.blurb()).decoration(TextDecoration.ITALIC, false));
            lore.add(EvadeHCF.c("").decoration(TextDecoration.ITALIC, false));
            lore.add(EvadeHCF.c("&e» Click to warp &8(3s, stand still)").decoration(TextDecoration.ITALIC, false));
            m.lore(lore);
            it.setItemMeta(m);
            h.inv.setItem(slot, it);
            h.warps.add(w);
            slot++;
        }
        p.openInventory(h.inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        ItemStack it = e.getCurrentItem();
        if (it == null || it.getType() == Material.BLACK_STAINED_GLASS_PANE) return;
        int idx = 0;
        for (int s = 10; s < e.getInventory().getSize(); s++) {
            if (s % 9 == 0 || s % 9 == 8) continue;
            if (s == e.getSlot()) break;
            idx++;
        }
        if (idx >= h.warps.size()) return;
        p.closeInventory();
        start(p, h.warps.get(idx));
    }

    // ---------------------------------------------------------------- warping

    void start(Player p, Warp w) {
        if (!startSpot(p)) {
            EvadeHCF.bad(p, "Warps only work from spawn or your own claim. Use &f/spawn &cor &f/f home&c first.");
            return;
        }
        if (inCombat(p)) {
            EvadeHCF.bad(p, "Not while you're in combat.");
            return;
        }
        if (w.at() != null && (w.at().getWorld() != p.getWorld() || !safeSpot(w.at()))) {
            EvadeHCF.bad(p, "That warp isn't in this realm's spawn.");
            return;
        }
        cancel(p, null);
        startAt.put(p.getUniqueId(), p.getLocation().clone());
        EvadeHCF.msg(p, "Warping to " + w.name() + "&7 in 3 seconds. Don't move.");
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.4f);
        pending.put(p.getUniqueId(), Bukkit.getScheduler().runTaskLater(hcf, () -> {
            pending.remove(p.getUniqueId());
            startAt.remove(p.getUniqueId());
            if (!p.isOnline()) return;
            if (inCombat(p) || !startSpot(p)) {
                EvadeHCF.bad(p, "Warp cancelled.");
                return;
            }
            if (w.at() == null) {
                hcf.districts.go(p, w.id(), true);
                return;
            }
            p.teleport(w.at());
            p.sendActionBar(EvadeHCF.c(w.name()));
            p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
        }, WARMUP_TICKS));
    }

    void cancel(Player p, String why) {
        BukkitTask t = pending.remove(p.getUniqueId());
        startAt.remove(p.getUniqueId());
        if (t != null) {
            t.cancel();
            if (why != null) EvadeHCF.bad(p, "Warp cancelled: " + why + ".");
        }
    }

    boolean warping(Player p) {
        return pending.containsKey(p.getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location s = startAt.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        Location to = e.getTo();
        if (to.getWorld() != s.getWorld() || to.distanceSquared(s) > 0.36) cancel(e.getPlayer(), "you moved");
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && pending.containsKey(p.getUniqueId())) cancel(p, "you took damage");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cancel(e.getPlayer(), null);
    }

    // ---------------------------------------------------------------- command

    /** Short names players type, per realm, mapped to the real warp id. */
    static final Map<String, String> ALIAS = Map.ofEntries(
            Map.entry("hcf:hof", "fame"), Map.entry("hcf:hall", "fame"), Map.entry("hcf:halloffame", "fame"),
            Map.entry("hcf:spawn", "plaza"), Map.entry("hcf:shop", "market"), Map.entry("hcf:blacksmith", "market"),
            Map.entry("hcf:koth", "events"), Map.entry("hcf:crate", "crates"), Map.entry("hcf:keys", "crates"),
            Map.entry("hcf:class", "classes"), Map.entry("hcf:kits", "classes"), Map.entry("hcf:the_end", "end"),
            Map.entry("kitpvp:hof", "stats"), Map.entry("kitpvp:spawn", "island"), Map.entry("kitpvp:keys", "crates"));

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player p)) {
            EvadeHCF.bad(s, "Players only.");
            return true;
        }
        String realm = realm(p.getWorld());
        if (a.length >= 2 && a[0].equalsIgnoreCase("set") && EvadeHCF.staff(p)) {
            if (!safeSpot(p.getLocation())) {
                EvadeHCF.bad(p, "Stand inside this realm's spawn to set a warp.");
                return true;
            }
            String id = a[1].toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
            String name = a.length > 2 ? String.join(" ", Arrays.copyOfRange(a, 2, a.length)) : "&c&l" + a[1];
            Material icon = p.getInventory().getItemInMainHand().getType();
            Location l = p.getLocation();
            String k = realm + "." + id;
            y.set(k + ".name", name);
            y.set(k + ".icon", (icon.isAir() ? Material.ENDER_PEARL : icon).name());
            y.set(k + ".world", l.getWorld().getName());
            y.set(k + ".x", Math.floor(l.getX()) + 0.5);
            y.set(k + ".y", (double) l.getBlockY());
            y.set(k + ".z", Math.floor(l.getZ()) + 0.5);
            y.set(k + ".yaw", (double) Math.round(l.getYaw() / 45f) * 45);
            save();
            EvadeHCF.msg(p, "Warp &f" + id + "&7 set here for " + realm + ". The item in your hand is its icon.");
            return true;
        }
        if (a.length >= 2 && (a[0].equalsIgnoreCase("del") || a[0].equalsIgnoreCase("delete")) && EvadeHCF.staff(p)) {
            String id = a[1].toLowerCase(Locale.ROOT);
            if (y.contains(realm + "." + id)) {
                y.set(realm + "." + id, null);
                save();
                EvadeHCF.msg(p, "Warp &f" + id + "&7 removed from " + realm + ".");
            } else EvadeHCF.bad(p, "No staff warp called " + id + " in " + realm + ".");
            return true;
        }
        if (a.length >= 1) {
            String want = ALIAS.getOrDefault(realm + ":" + a[0].toLowerCase(Locale.ROOT), a[0]);
            for (Warp w : list(realm))
                if (w.id().equalsIgnoreCase(want) || EvadeHCF.strip(w.name()).equalsIgnoreCase(String.join(" ", a))) {
                    start(p, w);
                    return true;
                }
            EvadeHCF.bad(p, "No warp called " + a[0] + " here. Use &f/warp&c to see them.");
            return true;
        }
        open(p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player p) || a.length != 1) return List.of();
        List<String> out = new ArrayList<>();
        for (Warp w : list(realm(p.getWorld()))) if (w.id().startsWith(a[0].toLowerCase(Locale.ROOT))) out.add(w.id());
        if (EvadeHCF.staff(p)) for (String x : new String[]{"set", "del"}) if (x.startsWith(a[0].toLowerCase(Locale.ROOT))) out.add(x);
        return out;
    }

    private void save() {
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("warps.yml: " + e);
        }
    }
}
