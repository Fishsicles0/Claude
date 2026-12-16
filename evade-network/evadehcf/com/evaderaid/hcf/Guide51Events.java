package com.evaderaid.hcf;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.*;

/**
 * 1.61.0 events from the guide. All rewards are our own currencies (team points, shards, crate keys) or cosmetics.
 * <ul>
 * <li>7 Kill the King: one random player on the map is the King (Resistance I, Speed I, glowing, location shown every
 *     30 s). Whoever kills the King wins for their team; if the King lasts 15 minutes, the King's team wins.
 *     Staff start it with /events start king. guide51.king.times stays empty until John picks times.</li>
 * <li>9 Dragon fight: a tougher Ender Dragon in the End, weekly (guide51.dragon.day/time, Sunday 3 PM ET). Most damage
 *     wins team points, the last hit a Rare key, everyone who helped some shards. It never breaks blocks and leaves no
 *     portal or egg (it's taken away at 0 health), and it flies off after 20 minutes.</li>
 * <li>20 Winter: until guide51.winter.until (Jan 6). Every hour played gives a Present; /winter opens it for a winter
 *     cosmetic (projectile trail, kill message, titles). A Snowball Fight in the Hub every evening (and /events start
 *     snowball): most hits wins Presents. Cosmetics only, nothing for fights.</li>
 * </ul>
 */
final class Guide51Events implements Listener {
    private final Guide51 g;
    private final EvadeHCF hcf;
    private final Random rnd = new Random();
    private final Map<String, String> lastSlot = new HashMap<>();
    static volatile boolean dragonSpawning;

    private static String legacy(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    Guide51Events(Guide51 g) {
        this.g = g;
        this.hcf = g.hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(hcf, this::presentTick, 20L * 60, 20L * 60);
        Bukkit.getScheduler().runTaskLater(hcf, this::restoreTotemAfterCrash, 60L);
        // a restart in the middle of a Dragon Fight leaves its dragon saved in the End: take it away
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            World en = end();
            if (en != null) for (EnderDragon d : en.getEntitiesByClass(EnderDragon.class))
                if (d.getScoreboardTags().contains("hcf_dragon_event") && d != dragon) d.remove();
        }, 100L);
    }

    boolean handles(String[] a) {
        return a.length >= 2 && (a[0].equalsIgnoreCase("start") || a[0].equalsIgnoreCase("stop"))
                && List.of("king", "killtheking", "dragon", "snowball", "snowballfight", "totem", "minitotem").contains(a[1].toLowerCase(Locale.ROOT));
    }

    void command(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff start events. /schedule shows when the next one is.");
            return;
        }
        String id = a[1].toLowerCase(Locale.ROOT);
        boolean stop = a[0].equalsIgnoreCase("stop");
        String why;
        if (id.startsWith("king") || id.equals("killtheking")) why = stop ? endKing(null, "stopped by staff") : startKing();
        else if (id.equals("dragon")) why = stop ? endDragon(false, "stopped by staff") : startDragon();
        else if (id.endsWith("totem")) why = stop ? endTotem(null, "stopped by staff") : startTotem(id.equals("minitotem"));
        else why = stop ? endSnow(false) : startSnow();
        if (why == null) EvadeHCF.msg(s, (stop ? "Stopped " : "Started ") + id + ".");
        else EvadeHCF.bad(s, why);
    }

    String hud(Player p) {
        if (king != null && p.getWorld() == hcf.world()) {
            Player k = Bukkit.getPlayer(king);
            if (k != null) return "&6&lKing &f" + k.getName() + " &7" + EvadeHCF.time((kingEnd - System.currentTimeMillis()) / 1000);
        }
        if (dragon != null && dragon.isValid() && p.getWorld() == dragon.getWorld())
            return "&5&lDragon &f" + (int) Math.ceil(dragon.getHealth()) + "&7 HP";
        if (!totem.isEmpty() && totemAt != null && p.getWorld() == totemAt.getWorld())
            return "&c&l" + (totemMini ? "Mini Totem" : "Totem") + " &f" + totem.size() + "&7 left";
        return null;
    }

    private void tick() {
        kingTick();
        dragonTick();
        snowTick();
        totemTick();
        if (hcf.world() == null) return;
        ZonedDateTime now = ZonedDateTime.now(hcf.extras.zone);
        String hm = String.format("%02d:%02d", now.getHour(), now.getMinute());
        schedule("king", hm, now, this::startKing, king != null);
        schedule("dragon", hm, now, this::startDragon, dragon != null);
        schedule("totem", hm, now, () -> startTotem(false), !totem.isEmpty());
        schedule("minitotem", hm, now, () -> startTotem(true), !totem.isEmpty());
        if (winter()) {
            List<String> t = hcf.getConfig().getStringList("guide51.winter.snowball-times");
            if (t.isEmpty() && !hcf.getConfig().isSet("guide51.winter.snowball-times")) t = List.of("19:00");
            String slot = now.toLocalDate() + " " + hm;
            if (t.contains(hm) && !slot.equals(lastSlot.get("snow")) && snowEnd == 0) {
                lastSlot.put("snow", slot);
                if (Bukkit.getOnlinePlayers().size() >= 3) startSnow();
            }
        }
    }

    /** guide51.<id>.times ["HH:MM"] (ET) and .days [SUNDAY...]; the dragon defaults to Sunday 15:00. */
    private void schedule(String id, String hm, ZonedDateTime now, java.util.function.Supplier<String> start, boolean running) {
        if (!hcf.getConfig().getBoolean("guide51." + id + ".enabled", true) || hcf.sotw()) return;
        List<String> times = hcf.getConfig().getStringList("guide51." + id + ".times");
        List<String> days = hcf.getConfig().getStringList("guide51." + id + ".days");
        if (id.equals("dragon") && !hcf.getConfig().isSet("guide51.dragon.times")) {
            times = List.of("15:00");
            days = List.of("SUNDAY");
        }
        if (times.isEmpty()) return;
        List<String> fd = days, ft = times;
        if (!days.isEmpty() && days.stream().noneMatch(d -> d.equalsIgnoreCase(now.getDayOfWeek().name()))) return;
        String title = id.equals("king") ? "&6&lKill the King" : id.equals("totem") ? "&c&lTotem" : id.equals("minitotem") ? "&c&lMini Totem" : "&5&lDragon Fight";
        hcf.preWarn(title, t -> ft.contains(EvadeHCF.hm(t)) && (fd.isEmpty() || fd.stream().anyMatch(d -> d.equalsIgnoreCase(t.getDayOfWeek().name()))));
        String slot = now.toLocalDate() + " " + hm;
        if (!times.contains(hm) || slot.equals(lastSlot.get(id))) return;
        lastSlot.put(id, slot);
        if (running || !hcf.autoEventOk()) {
            EvadeHCF.hcfCast(EvadeHCF.c(title + " &7skipped: " + (running ? "it's already running" : hcf.autoEventWhyNot()) + "."));
            return;
        }
        hcf.autoEventStarted();
        String why = start.get();
        if (why != null) hcf.getLogger().info(id + " didn't start: " + why);
    }

    private static String side(EvadeHCF hcf, Player p) {
        Team t = hcf.team(p);
        return t != null ? t.id : "p:" + p.getUniqueId();
    }

    private String sideName(String side) {
        if (side.startsWith("p:")) {
            String n = Bukkit.getOfflinePlayer(UUID.fromString(side.substring(2))).getName();
            return n == null ? "?" : n;
        }
        Team t = hcf.teams.get(side);
        return t == null ? "?" : t.name;
    }

    /** Team points to the side, a key for each of its members who took part (not AFK, one per connection). */
    private void pay(String key, String title, String side, int points, int tier, int keys, Location at) {
        Team t = side.startsWith("p:") ? null : hcf.teams.get(side);
        List<Player> got = new ArrayList<>();
        if (t != null) {
            hcf.extras.points.merge(t.id, points, Integer::sum);
            got.addAll(Extras.took(hcf, t, at));
        } else {
            Player p = Bukkit.getPlayer(UUID.fromString(side.substring(2)));
            if (p != null) got.add(p);
        }
        for (Player m : got) {
            if (keys > 0) hcf.spawnExtras.giveKey(m, tier, keys, EvadeHCF.strip(title) + " win");
            if (hcf.progress != null) hcf.progress.eventWin(m);
        }
        if (hcf.eventsMax != null) hcf.eventsMax.won(key, EvadeHCF.strip(title), t, t != null || got.isEmpty() ? null : got.get(0), at);
        hcf.save();
    }

    // ================================================================ 7 Kill the King

    private UUID king;
    private long kingEnd;
    private BossBar kingBar;
    private int kingTicks;

    String startKing() {
        if (king != null) return "Kill the King is already running.";
        World w = hcf.world();
        if (w == null) return "The HCF map isn't loaded.";
        List<Player> pool = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (EvadeHCF.staff(p) && (p.getGameMode() != GameMode.SURVIVAL || (hcf.staffTools != null && hcf.staffTools.vanished(p)))) continue;
            if (p.getGameMode() != GameMode.SURVIVAL || hcf.hasPvpTimer(p) || hcf.shop.afk(p)) continue;
            pool.add(p);
        }
        if (pool.size() < 2) return "Kill the King needs at least 2 players on the HCF map who can fight.";
        // prefer someone out of spawn, so the hunt can start straight away
        List<Player> out = pool.stream().filter(p -> !hcf.inSafezone(p.getLocation())).toList();
        Player k = (out.isEmpty() ? pool : out).get(rnd.nextInt((out.isEmpty() ? pool : out).size()));
        king = k.getUniqueId();
        kingEnd = System.currentTimeMillis() + g.cfg("king.minutes", 15) * 60_000L;
        kingTicks = 0;
        buffKing(k);
        kingBar = Bukkit.createBossBar(legacy("&6&lKILL THE KING &f" + k.getName()), BarColor.YELLOW, BarStyle.SOLID);
        for (Player p : w.getPlayers()) kingBar.addPlayer(p);
        EvadeHCF.hcfCast(EvadeHCF.c("&6&l👑 KILL THE KING! &f" + k.getName() + " &7is the King for " + g.cfg("king.minutes", 15)
                + " minutes. Kill them to win &f" + g.cfg("king.points", 20) + " team points &7and a &bRare key&7. Their spot shows every 30 s."));
        k.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&6&l👑 YOU ARE THE KING"), EvadeHCF.c("&7Survive " + g.cfg("king.minutes", 15) + " minutes to win")));
        EvadeHCF.discord(":crown: Kill the King has started on the HCF map: **" + k.getName() + "** is the King.");
        announceKing(k);
        return null;
    }

    private void buffKing(Player k) {
        k.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 20 * 40, 0, false, true, true));
        k.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 40, 0, false, true, true));
        k.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 40, 0, false, false, false));
    }

    private void announceKing(Player k) {
        Location l = k.getLocation();
        int x = Math.round(l.getBlockX() / 10f) * 10, z = Math.round(l.getBlockZ() / 10f) * 10;
        EvadeHCF.hcfCast(EvadeHCF.c("&6👑 &fThe King &7(" + k.getName() + ") is near &f" + x + ", " + z + " &7in the &f"
                + (k.getWorld() == hcf.world() ? EvadeHCF.strip(hcf.zoneName(l)) : k.getWorld().getName()) + "&7."));
    }

    private void kingTick() {
        if (king == null) return;
        Player k = Bukkit.getPlayer(king);
        if (k == null) {
            endKing(null, "the King left the game");
            return;
        }
        long left = kingEnd - System.currentTimeMillis();
        if (left <= 0) {
            endKing(k, "the King survived");
            return;
        }
        kingTicks++;
        if (kingTicks % 30 == 0) {
            buffKing(k);
            announceKing(k);
        }
        if (kingBar != null) {
            kingBar.setProgress(Math.max(0, Math.min(1, left / (g.cfg("king.minutes", 15) * 60_000.0))));
            kingBar.setTitle(legacy("&6&lKILL THE KING &f" + k.getName() + " &7" + EvadeHCF.time(left / 1000)));
            World w = hcf.world();
            if (w != null) for (Player p : w.getPlayers()) if (!kingBar.getPlayers().contains(p)) kingBar.addPlayer(p);
            for (Player p : new ArrayList<>(kingBar.getPlayers())) if (p.getWorld() != hcf.world()) kingBar.removePlayer(p);
        }
    }

    /** winner = the King (survived) or the killer; null = no winner. */
    private String endKing(Player winner, String why) {
        if (king == null) return "Kill the King isn't running.";
        Player k = Bukkit.getPlayer(king);
        if (k != null) {
            k.removePotionEffect(PotionEffectType.GLOWING);
            k.removePotionEffect(PotionEffectType.RESISTANCE);
            k.removePotionEffect(PotionEffectType.SPEED);
        }
        UUID was = king;
        king = null;
        if (kingBar != null) kingBar.removeAll();
        kingBar = null;
        hcf.autoEventStarted();
        if (winner == null) {
            EvadeHCF.hcfCast(EvadeHCF.c("&6&lKill the King &7ended with no winner (" + why + ")."));
            return null;
        }
        String side = side(hcf, winner);
        boolean survived = winner.getUniqueId().equals(was);
        EvadeHCF.hcfCast(EvadeHCF.c("&6&l👑 KILL THE KING: " + (survived ? "&f" + winner.getName() + " &7survived as King" : "&f" + winner.getName() + " &7killed the King")
                + "! &f" + sideName(side) + " &7wins &f" + g.cfg("king.points", 20) + " points&7."));
        EvadeHCF.discord(":crown: Kill the King: **" + winner.getName() + "** " + (survived ? "survived as King" : "killed the King") + ". " + sideName(side) + " wins.");
        pay("king", "&6&lKill the King", side, g.cfg("king.points", 20), 1, 1, winner.getLocation());
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKingDeath(PlayerDeathEvent e) {
        if (king == null || !e.getEntity().getUniqueId().equals(king)) return;
        Player killer = e.getEntity().getKiller();
        if (killer == null || killer == e.getEntity()) endKing(null, "the King died without a killer");
        else endKing(killer, "killed");
    }

    @EventHandler
    public void onKingQuit(PlayerQuitEvent e) {
        if (king != null && e.getPlayer().getUniqueId().equals(king)) endKing(null, "the King logged out");
    }

    // ================================================================ 9 Dragon fight

    private EnderDragon dragon;
    private long dragonEnd;
    private BossBar dragonBar;
    private final Map<String, Double> dragonDmg = new HashMap<>();
    private final Map<UUID, Double> dragonPlayerDmg = new HashMap<>();
    private UUID lastHit;
    /** Chunks held loaded round the dragon, so it keeps flying when nobody is right under it. */
    private final Set<Long> tickets = new HashSet<>();

    private void holdChunks(World w, Location at) {
        Set<Long> want = new HashSet<>();
        int cx = at.getBlockX() >> 4, cz = at.getBlockZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) want.add(((long) (cx + dx) << 32) | ((cz + dz) & 0xffffffffL));
        for (long k : tickets) if (!want.contains(k)) w.removePluginChunkTicket((int) (k >> 32), (int) k, hcf);
        for (long k : want) if (!tickets.contains(k)) w.addPluginChunkTicket((int) (k >> 32), (int) k, hcf);
        tickets.clear();
        tickets.addAll(want);
    }

    private void releaseChunks(World w) {
        if (w != null) for (long k : tickets) w.removePluginChunkTicket((int) (k >> 32), (int) k, hcf);
        tickets.clear();
    }

    private World end() {
        return Bukkit.getWorld(hcf.getConfig().getString("spawn-portals.end-world", hcf.worldName + "_the_end"));
    }

    String startDragon() {
        if (dragon != null) return "The dragon fight is already running.";
        World en = end();
        if (en == null) return "The End isn't loaded.";
        String at = hcf.getConfig().getString("guide51.dragon.spawn", "0 95 0");
        String[] p = at.trim().split("\\s+");
        Location l = new Location(en, Double.parseDouble(p[0]) + 0.5, Double.parseDouble(p[1]), Double.parseDouble(p[2]) + 0.5);
        holdChunks(en, l);
        dragonSpawning = true;
        try {
            dragon = en.spawn(l, EnderDragon.class, d -> {
                d.addScoreboardTag("hcf_dragon_event");
                double hp = g.cfg("dragon.health", 400);
                var max = d.getAttribute(Attribute.MAX_HEALTH);
                if (max != null) max.setBaseValue(hp);
                d.setHealth(hp);
                d.setPhase(EnderDragon.Phase.CIRCLING);
                d.setPersistent(false);
            });
        } finally {
            dragonSpawning = false;
        }
        if (dragon == null || !dragon.isValid()) {
            dragon = null;
            releaseChunks(en);
            return "The dragon couldn't spawn.";
        }
        dragonEnd = System.currentTimeMillis() + g.cfg("dragon.minutes", 20) * 60_000L;
        dragonDmg.clear();
        dragonPlayerDmg.clear();
        lastHit = null;
        dragonBar = Bukkit.createBossBar(legacy("&5&lENDER DRAGON"), BarColor.PURPLE, BarStyle.SEGMENTED_10);
        EvadeHCF.hcfCast(EvadeHCF.c("&5&l🐉 THE DRAGON HAS RISEN in the End! &7Most damage wins &f" + g.cfg("dragon.points", 25)
                + " team points&7, the last hit a &bRare key&7. It leaves in " + g.cfg("dragon.minutes", 20) + " minutes."));
        EvadeHCF.discord(":dragon: A Dragon Fight has started in the HCF End.");
        return null;
    }

    private void dragonTick() {
        if (dragon == null) return;
        if (dragon.isDead() || !dragon.isValid()) {
            hcf.getLogger().info("Dragon lost: dead " + dragon.isDead() + ", valid " + dragon.isValid() + ", removal " + dragon.getEntitySpawnReason()
                    + ", at " + dragon.getLocation().toVector() + ", chunk loaded " + dragon.getLocation().isChunkLoaded() + ", in world " + (dragon.getWorld().getEntity(dragon.getUniqueId()) != null));
            endDragon(false, "the dragon was lost");
            return;
        }
        holdChunks(dragon.getWorld(), dragon.getLocation());
        long left = dragonEnd - System.currentTimeMillis();
        if (left <= 0) {
            endDragon(false, "time ran out");
            return;
        }
        double max = dragon.getAttribute(Attribute.MAX_HEALTH) == null ? 200 : dragon.getAttribute(Attribute.MAX_HEALTH).getValue();
        dragonBar.setProgress(Math.max(0, Math.min(1, dragon.getHealth() / max)));
        dragonBar.setTitle(legacy("&5&lENDER DRAGON &f" + (int) Math.ceil(dragon.getHealth()) + " HP &7" + EvadeHCF.time(left / 1000)));
        for (Player p : dragon.getWorld().getPlayers()) if (!dragonBar.getPlayers().contains(p)) dragonBar.addPlayer(p);
        for (Player p : new ArrayList<>(dragonBar.getPlayers())) if (p.getWorld() != dragon.getWorld()) dragonBar.removePlayer(p);
        // keep it over the island: a dragon that wanders off is brought back to circling the middle
        if (dragon.getLocation().distanceSquared(new Location(dragon.getWorld(), 0, dragon.getLocation().getY(), 0)) > 160 * 160) dragon.setPhase(EnderDragon.Phase.CIRCLING);
    }

    private String endDragon(boolean killed, String why) {
        if (dragon == null) return "The dragon fight isn't running.";
        Location at = dragon.getLocation();
        if (dragon.isValid()) dragon.remove();
        releaseChunks(at.getWorld());
        dragon = null;
        if (dragonBar != null) dragonBar.removeAll();
        dragonBar = null;
        hcf.autoEventStarted();
        if (!killed || dragonDmg.isEmpty()) {
            EvadeHCF.hcfCast(EvadeHCF.c("&5&lThe dragon &7flew off (" + why + ")."));
            return null;
        }
        String best = Collections.max(dragonDmg.entrySet(), Map.Entry.comparingByValue()).getKey();
        EvadeHCF.hcfCast(EvadeHCF.c("&5&l🐉 THE DRAGON IS SLAIN! &f" + sideName(best) + " &7did the most damage (&f" + Math.round(dragonDmg.get(best))
                + "&7) and wins &f" + g.cfg("dragon.points", 25) + " points&7." + (lastHit != null ? " Last hit: &f" + Bukkit.getOfflinePlayer(lastHit).getName() + "&7." : "")));
        EvadeHCF.discord(":dragon: The Dragon was slain. Most damage: **" + sideName(best) + "**.");
        pay("dragon", "&5&lDragon Fight", best, g.cfg("dragon.points", 25), 1, 0, at);
        Player lh = lastHit == null ? null : Bukkit.getPlayer(lastHit);
        if (lh != null && !hcf.shop.afk(lh)) hcf.spawnExtras.giveKey(lh, 1, 1, "Dragon last hit");
        int sh = g.cfg("dragon.helper-shards", 10);
        for (var e : dragonPlayerDmg.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && e.getValue() >= 20 && sh > 0) hcf.shop.add(p, sh, "Dragon fight");
        }
        at.getWorld().spawnParticle(Particle.REVERSE_PORTAL, at, 300, 3, 3, 3, 0.08);
        at.getWorld().playSound(at, Sound.ENTITY_ENDER_DRAGON_DEATH, 1f, 1f);
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDragonHit(EntityDamageEvent e) {
        if (dragon == null || !e.getEntity().equals(dragon) && !(e.getEntity() instanceof EnderDragonPart part && part.getParent().equals(dragon))) return;
        Player by = null;
        if (e instanceof EntityDamageByEntityEvent ed) {
            if (ed.getDamager() instanceof Player p) by = p;
            else if (ed.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player p) by = p;
        }
        double dmg = Math.min(e.getFinalDamage(), dragon.getHealth());
        if (by != null) {
            dragonDmg.merge(side(hcf, by), dmg, Double::sum);
            dragonPlayerDmg.merge(by.getUniqueId(), dmg, Double::sum);
            lastHit = by.getUniqueId();
        }
        if (e.getFinalDamage() >= dragon.getHealth()) {
            // no vanilla death: that would build the exit portal and an egg in the middle of the End map
            e.setCancelled(true);
            endDragon(true, "slain");
        }
    }

    /** The event dragon never breaks blocks. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDragonGrief(EntityExplodeEvent e) {
        if (e.getEntity() instanceof EnderDragon) e.blockList().clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDragonBlock(EntityChangeBlockEvent e) {
        if (e.getEntity() instanceof EnderDragon) e.setCancelled(true);
    }

    // ================================================================ 20 Winter

    boolean winter() {
        if (!hcf.getConfig().getBoolean("guide51.winter.enabled", true)) return false;
        String until = hcf.getConfig().getString("guide51.winter.until", "2027-01-06");
        try {
            return !LocalDate.now(hcf.extras.zone).isAfter(LocalDate.parse(until));
        } catch (Exception ex) {
            return false;
        }
    }

    static final List<String> WINTER_ITEMS = List.of("w_snow", "w_frost", "w_jolly", "w_snowed", "w_icicle");

    private void presentTick() {
        if (!winter()) return;
        int every = g.cfg("winter.present-minutes", 60);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (hcf.shop.afk(p)) continue;
            String k = "winter.minutes." + p.getUniqueId();
            int m = g.data().getInt(k, 0) + 1;
            if (m >= every) {
                m = 0;
                givePresent(p, 1, "an hour played");
            }
            g.data().set(k, m);
        }
        g.saveData();
    }

    void givePresent(Player p, int n, String why) {
        String k = "winter.presents." + p.getUniqueId();
        g.data().set(k, g.data().getInt(k, 0) + n);
        g.saveData();
        EvadeHCF.msg(p, "&b❄ +" + n + " Present" + (n == 1 ? "" : "s") + " &7(" + why + "). Open with &f/winter&7.");
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.4f);
    }

    void winterCommand(CommandSender s, String[] a) {
        if (a.length >= 1 && (a[0].equalsIgnoreCase("start") || a[0].equalsIgnoreCase("stop"))) {
            command(s, new String[]{a[0], "snowball"});
            return;
        }
        if (a.length >= 2 && a[0].equalsIgnoreCase("give") && EvadeHCF.staff(s)) { // staff: /winter give <player> [n]
            Player t = Bukkit.getPlayerExact(a[1]);
            if (t == null) {
                EvadeHCF.bad(s, "Not online.");
                return;
            }
            int n = 1;
            try {
                if (a.length >= 3) n = Math.max(1, Math.min(10, Integer.parseInt(a[2])));
            } catch (NumberFormatException ignored) {
            }
            givePresent(t, n, "from staff");
            EvadeHCF.msg(s, "Gave " + t.getName() + " " + n + " Present(s).");
            return;
        }
        if (!(s instanceof Player p)) {
            EvadeHCF.bad(s, "Players only.");
            return;
        }
        if (!winter()) {
            EvadeHCF.msg(p, "The Winter event is over. See you next year!");
            return;
        }
        String k = "winter.presents." + p.getUniqueId();
        int have = g.data().getInt(k, 0);
        if (a.length == 0 || !a[0].equalsIgnoreCase("open")) {
            EvadeHCF.msg(p, "&b&l❄ WINTER ❄ &7You have &f" + have + " Present" + (have == 1 ? "" : "s") + "&7. Every hour played gives one; the Hub "
                    + "Snowball Fight (7 PM ET) gives more. Each one opens a winter cosmetic: trails, kill messages, titles. &f/winter open");
            return;
        }
        if (have <= 0) {
            EvadeHCF.bad(p, "No Presents yet. Play for an hour, or win the Hub Snowball Fight.");
            return;
        }
        KpPlus plus = hcf.kitpvp == null ? null : hcf.kitpvp.plus;
        if (plus == null || plus.shop == null) {
            EvadeHCF.bad(p, "Cosmetics aren't loaded right now.");
            return;
        }
        List<String> missing = new ArrayList<>();
        for (String id : WINTER_ITEMS) {
            KpCosmeticShop.Item it = KpCosmeticShop.item(id);
            if (it != null && !plus.shop.owns(p.getUniqueId(), it)) missing.add(id);
        }
        if (missing.isEmpty()) {
            EvadeHCF.msg(p, "&bYou already have every winter cosmetic! &7Keep your Presents for next year's.");
            return;
        }
        g.data().set(k, have - 1);
        g.saveData();
        KpCosmeticShop.Item it = KpCosmeticShop.item(missing.get(rnd.nextInt(missing.size())));
        plus.data.set(plus.k(p.getUniqueId(), "own." + it.id()), true);
        plus.save();
        p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&b❄ " + it.name()), EvadeHCF.c("&7New winter " + (it.type().equals("killmsg") ? "kill message" : it.type()) + "! Use it in &f/cosmetics")));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.6f);
        p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0, 1.2, 0), 60, 0.6, 0.8, 0.6, 0.02);
        EvadeHCF.msg(p, "&bYou unwrapped " + it.name() + "&b! &7Turn it on in the KitPvP cosmetics menu.");
    }

    // ---------------------------------------------------------------- Hub Snowball Fight

    private long snowEnd;
    private final Map<UUID, Integer> hits = new HashMap<>();

    private boolean inHub(Player p) {
        return hcf.hub != null && hcf.hub.in(p);
    }

    String startSnow() {
        if (snowEnd > 0) return "The Snowball Fight is already on.";
        if (!winter()) return "The Winter event is over.";
        snowEnd = System.currentTimeMillis() + g.cfg("winter.snowball-minutes", 5) * 60_000L;
        hits.clear();
        Bukkit.broadcast(EvadeHCF.c("&b&l❄ SNOWBALL FIGHT ❄ &7in the &fHub &7for " + g.cfg("winter.snowball-minutes", 5)
                + " minutes! Most hits wins &f3 Presents&7, 2nd and 3rd get 2 and 1. &8(/hub)"));
        for (Player p : Bukkit.getOnlinePlayers()) if (inHub(p)) refill(p);
        return null;
    }

    private void refill(Player p) {
        ItemStack s = p.getInventory().getItem(2);
        if (s == null || s.getType() == Material.AIR || s.getType() == Material.SNOWBALL) p.getInventory().setItem(2, new ItemStack(Material.SNOWBALL, 16));
    }

    private void snowTick() {
        if (snowEnd == 0) return;
        long left = snowEnd - System.currentTimeMillis();
        if (left <= 0) {
            endSnow(true);
            return;
        }
        if ((left / 1000) % 5 == 0)
            for (Player p : Bukkit.getOnlinePlayers()) if (inHub(p)) {
                refill(p);
                p.sendActionBar(EvadeHCF.c("&b❄ Snowball Fight &f" + EvadeHCF.time(left / 1000) + " &7| your hits: &f" + hits.getOrDefault(p.getUniqueId(), 0)));
            }
    }

    private String endSnow(boolean pay) {
        if (snowEnd == 0) return "The Snowball Fight isn't on.";
        snowEnd = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (inHub(p)) p.getInventory().remove(Material.SNOWBALL);
        if (!pay || hits.isEmpty()) {
            Bukkit.broadcast(EvadeHCF.c("&b❄ The Snowball Fight is over."));
            return null;
        }
        List<Map.Entry<UUID, Integer>> l = new ArrayList<>(hits.entrySet());
        l.sort((x, y) -> y.getValue() - x.getValue());
        StringBuilder b = new StringBuilder("&b&l❄ SNOWBALL FIGHT OVER ❄");
        int[] give = {3, 2, 1};
        for (int i = 0; i < Math.min(3, l.size()); i++) {
            Player p = Bukkit.getPlayer(l.get(i).getKey());
            String n = Bukkit.getOfflinePlayer(l.get(i).getKey()).getName();
            b.append("\n &f").append(i + 1).append(". ").append(n).append(" &7- ").append(l.get(i).getValue()).append(" hits");
            if (p != null) givePresent(p, give[i], "Snowball Fight #" + (i + 1));
        }
        Bukkit.broadcast(EvadeHCF.c(b.toString()));
        return null;
    }

    /** The Hub blocks item use; let snowballs through while the fight is on. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSnowThrow(PlayerInteractEvent e) {
        if (snowEnd == 0 || e.getItem() == null || e.getItem().getType() != Material.SNOWBALL || !inHub(e.getPlayer())) return;
        if (!e.getAction().isRightClick()) return;
        e.setUseItemInHand(Event.Result.ALLOW);
        e.setUseInteractedBlock(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSnowHit(ProjectileHitEvent e) {
        if (snowEnd == 0 || !(e.getEntity() instanceof Snowball sb) || !(sb.getShooter() instanceof Player a) || !(e.getHitEntity() instanceof Player v)) return;
        if (a == v || !inHub(a) || !inHub(v)) return;
        hits.merge(a.getUniqueId(), 1, Integer::sum);
        v.setVelocity(v.getVelocity().add(sb.getVelocity().normalize().multiply(0.35).setY(0.25)));
        v.getWorld().spawnParticle(Particle.SNOWFLAKE, v.getLocation().add(0, 1.2, 0), 12, 0.3, 0.4, 0.3, 0.02);
        a.playSound(a.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 0.5f, 1.6f);
    }

    // ================================================================ re-audit: Totem and Mini Totem

    /*
     * A pillar of blocks goes up in the warzone (guide51.totem.at "x z", default 150 -150; staff can move it with
     * /hcf totem here). Every block breaks in one hit for anyone who can fight (no tools needed, so gear doesn't decide
     * it), drops nothing, and the side that breaks the LAST block wins. Totem: 3x3 x 4 high (36 blocks), Mini Totem:
     * 2x2 x 3 (12). Whatever stood there before is saved and put back when it ends. No winner after
     * guide51.totem.minutes (20) and it ends empty. guide51.totem.times / minitotem.times stay empty until John picks.
     */
    private final Map<Block, Material> totem = new LinkedHashMap<>();
    private final Map<Block, org.bukkit.block.data.BlockData> totemBefore = new LinkedHashMap<>();
    private Location totemAt;
    private boolean totemMini;
    private long totemEnd;
    private int totemTotal;
    private BossBar totemBar;
    private TextDisplay totemLabel;
    private final Map<String, Integer> totemBreaks = new HashMap<>();

    boolean isTotem(Block b) {
        return !totem.isEmpty() && totem.containsKey(b);
    }

    /** guide51.totem.at "x z" on the HCF map, or null if it's in a place a totem can't go. */
    Location totemSpot() {
        World w = hcf.world();
        if (w == null) return null;
        String[] at = hcf.getConfig().getString("guide51.totem.at", "150 -150").trim().split("\\s+");
        int x, z;
        try {
            x = Integer.parseInt(at[0]);
            z = Integer.parseInt(at[1]);
        } catch (Exception ex) {
            return null;
        }
        int y = w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        return new Location(w, x, y, z);
    }

    /** Why the Totem can't go up here (null = fine): it needs open warzone or wilderness, never spawn, a road, a claim or a build. */
    String totemProblem(Location at) {
        if (at == null || !hcf.overworld(at)) return "The Totem goes on the HCF overworld map.";
        int x0 = at.getBlockX(), z0 = at.getBlockZ();
        if (hcf.inSafezone(at) || Math.abs(x0) <= 20 || Math.abs(z0) <= 20) return "The Totem spot is in spawn or on a main road.";
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++) {
                if (hcf.shaper != null && hcf.shaper.onRoad(x0 + dx, z0 + dz)) return "The Totem spot touches a road.";
                Team t = hcf.claimAt(x0 + dx, z0 + dz);
                if (t != null) return "The Totem spot is on " + t.name + "'s claim.";
            }
        World w = at.getWorld();
        int gy = w.getHighestBlockYAt(x0, z0, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++)
                for (int y = gy - 1; y <= gy + 6; y++) {
                    Block b = w.getBlockAt(x0 + dx, y, z0 + dz);
                    if (b.getState() instanceof org.bukkit.block.TileState || b.getType() == Material.SPAWNER) return "The Totem spot has a build on it (" + b.getType().name().toLowerCase(Locale.ROOT) + " at " + b.getX() + " " + b.getY() + " " + b.getZ() + ").";
                }
        return null;
    }

    String startTotem(boolean mini) {
        if (!totem.isEmpty()) return "A Totem is already up.";
        Location at = totemSpot();
        if (at == null) return "guide51.totem.at isn't a valid \"x z\".";
        World w = at.getWorld();
        int x0 = at.getBlockX(), z0 = at.getBlockZ(), gy = at.getBlockY();
        String bad = totemProblem(at);
        if (bad != null) return bad + " Move it with /hcf totem here.";
        int side = mini ? 2 : 3, high = mini ? 3 : 4, half = side / 2;
        totemMini = mini;
        totemBreaks.clear();
        // save everything the build touches (pad 7x7 under, and the air it fills), then build
        int pad = 3;
        for (int dx = -pad; dx <= pad; dx++)
            for (int dz = -pad; dz <= pad; dz++)
                for (int y = gy; y <= gy + high + 1; y++) {
                    Block b = w.getBlockAt(x0 + dx, y, z0 + dz);
                    totemBefore.put(b, b.getBlockData().clone());
                }
        for (int dx = -pad; dx <= pad; dx++)
            for (int dz = -pad; dz <= pad; dz++) {
                boolean edge = Math.abs(dx) == pad || Math.abs(dz) == pad;
                boolean corner = Math.abs(dx) == pad && Math.abs(dz) == pad;
                w.getBlockAt(x0 + dx, gy, z0 + dz).setType(corner ? Material.CHISELED_POLISHED_BLACKSTONE : edge ? Material.POLISHED_BLACKSTONE_BRICKS : Material.POLISHED_BLACKSTONE, false);
                for (int y = gy + 1; y <= gy + high + 1; y++) w.getBlockAt(x0 + dx, y, z0 + dz).setType(Material.AIR, false);
                if (corner) w.getBlockAt(x0 + dx, gy + 1, z0 + dz).setType(Material.RED_CANDLE, false);
            }
        for (int y = 0; y < high; y++) {
            Material m = y == high - 1 ? Material.REDSTONE_BLOCK : y % 2 == 0 ? Material.RED_NETHER_BRICKS : Material.CHISELED_RED_SANDSTONE;
            for (int dx = 0; dx < side; dx++)
                for (int dz = 0; dz < side; dz++) {
                    Block b = w.getBlockAt(x0 - half + dx, gy + 1 + y, z0 - half + dz);
                    b.setType(m, false);
                    totem.put(b, m);
                }
        }
        // light the candles
        for (int dx : new int[]{-pad, pad})
            for (int dz : new int[]{-pad, pad}) {
                Block c = w.getBlockAt(x0 + dx, gy + 1, z0 + dz);
                if (c.getBlockData() instanceof org.bukkit.block.data.Lightable li) {
                    li.setLit(true);
                    c.setBlockData(li, false);
                }
            }
        totemTotal = totem.size();
        List<String> saved = new ArrayList<>();
        for (Map.Entry<Block, org.bukkit.block.data.BlockData> en : totemBefore.entrySet())
            saved.add(en.getKey().getX() + " " + en.getKey().getY() + " " + en.getKey().getZ() + " " + en.getValue().getAsString());
        g.data().set("totem-restore.world", w.getName());
        g.data().set("totem-restore.blocks", saved);
        g.saveNow();
        totemAt = new Location(w, x0 + (side % 2 == 0 ? 0 : 0.5), gy + 1, z0 + (side % 2 == 0 ? 0 : 0.5));
        totemEnd = System.currentTimeMillis() + g.cfg("totem.minutes", 20) * 60_000L;
        String title = mini ? "Mini Totem" : "Totem";
        totemLabel = w.spawn(totemAt.clone().add(0, high + 0.6, 0), TextDisplay.class, d -> {
            d.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            d.setPersistent(false);
            d.addScoreboardTag("hcf_totem_label");
            d.setShadowed(true);
        });
        totemLabel();
        totemBar = Bukkit.createBossBar(legacy("&c&l" + title.toUpperCase(Locale.ROOT) + " &7at &f" + x0 + ", " + z0 + " &8- &7last break wins"), BarColor.RED, BarStyle.SEGMENTED_12);
        EvadeHCF.syncBar(totemBar, totemAt);
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 0.8f);
        EvadeHCF.hcfCast(EvadeHCF.c("&c&l" + title.toUpperCase(Locale.ROOT) + " &7is up at &f" + x0 + ", " + z0 + "&7! " + totemTotal
                + " blocks, each breaks in one hit. &fThe team that breaks the last block wins &f" + totemPoints() + " points&7."));
        EvadeHCF.discord(":red_circle: " + title + " is up at " + x0 + ", " + z0 + ". The team that breaks the last block wins.");
        return null;
    }

    private int totemPoints() {
        return totemMini ? g.cfg("minitotem.points", 8) : g.cfg("totem.points", 15);
    }

    private void totemLabel() {
        if (totemLabel == null || !totemLabel.isValid()) return;
        totemLabel.text(EvadeHCF.c("&c&l" + (totemMini ? "MINI TOTEM" : "TOTEM") + "\n&f" + totem.size() + "&7/" + totemTotal + " left\n&7Last break wins"));
    }

    private void totemTick() {
        if (totem.isEmpty()) return;
        if (System.currentTimeMillis() > totemEnd) {
            endTotem(null, "time ran out");
            return;
        }
        if (totemBar != null) {
            totemBar.setProgress(Math.max(0, Math.min(1, totem.size() / (double) totemTotal)));
            EvadeHCF.syncBar(totemBar, totemAt);
        }
        // a block that something else took away (a staff edit, an explosion) counts as gone
        totem.keySet().removeIf(b -> b.getType() != totem.get(b));
        if (totem.isEmpty()) endTotem(null, "the pillar was removed");
    }

    /** One hit breaks a Totem block for anyone who can fight; nothing drops. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTotemHit(org.bukkit.event.block.BlockDamageEvent e) {
        if (!isTotem(e.getBlock())) return;
        Player p = e.getPlayer();
        if (p.getGameMode() != GameMode.SURVIVAL || !hcf.canCap(p)) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(false);
        e.setInstaBreak(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTotemBreak(org.bukkit.event.block.BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!isTotem(b)) return;
        Player p = e.getPlayer();
        if (p.getGameMode() != GameMode.SURVIVAL || !hcf.canCap(p)) {
            e.setCancelled(true);
            return;
        }
        e.setCancelled(true); // we take the block away ourselves: no drops, no other plugin's rules
        totem.remove(b);
        b.setType(Material.AIR, false);
        b.getWorld().spawnParticle(Particle.BLOCK, b.getLocation().add(0.5, 0.5, 0.5), 25, 0.3, 0.3, 0.3, 0.1, Material.RED_NETHER_BRICKS.createBlockData());
        b.getWorld().playSound(b.getLocation(), Sound.BLOCK_NETHER_BRICKS_BREAK, 1f, 0.8f);
        String side = side(hcf, p);
        totemBreaks.merge(side, 1, Integer::sum);
        totemLabel();
        if (totem.isEmpty()) {
            endTotem(p, null);
            return;
        }
        if (totem.size() <= 5)
            EvadeHCF.barNear(totemAt, "&c&l" + (totemMini ? "Mini Totem" : "Totem") + " &f" + totem.size() + " &7left! &f" + p.getName() + " &7just broke one");
    }

    String endTotem(Player winner, String why) {
        if (totem.isEmpty() && totemBefore.isEmpty()) return "No Totem is up.";
        String title = totemMini ? "Mini Totem" : "Totem";
        Location at = totemAt;
        totem.clear();
        // put the ground back the way it was
        for (Map.Entry<Block, org.bukkit.block.data.BlockData> en : totemBefore.entrySet()) en.getKey().setBlockData(en.getValue(), false);
        totemBefore.clear();
        g.data().set("totem-restore", null);
        g.saveData();
        if (totemBar != null) totemBar.removeAll();
        totemBar = null;
        if (totemLabel != null) totemLabel.remove();
        totemLabel = null;
        hcf.autoEventStarted();
        if (winner == null) {
            EvadeHCF.hcfCast(EvadeHCF.c("&c&l" + title + " &7ended with no winner (" + why + ")."));
            return null;
        }
        String side = side(hcf, winner);
        int mine = totemBreaks.getOrDefault(side, 0);
        EvadeHCF.hcfCast(EvadeHCF.c("&c&l" + title.toUpperCase(Locale.ROOT) + ": &f" + winner.getName() + " &7broke the last block! &f" + sideName(side)
                + " &7wins &f" + totemPoints() + " points &8(" + mine + " of " + totemTotal + " blocks)&7."));
        for (Player o : Bukkit.getOnlinePlayers()) o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1f);
        if (at != null) at.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, at.clone().add(0, 1.5, 0), 80, 0.6, 1.2, 0.6, 0.4);
        EvadeHCF.discord(":red_circle: " + title + ": **" + winner.getName() + "** broke the last block. " + sideName(side) + " wins.");
        pay(totemMini ? "minitotem" : "totem", "&c&l" + title, side, totemPoints(), totemMini ? 0 : 1, 1, winner.getLocation());
        return null;
    }

    /** A restart mid-Totem: put the ground back (the label isn't saved). */
    void shutdownTotem() {
        if (!totemBefore.isEmpty()) endTotem(null, "server restart");
    }

    /** After a crash mid-Totem: the saved ground goes back on the next start. */
    private void restoreTotemAfterCrash() {
        List<String> l = g.data().getStringList("totem-restore.blocks");
        World w = Bukkit.getWorld(g.data().getString("totem-restore.world", ""));
        if (l.isEmpty() || w == null) return;
        int n = 0;
        for (String s : l) {
            String[] p = s.split(" ", 4);
            try {
                w.getBlockAt(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])).setBlockData(Bukkit.createBlockData(p[3]), false);
                n++;
            } catch (Exception ignored) {
            }
        }
        for (TextDisplay d : w.getEntitiesByClass(TextDisplay.class)) if (d.getScoreboardTags().contains("hcf_totem_label")) d.remove();
        g.data().set("totem-restore", null);
        g.saveData();
        hcf.getLogger().info("Put back " + n + " blocks from a Totem that was up when the server stopped.");
    }
}
