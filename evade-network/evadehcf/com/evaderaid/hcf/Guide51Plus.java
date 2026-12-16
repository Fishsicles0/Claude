package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PiglinBarterEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * 1.62.0: the items John OK'd from the re-audit of the 51-page guide (Dec 16, "Do it"). Switches under guide51.*.
 * <ul>
 * <li>PvP timer to 1 hour: a one-time config upgrade moves pvp-timer-minutes 30 to 60 (any other value is left alone).</li>
 * <li>Debuff caps on the HCF map: Poison, Slowness and Weakness from splash/lingering potions, tipped arrows and drinks
 *     are level I at most and last guide51.debuffs.max-seconds (Poison 10, Slowness 15, Weakness 30). Class effects
 *     (Bard, Rogue...) come from the plugin and aren't touched.</li>
 * <li>Piglin bartering never gives ender pearls or Fire Resistance potions (guide51.piglin.blocked).</li>
 * <li>EOTW finale: when /eotw start runs, the HCF map's border shrinks to guide51.eotw-finale.border-radius (150) over
 *     shrink-minutes (60). Then a capzone opens at the middle of spawn: hold it alone (your team only) for cap-minutes
 *     (30) and your team wins the map. Knocked off = the clock starts again.</li>
 * <li>Deathban DM: when a deathban ends and the player is offline, EvadeDiscord DMs them on Discord (linked accounts only).</li>
 * <li>F-Top for Discord: plugins/EvadeHCF/ftop.json is written every 5 minutes; EvadeDiscord 1.5.0 keeps a live board.</li>
 * </ul>
 */
final class Guide51Plus implements Listener {
    private final Guide51 g;
    private final EvadeHCF hcf;
    private final Map<UUID, Long> dmDone = new HashMap<>();
    private int sec;

    Guide51Plus(Guide51 g) {
        this.g = g;
        this.hcf = g.hcf;
        upgradeConfig();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 40L, 20L);
    }

    // ================================================================ one-time config upgrade (PvP timer 1 hour)

    private void upgradeConfig() {
        var c = hcf.getConfig();
        int rev = c.getInt("guide51.config-rev", 0);
        if (rev >= 2) return;
        if (c.getInt("pvp-timer-minutes", 30) == 30) {
            c.set("pvp-timer-minutes", 60);
            hcf.pvpTimerMin = 60;
            hcf.getLogger().info("Config upgrade: pvp-timer-minutes 30 -> 60 (the guide's 1 hour, John Dec 16).");
        }
        c.set("guide51.config-rev", 2);
        hcf.saveConfig();
    }

    private void tick() {
        sec++;
        try {
            eotwTick();
        } catch (Throwable t) {
            hcf.getLogger().warning("EOTW finale: " + t);
        }
        if (sec % 30 == 0) deathbanDms();
        if (sec % 300 == 5) writeFtop();
    }

    // ================================================================ debuff caps

    private static final Set<EntityPotionEffectEvent.Cause> CAPPED = EnumSet.of(EntityPotionEffectEvent.Cause.POTION_SPLASH,
            EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD, EntityPotionEffectEvent.Cause.ARROW, EntityPotionEffectEvent.Cause.POTION_DRINK);

    int debuffMax(PotionEffectType t) {
        if (t.equals(PotionEffectType.POISON)) return g.cfg("debuffs.max-seconds.poison", 10);
        if (t.equals(PotionEffectType.SLOWNESS)) return g.cfg("debuffs.max-seconds.slowness", 15);
        if (t.equals(PotionEffectType.WEAKNESS)) return g.cfg("debuffs.max-seconds.weakness", 30);
        return -1;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDebuff(EntityPotionEffectEvent e) {
        if (!g.on("debuffs.enabled") || !(e.getEntity() instanceof Player p) || !CAPPED.contains(e.getCause())) return;
        PotionEffect n = e.getNewEffect();
        if (n == null || !hcf.inMap(p.getLocation())) return;
        int max = debuffMax(n.getType());
        if (max < 0) return;
        if (max == 0) {
            e.setCancelled(true);
            return;
        }
        if (n.getAmplifier() == 0 && n.getDuration() <= max * 20) return;
        e.setCancelled(true);
        PotionEffect capped = new PotionEffect(n.getType(), Math.min(n.getDuration(), max * 20), 0, n.isAmbient(), n.hasParticles(), n.hasIcon());
        Bukkit.getScheduler().runTask(hcf, () -> {
            if (!p.isOnline()) return;
            PotionEffect old = p.getPotionEffect(capped.getType());
            if (old == null || old.getDuration() < capped.getDuration()) p.addPotionEffect(capped);
        });
    }

    /** Brewing stands on the map won't make level II Poison or Slowness (the caps would only cut them down anyway). */
    static boolean strongDebuff(ItemStack it) {
        if (it == null || !(it.getItemMeta() instanceof PotionMeta pm) || pm.getBasePotionType() == null) return false;
        var t = pm.getBasePotionType();
        return t == org.bukkit.potion.PotionType.STRONG_POISON || t == org.bukkit.potion.PotionType.STRONG_SLOWNESS;
    }

    // ================================================================ piglin bartering

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBarter(PiglinBarterEvent e) {
        if (!g.on("piglin.enabled")) return;
        List<String> blocked = hcf.getConfig().isList("guide51.piglin.blocked") ? hcf.getConfig().getStringList("guide51.piglin.blocked")
                : List.of("ENDER_PEARL", "POTION:FIRE_RESISTANCE", "SPLASH_POTION:FIRE_RESISTANCE");
        e.getOutcome().removeIf(it -> {
            String id = it.getType().name();
            if (blocked.contains(id)) return true;
            if (it.getItemMeta() instanceof PotionMeta pm && pm.getBasePotionType() != null) {
                String t = pm.getBasePotionType().name().replace("LONG_", "").replace("STRONG_", "");
                return blocked.contains(id + ":" + t);
            }
            return false;
        });
        if (e.getOutcome().isEmpty()) e.getOutcome().add(new ItemStack(Material.GRAVEL, 4)); // still a trade, just a dull one
    }

    // ================================================================ EOTW finale

    private BossBar eotwBar;
    private UUID capper;
    private int capLeft;
    private boolean announcedZone, won;

    private long eotwStart() {
        return g.data().getLong("eotw-finale.started", 0);
    }

    /** guide51.eotw-finale.capzone "x1 y1 z1 x2 y2 z2" on the HCF map; default: the middle of spawn, 13x13, every floor. */
    int[] zone() {
        String z = hcf.getConfig().getString("guide51.eotw-finale.capzone", "");
        if (z != null && !z.isBlank()) try {
            String[] p = z.trim().split("\\s+");
            int[] v = new int[6];
            for (int i = 0; i < 6; i++) v[i] = Integer.parseInt(p[i]);
            return new int[]{Math.min(v[0], v[3]), Math.min(v[1], v[4]), Math.min(v[2], v[5]), Math.max(v[0], v[3]), Math.max(v[1], v[4]), Math.max(v[2], v[5])};
        } catch (Exception ignored) {
        }
        return new int[]{-6, -64, -6, 6, 320, 6};
    }

    boolean inZone(Location l) {
        if (!hcf.overworld(l)) return false;
        int[] z = zone();
        return l.getBlockX() >= z[0] && l.getBlockX() <= z[3] && l.getBlockY() >= z[1] && l.getBlockY() <= z[4] && l.getBlockZ() >= z[2] && l.getBlockZ() <= z[5];
    }

    private Location zoneCentre() {
        int[] z = zone();
        World w = hcf.world();
        if (w == null) return null;
        int x = (z[0] + z[3]) / 2, zz = (z[2] + z[5]) / 2;
        return new Location(w, x + 0.5, w.getHighestBlockYAt(x, zz) + 1, zz + 0.5);
    }

    private int shrinkMin() {
        return Math.max(1, g.cfg("eotw-finale.shrink-minutes", 60));
    }

    private int capMin() {
        return Math.max(1, g.cfg("eotw-finale.cap-minutes", 30));
    }

    private void eotwTick() {
        boolean on = hcf.eotw && g.on("eotw-finale.enabled");
        long started = eotwStart();
        if (!on) {
            if (started > 0) stopFinale(!hcf.eotw);
            return;
        }
        World w = hcf.world();
        if (w == null) return;
        if (started == 0) {
            startFinale(w);
            return;
        }
        if (g.data().getBoolean("eotw-finale.won", false)) {
            if (eotwBar != null) eotwBar.removeAll();
            eotwBar = null;
            return;
        }
        long sinceSec = (System.currentTimeMillis() - started) / 1000;
        long openAt = shrinkMin() * 60L;
        if (eotwBar == null) {
            eotwBar = Bukkit.createBossBar("", BarColor.RED, BarStyle.SOLID);
            capLeft = capMin() * 60;
        }
        for (Player p : w.getPlayers()) if (!eotwBar.getPlayers().contains(p)) eotwBar.addPlayer(p);
        for (Player p : new ArrayList<>(eotwBar.getPlayers())) if (p.getWorld() != w) eotwBar.removePlayer(p);
        if (sinceSec < openAt) {
            long left = openAt - sinceSec;
            eotwBar.setTitle(legacy("&4&lEND OF THE WORLD &7border closing: &f" + (int) (w.getWorldBorder().getSize() / 2) + " &7blocks &8| &7capzone opens in &f" + EvadeHCF.time(left)));
            eotwBar.setProgress(Math.max(0, Math.min(1, left / (double) openAt)));
            if (left == 600 || left == 300 || left == 60)
                EvadeHCF.hcfCast(EvadeHCF.c("&4&lEOTW &7The final capzone opens at the middle of spawn in &f" + EvadeHCF.time(left) + "&7."));
            return;
        }
        if (!announcedZone) {
            announcedZone = true;
            capLeft = capMin() * 60;
            EvadeHCF.hcfCast(EvadeHCF.c("&4&l☠ EOTW CAPZONE OPEN &7at the middle of spawn! Hold it for &f" + capMin() + " minutes &7to win the map."));
            EvadeHCF.discord(":skull: EOTW: the final capzone is open at spawn. Hold it " + capMin() + " minutes to win the map.");
            for (Player p : w.getPlayers()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 0.8f);
        }
        capTick(w);
    }

    private void capTick(World w) {
        Player cur = capper == null ? null : Bukkit.getPlayer(capper);
        if (cur == null || !inZone(cur.getLocation()) || !hcf.canCap(cur)) {
            if (cur != null) EvadeHCF.hcfCast(EvadeHCF.c("&4&lEOTW &f" + cur.getName() + " &7was knocked off the capzone."));
            capper = null;
            capLeft = capMin() * 60;
            for (Player p : w.getPlayers())
                if (inZone(p.getLocation()) && hcf.canCap(p) && p.getGameMode() == GameMode.SURVIVAL) {
                    capper = p.getUniqueId();
                    Team t = hcf.team(p);
                    EvadeHCF.hcfCast(EvadeHCF.c("&4&lEOTW &f" + p.getName() + (t == null ? "" : " &8(" + t.name + ")") + " &7is capping the map! &f" + EvadeHCF.time(capLeft)));
                    break;
                }
        } else {
            // another team inside stops the clock (contested), your own team doesn't
            Team mine = hcf.team(cur);
            boolean contested = false;
            for (Player p : w.getPlayers()) {
                if (p == cur || !inZone(p.getLocation()) || !hcf.canCap(p) || p.getGameMode() != GameMode.SURVIVAL) continue;
                Team t = hcf.team(p);
                if (mine == null || t != mine) contested = true;
            }
            if (!contested) capLeft--;
            if (capLeft > 0 && capLeft % 300 == 0)
                EvadeHCF.hcfCast(EvadeHCF.c("&4&lEOTW &f" + cur.getName() + " &7is capping the map &8(" + EvadeHCF.time(capLeft) + " left)"));
            if (capLeft <= 0) {
                win(cur);
                return;
            }
        }
        Player c = capper == null ? null : Bukkit.getPlayer(capper);
        eotwBar.setTitle(legacy(c == null ? "&4&lEOTW CAPZONE &7at spawn &8| &7nobody is capping" : "&4&lEOTW &f" + c.getName() + " &7capping &8| &f" + EvadeHCF.time(capLeft)));
        eotwBar.setProgress(Math.max(0, Math.min(1, capLeft / (capMin() * 60.0))));
    }

    private void win(Player p) {
        Team t = hcf.team(p);
        g.data().set("eotw-finale.won", true);
        g.data().set("eotw-finale.winner", t == null ? p.getName() : t.name);
        g.data().set("eotw-finale.capper", p.getUniqueId().toString());
        g.saveData();
        String who = t == null ? p.getName() : t.name;
        int pts = g.cfg("eotw-finale.points", 100);
        if (t != null) hcf.extras.points.merge(t.id, pts, Integer::sum);
        for (Player o : Bukkit.getOnlinePlayers()) {
            o.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&4&l" + who.toUpperCase(Locale.ROOT)), EvadeHCF.c("&7won the map! &8(capped by " + p.getName() + ")")));
            o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 0.8f);
        }
        EvadeHCF.hcfCast(EvadeHCF.c("&4&m          &r &4&l☠ MAP WON &4&m          "));
        EvadeHCF.hcfCast(EvadeHCF.c(" &f" + who + " &7held the EOTW capzone and won the map! &8(+" + pts + " points)"));
        EvadeHCF.discord(":trophy: **" + who + "** won the map by holding the EOTW capzone (capped by " + p.getName() + ").");
        for (int i = 0; i < 6; i++) p.getWorld().spawn(p.getLocation().add(Math.random() * 6 - 3, 1, Math.random() * 6 - 3), org.bukkit.entity.Firework.class);
        if (hcf.eventsMax != null) hcf.eventsMax.won("eotw", "EOTW", t, p, p.getLocation());
        for (Player s : Bukkit.getOnlinePlayers())
            if (EvadeHCF.staff(s)) EvadeHCF.msg(s, "&7Staff: write the season into the hall with &f/hall record&7 once you're ready.");
        if (eotwBar != null) eotwBar.removeAll();
        eotwBar = null;
        capper = null;
        hcf.save();
    }

    private void startFinale(World w) {
        int r = Math.max(hcf.spawnRadius + 20, g.cfg("eotw-finale.border-radius", 150));
        g.data().set("eotw-finale.started", System.currentTimeMillis());
        g.data().set("eotw-finale.border-before", w.getWorldBorder().getSize());
        g.data().set("eotw-finale.won", null);
        g.saveData();
        g.saveNow();
        w.getWorldBorder().changeSize(r * 2.0, shrinkMin() * 60L * 20L);
        announcedZone = false;
        capper = null;
        EvadeHCF.hcfCast(EvadeHCF.c("&4&lEOTW &7The world border is closing in to &f" + r + " &7blocks from spawn over &f" + shrinkMin()
                + " minutes&7. Then the final capzone opens at the middle of spawn."));
        EvadeHCF.discord(":skull: EOTW: the border is closing to " + r + " blocks over " + shrinkMin() + " minutes, then the final capzone opens at spawn.");
    }

    private void stopFinale(boolean putBorderBack) {
        World w = hcf.world();
        double before = g.data().getDouble("eotw-finale.border-before", hcf.borderRadius * 2.0);
        if (putBorderBack && w != null) w.getWorldBorder().setSize(before);
        g.data().set("eotw-finale", null);
        g.saveData();
        if (eotwBar != null) eotwBar.removeAll();
        eotwBar = null;
        capper = null;
        announcedZone = false;
    }

    /** Sidebar line during the finale, or null. */
    String hud(Player p) {
        if (!hcf.eotw || eotwStart() == 0 || g.data().getBoolean("eotw-finale.won", false) || p.getWorld() != hcf.world()) return null;
        long openAt = shrinkMin() * 60L, since = (System.currentTimeMillis() - eotwStart()) / 1000;
        if (since < openAt) return "&4&lCapzone &7in &f" + EvadeHCF.time(openAt - since);
        Player c = capper == null ? null : Bukkit.getPlayer(capper);
        return "&4&lCapzone &f" + (c == null ? "&7open" : c.getName() + " &7" + EvadeHCF.time(capLeft));
    }

    void status(CommandSender s) {
        int[] z = zone();
        EvadeHCF.msg(s, "&7EOTW finale: " + (g.on("eotw-finale.enabled") ? "&aon" : "&coff") + "&7, border to &f" + g.cfg("eotw-finale.border-radius", 150)
                + " &7over &f" + shrinkMin() + " min&7, capzone &f" + z[0] + " " + z[1] + " " + z[2] + " " + z[3] + " " + z[4] + " " + z[5] + "&7, hold &f" + capMin() + " min"
                + (eotwStart() > 0 ? "&7. &aRunning since " + EvadeHCF.time((System.currentTimeMillis() - eotwStart()) / 1000) + " ago" : ""));
    }

    // ================================================================ deathban DMs

    private void deathbanDms() {
        if (!g.on("deathban-dm.enabled") || !Bukkit.getPluginManager().isPluginEnabled("EvadeDiscord")) return;
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> en : new ArrayList<>(hcf.deathban.entrySet())) {
            long until = en.getValue();
            UUID u = en.getKey();
            if (until > now || until < now - 120_000L) continue; // ended in the last 2 minutes
            if (Objects.equals(dmDone.get(u), until)) continue;
            dmDone.put(u, until);
            if (Bukkit.getPlayer(u) != null) continue; // they're online and see it in game
            String name = Bukkit.getOfflinePlayer(u).getName();
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "evadediscord deathban-over " + u + " " + (name == null ? "?" : name));
        }
        dmDone.values().removeIf(v -> v < now - 600_000L);
    }

    // ================================================================ F-Top file for EvadeDiscord

    private void writeFtop() {
        if (!g.on("ftop-file.enabled")) return;
        String body = g.ftopJson();
        File f = new File(hcf.getDataFolder(), "ftop.json");
        Bukkit.getScheduler().runTaskAsynchronously(hcf, () -> {
            try {
                File tmp = new File(f.getParentFile(), "ftop.json.tmp");
                Files.writeString(tmp.toPath(), body, StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception ex) {
                hcf.getLogger().warning("ftop.json: " + ex.getMessage());
            }
        });
    }

    private static String legacy(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }
}
