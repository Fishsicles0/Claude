package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.util.*;

/**
 * X3 + X23: "Your map". Every HCF map counts, per player: kills, deaths, best streak, damage dealt, ores mined (placed
 * ores never count), event wins, KOTH caps, active minutes, and kills, deaths and minutes per class. /recap shows your
 * card at any time, /recap top shows the map's best (top killer, top miner, best Bard...), /stats shows your best class.
 * When EOTW starts every player gets their card, and the map's highlights go to Discord. Cosmetic only: no rewards.
 * The counts start again when a new map starts (a new SOTW), like the Gulag and MOTW counts.
 */
final class MapRecap implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private YamlConfiguration y;
    /** uuid -> counter -> value, for this map. */
    private final Map<UUID, Map<String, Integer>> c = new HashMap<>();
    private final Map<UUID, Integer> streak = new HashMap<>();
    private final LinkedHashSet<String> placedOres = new LinkedHashSet<>();
    private boolean eotwSent;

    static final String[] CLASSES = {"archer", "bard", "rogue", "miner", "mage", "none"};
    private static final Map<Material, String> ORES = new EnumMap<>(Material.class);

    static {
        ORES.put(Material.DIAMOND_ORE, "diamond");
        ORES.put(Material.DEEPSLATE_DIAMOND_ORE, "diamond");
        ORES.put(Material.EMERALD_ORE, "emerald");
        ORES.put(Material.DEEPSLATE_EMERALD_ORE, "emerald");
        ORES.put(Material.GOLD_ORE, "gold");
        ORES.put(Material.DEEPSLATE_GOLD_ORE, "gold");
        ORES.put(Material.NETHER_GOLD_ORE, "gold");
        ORES.put(Material.IRON_ORE, "iron");
        ORES.put(Material.DEEPSLATE_IRON_ORE, "iron");
        ORES.put(Material.ANCIENT_DEBRIS, "debris");
        ORES.put(Material.LAPIS_ORE, "lapis");
        ORES.put(Material.DEEPSLATE_LAPIS_ORE, "lapis");
        ORES.put(Material.REDSTONE_ORE, "redstone");
        ORES.put(Material.DEEPSLATE_REDSTONE_ORE, "redstone");
        ORES.put(Material.COAL_ORE, "coal");
        ORES.put(Material.DEEPSLATE_COAL_ORE, "coal");
    }

    MapRecap(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "recap.yml");
        y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection p = y.getConfigurationSection("p");
        if (p != null) for (String k : p.getKeys(false)) {
            try {
                Map<String, Integer> m = new HashMap<>();
                ConfigurationSection s = p.getConfigurationSection(k);
                if (s != null) for (String key : s.getKeys(false)) m.put(key, s.getInt(key));
                c.put(UUID.fromString(k), m);
            } catch (IllegalArgumentException ignored) {
            }
        }
        placedOres.addAll(y.getStringList("placed"));
        eotwSent = y.getBoolean("eotw-sent");
        // the active-minute and class-minute clock
        Bukkit.getScheduler().runTaskTimer(hcf, this::minute, 1200L, 1200L);
        // EOTW can be started by staff or by Seasons: notice it starting, once per map
        Bukkit.getScheduler().runTaskTimer(hcf, this::watchEotw, 100L, 100L);
    }

    boolean on() {
        return hcf.getConfig().getBoolean("map-recap.enabled", true);
    }

    /** A new map starts when a new SOTW is set: the counts begin again then. */
    private void checkMap() {
        String map = String.valueOf(hcf.sotwEnd);
        if (map.equals(y.getString("map"))) return;
        boolean first = y.getString("map") == null;
        y.set("map", map);
        if (!first) {
            c.clear();
            streak.clear();
            placedOres.clear();
            eotwSent = false;
        }
        dirty();
    }

    private void dirty() {
        y.set("p", null);
        for (var e : c.entrySet())
            for (var k : e.getValue().entrySet()) y.set("p." + e.getKey() + "." + k.getKey(), k.getValue());
        y.set("placed", new ArrayList<>(placedOres));
        y.set("eotw-sent", eotwSent);
        SafeStore.mark(y, file);
    }

    private void add(UUID u, String key, int n) {
        if (!on()) return;
        checkMap();
        c.computeIfAbsent(u, k -> new HashMap<>()).merge(key, n, Integer::sum);
    }

    private void max(UUID u, String key, int v) {
        Map<String, Integer> m = c.computeIfAbsent(u, k -> new HashMap<>());
        if (v > m.getOrDefault(key, 0)) m.put(key, v);
    }

    int get(UUID u, String key) {
        Map<String, Integer> m = c.get(u);
        return m == null ? 0 : m.getOrDefault(key, 0);
    }

    private String cls(Player p) {
        Classes.Kit k = hcf.classes == null ? null : hcf.classes.kitOf(p);
        return k == null ? "none" : k.name().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- counting

    private void minute() {
        if (!on()) return;
        boolean any = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!hcf.inMap(p.getLocation()) || hcf.shop.afk(p)) continue;
            add(p.getUniqueId(), "minutes", 1);
            String k = cls(p);
            if (!k.equals("none")) add(p.getUniqueId(), "class." + k + ".minutes", 1);
            any = true;
        }
        if (any) dirty();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        if (!on() || !hcf.inMap(v.getLocation())) return;
        add(v.getUniqueId(), "deaths", 1);
        add(v.getUniqueId(), "class." + cls(v) + ".deaths", 1);
        streak.remove(v.getUniqueId());
        if (k != null && k != v) {
            add(k.getUniqueId(), "kills", 1);
            add(k.getUniqueId(), "class." + cls(k) + ".kills", 1);
            int s = streak.merge(k.getUniqueId(), 1, Integer::sum);
            max(k.getUniqueId(), "streak", s);
        }
        dirty();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!on() || !(e.getEntity() instanceof Player v) || !hcf.inMap(v.getLocation())) return;
        Entity d = e.getDamager();
        Player a = d instanceof Player pl ? pl : d instanceof Projectile pr && pr.getShooter() instanceof Player pl2 ? pl2 : null;
        if (a == null || a == v) return;
        Team ta = hcf.team(a);
        if (ta != null && ta == hcf.team(v)) return;
        // tenths of a heart, capped at what the victim had left, so overkill doesn't pad it
        double dmg = Math.min(e.getFinalDamage(), v.getHealth() + v.getAbsorptionAmount());
        if (dmg > 0) add(a.getUniqueId(), "damage", (int) Math.round(dmg * 10));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!ORES.containsKey(e.getBlock().getType()) || !hcf.inMap(e.getBlock().getLocation())) return;
        placedOres.add(key(e.getBlock()));
        while (placedOres.size() > 5000) placedOres.remove(placedOres.iterator().next());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMine(BlockBreakEvent e) {
        String ore = ORES.get(e.getBlock().getType());
        if (ore == null || !on() || !hcf.inMap(e.getBlock().getLocation())) return;
        if (placedOres.remove(key(e.getBlock()))) return;
        add(e.getPlayer().getUniqueId(), "ore." + ore, 1);
        if (ore.equals("diamond") || ore.equals("emerald") || ore.equals("debris")) dirty();
    }

    private static String key(Block b) {
        return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
    }

    /** Called with Progress.eventWin: KOTH, Stairway, Core, Conquest, Citadel and tournament wins. */
    void eventWin(Player p) {
        add(p.getUniqueId(), "events", 1);
        dirty();
    }

    void kothCap(Player p) {
        add(p.getUniqueId(), "koth", 1);
        dirty();
    }

    // ---------------------------------------------------------------- the card

    private static String n(int v) {
        return String.format(Locale.ROOT, "%,d", v);
    }

    /** {class, kills} of the class this player got the most kills with this map, or null. */
    String[] bestClass(UUID u) {
        String best = null;
        int bk = 0;
        for (String k : CLASSES) {
            if (k.equals("none")) continue;
            int v = get(u, "class." + k + ".kills");
            if (v > bk) {
                bk = v;
                best = k;
            }
        }
        return best == null ? null : new String[]{best, String.valueOf(bk)};
    }

    private static String nice(String k) {
        return Character.toUpperCase(k.charAt(0)) + k.substring(1);
    }

    void card(CommandSender to, UUID u, String name, boolean final_) {
        checkMap();
        int kills = get(u, "kills"), deaths = get(u, "deaths");
        to.sendMessage(EvadeHCF.c("&4&m        &r &c&l" + (final_ ? "YOUR MAP, THE END" : "YOUR MAP SO FAR") + " &4&m        "));
        if (!to.getName().equals(name)) to.sendMessage(EvadeHCF.c(" &7Player: &f" + name));
        to.sendMessage(EvadeHCF.c(" &7Kills &a" + n(kills) + " &8| &7Deaths &c" + n(deaths) + " &8| &7KDR &f"
                + String.format(Locale.ROOT, "%.2f", deaths == 0 ? kills : kills / (double) deaths) + " &8| &7Best streak &f" + get(u, "streak")));
        to.sendMessage(EvadeHCF.c(" &7Damage dealt &f" + n(get(u, "damage") / 20) + " hearts &8| &7Played &f" + EvadeHCF.time(get(u, "minutes") * 60L)));
        to.sendMessage(EvadeHCF.c(" &7Ores: &b" + n(get(u, "ore.diamond")) + " diamond &8| &a" + n(get(u, "ore.emerald")) + " emerald &8| &6"
                + n(get(u, "ore.gold")) + " gold &8| &f" + n(get(u, "ore.iron")) + " iron" + (get(u, "ore.debris") > 0 ? " &8| &4" + get(u, "ore.debris") + " debris" : "")));
        to.sendMessage(EvadeHCF.c(" &7Event wins &e" + get(u, "events") + " &8| &7KOTH caps &e" + get(u, "koth")));
        StringBuilder cl = new StringBuilder();
        for (String k : CLASSES) {
            if (k.equals("none")) continue;
            int m = get(u, "class." + k + ".minutes"), ki = get(u, "class." + k + ".kills"), de = get(u, "class." + k + ".deaths");
            if (m == 0 && ki == 0 && de == 0) continue;
            if (cl.length() > 0) cl.append(" &8| ");
            cl.append("&f").append(nice(k)).append(" &7").append(ki).append("k/").append(de).append("d ").append(EvadeHCF.time(m * 60L));
        }
        to.sendMessage(EvadeHCF.c(" &7Classes: " + (cl.length() == 0 ? "&8none worn yet" : cl.toString())));
        OfflinePlayer o = Bukkit.getOfflinePlayer(u);
        Team t = hcf.team(u);
        if (t != null) {
            List<Team> ts = new ArrayList<>(hcf.teams.values());
            ts.sort((x, z) -> Integer.compare(hcf.extras.points(z), hcf.extras.points(x)));
            to.sendMessage(EvadeHCF.c(" &7Team &f" + t.name + " &8- &c#" + (ts.indexOf(t) + 1) + " &7of " + ts.size() + " (&f" + hcf.extras.points(t) + " pts&7)"));
        } else if (o.isOnline()) to.sendMessage(EvadeHCF.c(" &7No team. &f/lff &7finds one."));
        to.sendMessage(EvadeHCF.c(" &8/recap top: the map's best players"));
    }

    private record Best(String title, String key, String unit) {
    }

    private static final List<Best> BEST = List.of(
            new Best("Top killer", "kills", "kills"),
            new Best("Longest streak", "streak", "kills in a row"),
            new Best("Most damage", "damage", "hearts"),
            new Best("Top miner", "ore.diamond", "diamonds"),
            new Best("Event hunter", "events", "event wins"),
            new Best("Best Archer", "class.archer.kills", "kills"),
            new Best("Best Bard", "class.bard.kills", "kills"),
            new Best("Best Rogue", "class.rogue.kills", "kills"),
            new Best("Best Miner", "class.miner.minutes", "worn"),
            new Best("Best Mage", "class.mage.kills", "kills"));

    /** The map's best: {title, name, value text}. */
    List<String[]> highlights() {
        checkMap();
        List<String[]> out = new ArrayList<>();
        for (Best b : BEST) {
            UUID best = null;
            int bv = 0;
            for (var e : c.entrySet()) {
                int v = e.getValue().getOrDefault(b.key(), 0);
                if (v > bv) {
                    bv = v;
                    best = e.getKey();
                }
            }
            if (best == null) continue;
            String name = Bukkit.getOfflinePlayer(best).getName();
            String val = b.key().equals("damage") ? n(bv / 20) + " " + b.unit() : b.unit().equals("worn") ? EvadeHCF.time(bv * 60L) + " worn" : n(bv) + " " + b.unit();
            out.add(new String[]{b.title(), name == null ? "?" : name, val});
        }
        return out;
    }

    void top(CommandSender s) {
        s.sendMessage(EvadeHCF.c("&4&m        &r &c&lTHIS MAP'S BEST &4&m        "));
        List<String[]> h = highlights();
        if (h.isEmpty()) s.sendMessage(EvadeHCF.c(" &7Nothing yet. Go make history."));
        for (String[] r : h) s.sendMessage(EvadeHCF.c(" &7" + r[0] + ": &f" + r[1] + " &8(" + r[2] + ")"));
    }

    void command(CommandSender s, String[] a) {
        if (!on()) {
            EvadeHCF.bad(s, "Map recaps are off.");
            return;
        }
        if (a.length > 0 && (a[0].equalsIgnoreCase("top") || a[0].equalsIgnoreCase("best"))) {
            top(s);
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("send") && EvadeHCF.staff(s)) { // staff: send the end-of-map cards now
            sendAll(true);
            EvadeHCF.msg(s, "Sent every online player their map recap and posted the highlights.");
            return;
        }
        if (a.length > 0) {
            OfflinePlayer o = Bukkit.getOfflinePlayerIfCached(a[0]);
            if (o == null || !c.containsKey(o.getUniqueId())) {
                EvadeHCF.bad(s, a[0] + " hasn't played this map.");
                return;
            }
            card(s, o.getUniqueId(), o.getName() == null ? a[0] : o.getName(), hcf.eotw);
            return;
        }
        if (!(s instanceof Player p)) {
            top(s);
            return;
        }
        card(p, p.getUniqueId(), p.getName(), hcf.eotw);
    }

    /** One line for /stats: your best class this map. */
    String statsLine(UUID u) {
        String[] b = bestClass(u);
        return b == null ? null : "&7Best class this map: &f" + nice(b[0]) + " &8(" + b[1] + " kills)";
    }

    // ---------------------------------------------------------------- end of the map

    private void watchEotw() {
        if (!on()) return;
        // EOTW was stopped (started by mistake, or staff ended it early): send the cards again next time it starts
        if (!hcf.eotw && eotwSent) {
            eotwSent = false;
            for (var m : c.values()) m.remove("seen-final");
            dirty();
            return;
        }
        if (!hcf.eotw || eotwSent) return;
        sendAll(false);
    }

    private void sendAll(boolean byStaff) {
        eotwSent = true;
        dirty();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!c.containsKey(p.getUniqueId())) continue;
            card(p, p.getUniqueId(), p.getName(), true);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
        }
        List<String[]> h = highlights();
        if (!h.isEmpty() && hcf.getConfig().getBoolean("map-recap.discord", true)) {
            StringBuilder sb = new StringBuilder(":scroll: **This map's best**");
            for (String[] r : h) sb.append("\n").append(r[0]).append(": **").append(r[1]).append("** (").append(r[2]).append(")");
            EvadeHCF.discord(sb.toString());
        }
        hcf.getLogger().info("Map recap sent to " + Bukkit.getOnlinePlayers().size() + " online players" + (byStaff ? " (by staff)" : " (EOTW started)") + ".");
    }

    /** Players who log in during EOTW get their card once too. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!on() || !hcf.eotw || !eotwSent) return;
        Player p = e.getPlayer();
        UUID u = p.getUniqueId();
        if (!c.containsKey(u) || get(u, "seen-final") > 0) return;
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (!p.isOnline()) return;
            card(p, u, p.getName(), true);
            add(u, "seen-final", 1);
            dirty();
        }, 80L);
    }
}
