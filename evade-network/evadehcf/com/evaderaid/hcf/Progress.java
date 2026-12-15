package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.time.LocalDate;
import java.util.*;

/** Player stats (kills, deaths, best killstreak) and three daily missions that pay shards, with a key for doing all three. */
final class Progress implements Listener {
    private final EvadeHCF hcf;
    final Map<UUID, int[]> stats = new HashMap<>(); // kills, deaths, streak, best streak
    final Map<UUID, String> names = new HashMap<>();

    record Mission(String id, String text, int goal, int reward, Material icon) {
    }

    private static final List<Mission> POOL = List.of(
            new Mission("kills", "Kill %d players", 2, 15, Material.IRON_SWORD),
            new Mission("diamonds", "Mine %d diamond ore", 16, 10, Material.DIAMOND_ORE),
            new Mission("iron", "Mine %d iron ore", 48, 8, Material.IRON_ORE),
            new Mission("gold", "Mine %d gold ore", 24, 8, Material.GOLD_ORE),
            new Mission("cane", "Harvest %d sugar cane", 64, 6, Material.SUGAR_CANE),
            new Mission("mobs", "Kill %d hostile mobs", 30, 6, Material.ZOMBIE_HEAD),
            new Mission("active", "Play %d active minutes on the map", 45, 8, Material.CLOCK),
            new Mission("wart", "Harvest %d nether wart", 32, 6, Material.NETHER_WART),
            new Mission("event", "Win %d event (KOTH, Stairway, Core...)", 1, 25, Material.BEACON));
    private String day = "";
    private List<Mission> today = new ArrayList<>();
    private final Map<UUID, Map<String, Integer>> prog = new HashMap<>();
    private final Map<UUID, Set<String>> done = new HashMap<>();
    private final Map<UUID, Integer> activeSecs = new HashMap<>();

    Progress(EvadeHCF hcf) {
        this.hcf = hcf;
        YamlConfiguration y = hcf.pendingKoth;
        if (y != null) {
            ConfigurationSection s = y.getConfigurationSection("stats");
            if (s != null) for (String k : s.getKeys(false)) {
                List<Integer> l = s.getIntegerList(k + ".v");
                int[] v = new int[4];
                for (int i = 0; i < 4 && i < l.size(); i++) v[i] = l.get(i);
                stats.put(UUID.fromString(k), v);
                names.put(UUID.fromString(k), s.getString(k + ".name", "?"));
            }
            day = y.getString("missions.day", "");
            ConfigurationSection m = y.getConfigurationSection("missions.p");
            if (m != null) for (String k : m.getKeys(false)) {
                Map<String, Integer> mp = new HashMap<>();
                ConfigurationSection ms = m.getConfigurationSection(k + ".c");
                if (ms != null) for (String id : ms.getKeys(false)) mp.put(id, ms.getInt(id));
                prog.put(UUID.fromString(k), mp);
                done.put(UUID.fromString(k), new HashSet<>(m.getStringList(k + ".d")));
            }
        }
        roll(false);
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    void save(YamlConfiguration y) {
        stats.forEach((u, v) -> {
            y.set("stats." + u + ".v", List.of(v[0], v[1], v[2], v[3]));
            y.set("stats." + u + ".name", names.getOrDefault(u, "?"));
        });
        y.set("missions.day", day);
        prog.forEach((u, mp) -> mp.forEach((id, n) -> y.set("missions.p." + u + ".c." + id, n)));
        done.forEach((u, d) -> y.set("missions.p." + u + ".d", new ArrayList<>(d)));
    }

    /** Today's three missions are the same for everyone and change at midnight ET. */
    private void roll(boolean announce) {
        String d = LocalDate.now(hcf.extras.zone).toString();
        List<Mission> l = new ArrayList<>(POOL);
        Collections.shuffle(l, new Random(d.hashCode()));
        today = new ArrayList<>(l.subList(0, 3));
        if (!d.equals(day)) {
            day = d;
            prog.clear();
            done.clear();
            if (announce) Bukkit.broadcast(EvadeHCF.c("&e&lMissions &7New daily missions are up. &f/missions"));
        }
    }

    private void tick() {
        if (!LocalDate.now(hcf.extras.zone).toString().equals(day)) roll(true);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (hcf.shop.afk(p) || !hcf.inMap(p.getLocation())) continue;
            if (activeSecs.merge(p.getUniqueId(), 1, Integer::sum) % 60 == 0) add(p, "active", 1);
        }
    }

    void add(Player p, String id, int n) {
        Mission m = null;
        for (Mission x : today) if (x.id().equals(id)) m = x;
        if (m == null) return;
        Set<String> d = done.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
        if (d.contains(id)) return;
        int v = prog.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).merge(id, n, Integer::sum);
        if (v >= m.goal()) {
            d.add(id);
            hcf.shop.add(p, m.reward(), "mission");
            EvadeHCF.msg(p, "&e&lMission done: &f" + String.format(m.text(), m.goal()) + " &a(+" + m.reward() + " shards)");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.5f);
            if (d.size() >= today.size()) {
                hcf.spawnExtras.giveKey(p, 0, 1, "all daily missions");
                EvadeHCF.msg(p, "&e&lAll three missions done today! &aBonus Common key.");
            }
            hcf.save();
        }
    }

    List<Mission> today() {
        return today;
    }

    void eventWin(Player p) {
        add(p, "event", 1);
        if (hcf.recap != null) hcf.recap.eventWin(p);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        if (!hcf.inMap(v.getLocation())) return;
        int[] vs = stats.computeIfAbsent(v.getUniqueId(), x -> new int[4]);
        names.put(v.getUniqueId(), v.getName());
        vs[1]++;
        // guide EvadeStats: a big streak ending is news too (KitPvP already says it)
        if (vs[2] >= 5 && k != null && k != v)
            Bukkit.broadcast(EvadeHCF.c("&c&lKillstreak &f" + k.getName() + " &7ended &f" + v.getName() + "&7's &c" + vs[2] + " &7kill streak!"));
        vs[2] = 0;
        if (k != null && k != v) {
            int[] ks = stats.computeIfAbsent(k.getUniqueId(), x -> new int[4]);
            names.put(k.getUniqueId(), k.getName());
            ks[0]++;
            ks[2]++;
            if (ks[2] > ks[3]) ks[3] = ks[2];
            if (ks[2] == 3 || ks[2] == 5 || ks[2] % 10 == 0)
                Bukkit.broadcast(EvadeHCF.c("&c&lKillstreak &f" + k.getName() + " &7is on a &c" + ks[2] + " &7kill streak!"));
            add(k, "kills", 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMine(BlockBreakEvent e) {
        Material m = e.getBlock().getType();
        Player p = e.getPlayer();
        if (p.getGameMode() != GameMode.SURVIVAL) return;
        switch (m) {
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> add(p, "diamonds", 1);
            case IRON_ORE, DEEPSLATE_IRON_ORE -> add(p, "iron", 1);
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE -> add(p, "gold", 1);
            case SUGAR_CANE -> add(p, "cane", 1);
            case NETHER_WART -> {
                if (e.getBlock().getBlockData() instanceof org.bukkit.block.data.Ageable a && a.getAge() == a.getMaximumAge()) add(p, "wart", 1);
            }
            default -> {
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMob(EntityDeathEvent e) {
        if (e.getEntity() instanceof Monster && e.getEntity().getKiller() != null) add(e.getEntity().getKiller(), "mobs", 1);
    }

    void missionsCommand(CommandSender s) {
        if (!(s instanceof Player p)) {
            for (Mission m : today) s.sendMessage(EvadeHCF.c(" &e" + String.format(m.text(), m.goal()) + " &7(+" + m.reward() + ")"));
            return;
        }
        Guide.Menu menu = new Guide.Menu("missions");
        menu.inv = Bukkit.createInventory(menu, 27, EvadeHCF.c("&e&lᴍɪꜱꜱɪᴏɴꜱ &8» &0Daily"));
        org.bukkit.inventory.ItemStack black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) menu.inv.setItem(i, black);
        Map<String, Integer> mp = prog.getOrDefault(p.getUniqueId(), Map.of());
        Set<String> d = done.getOrDefault(p.getUniqueId(), Set.of());
        for (int i = 0; i < today.size(); i++) {
            Mission m = today.get(i);
            boolean ok = d.contains(m.id());
            int have = Math.min(m.goal(), mp.getOrDefault(m.id(), 0));
            menu.inv.setItem(11 + i * 2, Guide.item(ok ? Material.LIME_DYE : m.icon(), (ok ? "&a&l✔ " : "&e&l") + String.format(m.text(), m.goal()),
                    "&7Progress: &f" + have + "/" + m.goal(), "&7Reward: &b" + m.reward() + " shards", "", ok ? "&aDone!" : "&8Keep going"));
        }
        menu.inv.setItem(22, Guide.item(Material.TRIPWIRE_HOOK, "&f&lDo all three", "&7for a bonus &fCommon &7crate key.", "&7New missions every day at midnight ET."));
        p.openInventory(menu.inv);
    }

    void statsCommand(CommandSender s, String[] a) {
        if (a.length > 0 && (a[0].equalsIgnoreCase("top") || a[0].equalsIgnoreCase("leaderboard"))) {
            top(s, a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "kills");
            return;
        }
        UUID u = null;
        String name;
        if (a.length > 0) {
            OfflinePlayer o = Bukkit.getOfflinePlayerIfCached(a[0]);
            u = o == null ? null : o.getUniqueId();
            name = a[0];
        } else if (s instanceof Player p) {
            u = p.getUniqueId();
            name = p.getName();
        } else name = "?";
        int[] v = u == null ? null : stats.get(u);
        if (v == null) v = new int[4];
        double kd = v[1] == 0 ? v[0] : v[0] / (double) v[1];
        EvadeHCF.msg(s, "&f" + name + "&7: &a" + v[0] + " kills &8| &c" + v[1] + " deaths &8| &7KDR &f" + String.format(Locale.ROOT, "%.2f", kd)
                + " &8| &7streak &f" + v[2] + " &8(best " + v[3] + ")");
        String best = u == null || hcf.recap == null ? null : hcf.recap.statsLine(u);
        if (best != null) EvadeHCF.msg(s, best + " &8| &f/recap &7for your whole map");
    }

    /** guide EvadeStats /top: the HCF top 10 by kills, KDR (10+ kills) or best streak. */
    void top(CommandSender s, String by) {
        if (!by.equals("kdr") && !by.equals("streak") && !by.equals("deaths")) by = "kills";
        final String what = by;
        List<Map.Entry<UUID, int[]>> l = new ArrayList<>(stats.entrySet());
        if (what.equals("kdr")) l.removeIf(en -> en.getValue()[0] < 10);
        java.util.function.ToDoubleFunction<int[]> score = switch (what) {
            case "kdr" -> v -> v[1] == 0 ? v[0] : v[0] / (double) v[1];
            case "streak" -> v -> v[3];
            case "deaths" -> v -> v[1];
            default -> v -> v[0];
        };
        l.removeIf(en -> score.applyAsDouble(en.getValue()) <= 0);
        l.sort((x, y) -> Double.compare(score.applyAsDouble(y.getValue()), score.applyAsDouble(x.getValue())));
        s.sendMessage(EvadeHCF.c("&4&m        &r &c&lHCF TOP " + what.toUpperCase(Locale.ROOT) + " &4&m        "));
        if (l.isEmpty()) s.sendMessage(EvadeHCF.c(" &7Nobody yet" + (what.equals("kdr") ? " (KDR needs 10 kills)." : ".")));
        for (int i = 0; i < Math.min(10, l.size()); i++) {
            int[] v = l.get(i).getValue();
            String val = what.equals("kdr") ? String.format(Locale.ROOT, "%.2f", score.applyAsDouble(v)) : String.valueOf((int) score.applyAsDouble(v));
            s.sendMessage(EvadeHCF.c(" &7" + (i + 1) + ". &f" + names.getOrDefault(l.get(i).getKey(), "?") + " &8- &c" + val));
        }
        s.sendMessage(EvadeHCF.c(" &8/stats top kills|kdr|streak|deaths"));
    }

    /** Top players by kills: [uuid, name, kills]. */
    List<Object[]> topKillers(int n) {
        List<Object[]> l = new ArrayList<>();
        stats.forEach((u, v) -> {
            if (v[0] > 0) l.add(new Object[]{u, names.getOrDefault(u, "?"), v[0]});
        });
        l.sort((x, y) -> (int) y[2] - (int) x[2]);
        return l.subList(0, Math.min(n, l.size()));
    }
}
