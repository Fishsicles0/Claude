package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * One shared fight log (C2, C5): every hit, fighting swing and heal splash of the last 2 minutes, kept in memory only.
 * C2: a death recap (damage by source, hits, pots, the killer's health and best combo in this fight), for real deaths
 * and for KitPvP/Practice/FFA deaths, which cancel the lethal hit themselves (the cancelled lethal hit is still logged).
 * C5: /review <player> for staff: reach (median and share over 3.4), aim and clicks per second, no lag compensation,
 * so it's a pointer for watching someone, never proof.
 */
final class FightLog implements Listener {
    record Hit(long at, UUID attacker, UUID victim, double dmg, double reach, double angle, String cause) {}

    record Pot(long at, double selfIntensity) {}

    private static final long KEEP = 120_000, RECAP = 30_000;
    private final EvadeHCF hcf;
    private final Map<UUID, Deque<Hit>> hits = new HashMap<>(); // keyed by both attacker and victim
    private final Map<UUID, Deque<Long>> swings = new HashMap<>();
    private final Map<UUID, Deque<Pot>> pots = new HashMap<>();
    private final Map<UUID, Long> recapped = new HashMap<>();

    FightLog(EvadeHCF hcf) {
        this.hcf = hcf;
        Bukkit.getScheduler().runTaskTimer(hcf, this::prune, 1200L, 1200L);
    }

    private void prune() {
        long cut = System.currentTimeMillis() - KEEP;
        for (Deque<Hit> d : hits.values()) while (!d.isEmpty() && d.peekFirst().at() < cut) d.pollFirst();
        for (Deque<Long> d : swings.values()) while (!d.isEmpty() && d.peekFirst() < cut) d.pollFirst();
        for (Deque<Pot> d : pots.values()) while (!d.isEmpty() && d.peekFirst().at() < cut) d.pollFirst();
        hits.values().removeIf(Deque::isEmpty);
        swings.values().removeIf(Deque::isEmpty);
        pots.values().removeIf(Deque::isEmpty);
        recapped.values().removeIf(t -> System.currentTimeMillis() - t > 10_000);
    }

    private static <T> void push(Map<UUID, Deque<T>> m, UUID u, T t) {
        Deque<T> d = m.computeIfAbsent(u, x -> new ArrayDeque<>());
        d.addLast(t);
        while (d.size() > 600) d.pollFirst();
    }

    // ---------------------------------------------------------------- recording

    /** Logs hits; a cancelled hit only counts when it was lethal (the modes that end a fight by cancelling the killing blow). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        if (e.isCancelled() && (e.getFinalDamage() < v.getHealth() || !inArena(v))) return; // spawn/PvP-timer protection is not damage
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null || a == v) return;
        boolean melee = e.getDamager() == a;
        double reach = -1, angle = -1;
        if (melee) {
            Location eye = a.getEyeLocation();
            var box = v.getBoundingBox();
            double cx = Math.max(box.getMinX(), Math.min(eye.getX(), box.getMaxX()));
            double cy = Math.max(box.getMinY(), Math.min(eye.getY(), box.getMaxY()));
            double cz = Math.max(box.getMinZ(), Math.min(eye.getZ(), box.getMaxZ()));
            reach = eye.toVector().distance(new Vector(cx, cy, cz));
            Vector to = box.getCenter().subtract(eye.toVector());
            if (reach >= 1.5 && to.lengthSquared() > 1e-6) angle = Math.toDegrees(eye.getDirection().angle(to.normalize())); // up close, aim angles mean nothing
        }
        Hit h = new Hit(System.currentTimeMillis(), a.getUniqueId(), v.getUniqueId(), e.getFinalDamage(), reach, angle,
                melee ? "melee" : e.getDamager().getType().name().toLowerCase(Locale.ROOT));
        push(hits, a.getUniqueId(), h);
        push(hits, v.getUniqueId(), h);
    }

    private boolean inArena(Player v) {
        KitPvp kp = hcf.kitpvp;
        return kp != null && (kp.in(v) || (kp.duels != null && kp.duels.busy(v)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOtherDamage(EntityDamageEvent e) {
        if (e instanceof EntityDamageByEntityEvent || !(e.getEntity() instanceof Player v)) return;
        push(hits, v.getUniqueId(), new Hit(System.currentTimeMillis(), null, v.getUniqueId(), e.getFinalDamage(), -1, -1,
                e.getCause().name().toLowerCase(Locale.ROOT).replace('_', ' ')));
    }

    /** Only swings with another player within 4 blocks count, so mining and building don't read as clicking. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwing(PlayerAnimationEvent e) {
        Player p = e.getPlayer();
        for (Player o : p.getWorld().getNearbyPlayers(p.getLocation(), 4))
            if (o != p) {
                push(swings, p.getUniqueId(), System.currentTimeMillis());
                return;
            }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent e) {
        ThrownPotion tp = e.getPotion();
        if (!(tp.getShooter() instanceof Player p)) return;
        if (tp.getEffects().stream().noneMatch(x -> x.getType().equals(PotionEffectType.INSTANT_HEALTH))) return;
        push(pots, p.getUniqueId(), new Pot(System.currentTimeMillis(), e.getIntensity(p)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        recapped.remove(e.getPlayer().getUniqueId());
    }

    // ---------------------------------------------------------------- C2 death recap

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        recap(e.getEntity(), e.getEntity().getKiller());
    }

    /** Sends the recap a few ticks later (after the lethal hit is logged); KitPvP and Practice call this for their own deaths. */
    void recap(Player v, Player killer) {
        if (v == null) return;
        UUID u = v.getUniqueId();
        Long last = recapped.get(u);
        if (last != null && System.currentTimeMillis() - last < 2000) return;
        recapped.put(u, System.currentTimeMillis());
        UUID ku = killer == null ? null : killer.getUniqueId();
        Bukkit.getScheduler().runTaskLater(hcf, () -> {
            if (v.isOnline()) for (String s : lines(u, ku)) v.sendMessage(EvadeHCF.c(s));
        }, 5L);
    }

    private List<String> lines(UUID u, UUID ku) {
        long since = System.currentTimeMillis() - RECAP;
        Map<String, double[]> bySource = new LinkedHashMap<>(); // name -> {damage, hits}
        int landed = 0;
        List<Hit> fight = new ArrayList<>();
        for (Hit h : hits.getOrDefault(u, new ArrayDeque<>())) {
            if (h.at() < since) continue;
            if (u.equals(h.attacker())) {
                landed++;
                fight.add(h);
                continue;
            }
            if (!u.equals(h.victim())) continue;
            fight.add(h);
            String src = h.attacker() == null ? "&7" + h.cause() : "&f" + name(h.attacker()) + (h.cause().equals("melee") ? "" : " &8(" + h.cause() + ")");
            double[] s = bySource.computeIfAbsent(src, x -> new double[2]);
            s[0] += h.dmg();
            s[1]++;
        }
        if (bySource.isEmpty() && landed == 0) return List.of();
        int used = 0, missed = 0;
        for (Pot p : pots.getOrDefault(u, new ArrayDeque<>())) {
            if (p.at() < since) continue;
            used++;
            if (p.selfIntensity() < 0.5) missed++;
        }
        List<String> out = new ArrayList<>();
        out.add("&8&m                              ");
        out.add("&c&lDEATH RECAP &8(Last 30 seconds)");
        bySource.entrySet().stream().sorted((x, y) -> Double.compare(y.getValue()[0], x.getValue()[0])).limit(5).forEach(en ->
                out.add(String.format(Locale.ROOT, " %s &8» &c%.1f❤ &7in &f%d &7hit%s", en.getKey(), en.getValue()[0] / 2, (int) en.getValue()[1], en.getValue()[1] == 1 ? "" : "s")));
        out.add(" &7You landed &f" + landed + " &7hit" + (landed == 1 ? "" : "s") + (used > 0 ? " &8• &7pots &f" + used + " &8(&c" + missed + " missed&8)" : ""));
        if (ku != null && !ku.equals(u)) {
            // best combo in this fight: the killer's longest run of hits on you before you hit back
            int run = 0, best = 0;
            for (Hit h : fight) {
                if (ku.equals(h.attacker()) && u.equals(h.victim())) best = Math.max(best, ++run);
                else if (u.equals(h.attacker()) && ku.equals(h.victim())) run = 0;
            }
            Player k = Bukkit.getPlayer(ku);
            out.add(String.format(Locale.ROOT, " &7%s had %s &7left &8• &7best combo on you &f%d", name(ku), k == null ? "&8?" : String.format(Locale.ROOT, "&c%.1f❤", k.getHealth() / 2), best));
        }
        out.add("&8&m                              ");
        return out;
    }

    private static String name(UUID u) {
        Player p = Bukkit.getPlayer(u);
        if (p != null) return p.getName();
        String n = Bukkit.getOfflinePlayer(u).getName();
        return n == null ? "?" : n;
    }

    // ---------------------------------------------------------------- C5 staff review

    void review(CommandSender s, String[] a) {
        if (!EvadeHCF.staff(s)) {
            EvadeHCF.bad(s, "Staff only.");
            return;
        }
        if (a.length == 0) {
            EvadeHCF.bad(s, "Use &f/review <player>&c: reach, aim and CPS over the last 2 minutes.");
            return;
        }
        Player t = Bukkit.getPlayerExact(a[0]);
        UUID u = t != null ? t.getUniqueId() : Bukkit.getOfflinePlayer(a[0]).getUniqueId();
        long cut = System.currentTimeMillis() - KEEP;
        List<Hit> mine = new ArrayList<>();
        for (Hit h : hits.getOrDefault(u, new ArrayDeque<>())) if (h.at() >= cut && u.equals(h.attacker()) && h.reach() >= 0) mine.add(h);
        List<Long> sw = new ArrayList<>();
        for (Long l : swings.getOrDefault(u, new ArrayDeque<>())) if (l >= cut) sw.add(l);
        EvadeHCF.msg(s, "&c&lREVIEW &8» &f" + a[0] + " &8(last 2 minutes, melee only, no lag compensation)");
        if (mine.isEmpty()) EvadeHCF.msg(s, "No melee hits logged.");
        else {
            double[] r = mine.stream().mapToDouble(Hit::reach).sorted().toArray();
            double med = r[r.length / 2], max = r[r.length - 1];
            long over = Arrays.stream(r).filter(x -> x > 3.4).count();
            EvadeHCF.msg(s, String.format(Locale.ROOT, "Hits &f%d &8• &7reach median %s%.2f &7max &f%.2f &8• &f%d%% &7over 3.4", r.length, med > 3.1 ? "&c" : "&f", med, max, Math.round(100.0 * over / r.length)));
            double[] an = mine.stream().filter(h -> h.angle() >= 0).mapToDouble(Hit::angle).sorted().toArray();
            if (an.length > 0) {
                long wide = Arrays.stream(an).filter(x -> x > 60).count();
                EvadeHCF.msg(s, String.format(Locale.ROOT, "Aim off-centre median &f%.0f° &7max &f%.0f° &8• &f%d%% &7over 60° &8(hits at 1.5+ blocks)", an[an.length / 2], an[an.length - 1], Math.round(100.0 * wide / an.length)));
            }
        }
        Map<Long, Integer> perSec = new HashMap<>();
        for (Long l : sw) perSec.merge(l / 1000, 1, Integer::sum);
        int max = perSec.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        double avg = perSec.values().stream().mapToInt(Integer::intValue).average().orElse(0);
        EvadeHCF.msg(s, String.format(Locale.ROOT, "CPS avg &f%.1f &7peak %s%d &8(&f%d &7swings near other players)", avg, max >= 20 ? "&c" : "&f", max, sw.size()));
        EvadeHCF.msg(s, "&8Compare with the anti-cheat flags and watch them before acting. Nothing here is proof on its own.");
    }
}
