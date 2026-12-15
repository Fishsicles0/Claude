package com.evaderaid.hcf;

import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.*;

/**
 * K53: Last Man Standing. A 60-second sign-up (/lms join), then everyone gets the same kit in one arena, a border
 * closes in, and a death puts you out to spectate. The last one alive wins 200 coins; everyone who played gets 20.
 * Opens on its own every kitpvp.lms-every-minutes (120) when 6+ people are in KitPvP, or by staff with /lms open.
 */
final class KpLms implements Listener {
    enum State {IDLE, SIGNUP, LIVE}

    private static final List<String> KITS = List.of("nodebuff", "diamond", "classic", "soup", "gapple", "boxing");
    private final EvadeHCF hcf;
    private final KpDuels duels;
    State state = State.IDLE;
    private final LinkedHashSet<UUID> joined = new LinkedHashSet<>();
    private final Set<UUID> alive = new LinkedHashSet<>(), out = new HashSet<>();
    private KpDuels.Arena arena;
    private KpDuels.DKit kit;
    private int left;
    private long nextAuto;
    private WorldBorder border;

    KpLms(EvadeHCF hcf, KpDuels duels) {
        this.hcf = hcf;
        this.duels = duels;
        nextAuto = System.currentTimeMillis() + every();
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L, 20L);
    }

    private long every() {
        return Math.max(30, hcf.getConfig().getInt("kitpvp.lms-every-minutes", 120)) * 60_000L;
    }

    boolean in(Player p) {
        return state == State.LIVE && (alive.contains(p.getUniqueId()) || out.contains(p.getUniqueId()));
    }

    void command(Player p, String[] a) {
        String sub = a.length == 0 ? "join" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "open", "start" -> {
                if (!EvadeHCF.staff(p)) {
                    EvadeHCF.bad(p, "Staff only. It opens by itself every couple of hours.");
                    return;
                }
                if (state != State.IDLE) EvadeHCF.bad(p, "Last Man Standing is already " + state.name().toLowerCase(Locale.ROOT) + ".");
                else open();
            }
            case "stop" -> {
                if (!EvadeHCF.staff(p)) return;
                finish(null, "stopped by staff");
            }
            case "leave" -> {
                if (joined.remove(p.getUniqueId())) EvadeHCF.msg(p, "You left the sign-up.");
                else if (state == State.LIVE && alive.contains(p.getUniqueId())) {
                    eliminate(p, "left");
                    leaveSpectating(p);
                } else leaveSpectating(p);
            }
            default -> {
                if (state != State.SIGNUP) {
                    EvadeHCF.bad(p, state == State.LIVE ? "A round is already running. Watch the next sign-up." : "No sign-up open. It opens every couple of hours when KitPvP is busy.");
                    return;
                }
                if (!duels.ready(p, true)) return;
                if (joined.size() >= 16) {
                    EvadeHCF.bad(p, "It's full (16).");
                    return;
                }
                if (joined.add(p.getUniqueId())) EvadeHCF.msg(p, "You're in &6Last Man Standing&7 (" + joined.size() + "/16). Stay on the spawn island.");
            }
        }
    }

    void open() {
        state = State.SIGNUP;
        left = 60;
        joined.clear();
        nextAuto = System.currentTimeMillis() + every();
        var line = EvadeHCF.c("&6&lLAST MAN STANDING &8» &7Same kit for everyone, the border closes in, one life. ")
                .append(EvadeHCF.c("&a&l[JOIN]").clickEvent(ClickEvent.runCommand("/lms join")));
        for (Player p : duels.world.getPlayers()) p.sendMessage(line);
    }

    private void tick() {
        switch (state) {
            case IDLE -> {
                if (System.currentTimeMillis() >= nextAuto) {
                    nextAuto = System.currentTimeMillis() + every();
                    long here = duels.world.getPlayers().stream().filter(p -> hcf.kitpvp != null && hcf.kitpvp.in(p)).count();
                    if (here >= 6) open();
                }
            }
            case SIGNUP -> {
                left--;
                if (left == 30 || left == 10) for (Player p : duels.world.getPlayers())
                    p.sendMessage(EvadeHCF.c("&6Last Man Standing &7starts in &f" + left + "s &8(" + joined.size() + " in) ").append(EvadeHCF.c("&a[JOIN]").clickEvent(ClickEvent.runCommand("/lms join"))));
                if (left <= 0) begin();
            }
            case LIVE -> {
                left++;
                if (border != null && left == 20) border.setSize(8, 150); // close in over 2.5 minutes after a 20 s start
                double half = border.getSize() / 2;
                Location mid = new Location(duels.world, arena.cx() + 0.5, arena.cy() + 8, arena.cz() + 0.5, 0, 60);
                for (UUID u : new ArrayList<>(alive)) {
                    Player p = Bukkit.getPlayer(u);
                    if (p == null || !alive.contains(u)) continue;
                    Location l = p.getLocation();
                    if (Math.abs(l.getX() - border.getCenter().getX()) > half || Math.abs(l.getZ() - border.getCenter().getZ()) > half) {
                        // the per-player border is only a visual: the damage is ours, through the same lethal check
                        if (p.getHealth() <= 2.0) {
                            eliminate(p, "the border");
                            continue;
                        }
                        p.damage(2.0);
                        p.sendActionBar(EvadeHCF.c("&c&lOUTSIDE THE BORDER &7- get back in!"));
                        continue;
                    }
                    p.sendActionBar(EvadeHCF.c("&6&lLMS &8» &f" + alive.size() + " &7left &8• &7border &f" + (int) border.getSize()));
                }
                for (UUID u : out) {
                    Player s = Bukkit.getPlayer(u);
                    if (s != null && (s.getWorld() != mid.getWorld() || s.getLocation().distanceSquared(mid) > 40 * 40)) s.teleport(mid);
                }
                if (left > 300) finish(null, "time ran out"); // 5 minutes at most
            }
        }
    }

    private void begin() {
        joined.removeIf(u -> {
            Player p = Bukkit.getPlayer(u);
            return p == null || !duels.ready(p, false);
        });
        int min = hcf.getConfig().getInt("kitpvp.lms-min-players", 3);
        if (joined.size() < min) {
            for (UUID u : joined) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) EvadeHCF.msg(p, "Last Man Standing was called off: it needs " + min + " players.");
            }
            joined.clear();
            state = State.IDLE;
            return;
        }
        List<String> ks = new ArrayList<>(KITS);
        Collections.shuffle(ks);
        arena = null;
        for (String k : ks) {
            if (!KpDuels.KITS.containsKey(k)) continue;
            KpDuels.Arena a = duels.freeArena(k);
            if (a != null && !a.sumo()) {
                arena = a;
                kit = KpDuels.KITS.get(k);
                break;
            }
        }
        if (arena == null) {
            for (UUID u : joined) {
                Player p = Bukkit.getPlayer(u);
                if (p != null) EvadeHCF.msg(p, "Last Man Standing was called off: every arena is busy.");
            }
            joined.clear();
            state = State.IDLE;
            return;
        }
        duels.busy.add(arena.id());
        duels.clean(arena);
        World w = duels.world;
        border = Bukkit.createWorldBorder();
        border.setCenter(arena.cx() + 0.5, arena.cz() + 0.5);
        border.setSize(Math.max(12, Math.min(arena.half(), arena.halfZ()) * 2 - 1));
        border.setDamageAmount(1.0);
        border.setDamageBuffer(0);
        border.setWarningDistance(2);
        state = State.LIVE;
        left = 0;
        alive.clear();
        out.clear();
        int i = 0, n = joined.size();
        double r = Math.max(3, Math.min(arena.half(), arena.halfZ()) - 3);
        for (UUID u : joined) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            alive.add(u);
            duels.prep(p, kit, i % 2 == 0);
            double ang = 2 * Math.PI * i++ / n;
            Location at = arena.spawnA(w).clone();
            at.setX(arena.cx() + 0.5 + Math.cos(ang) * r);
            at.setZ(arena.cz() + 0.5 + Math.sin(ang) * r);
            at.setYaw((float) Math.toDegrees(Math.atan2(Math.cos(ang), -Math.sin(ang)))); // facing the middle
            p.teleport(at);
            p.setWorldBorder(border);
            EvadeHCF.msg(p, "&6&lLAST MAN STANDING &8» &7Kit: &f" + kit.name() + "&7. One life. The border starts closing in 20 seconds.");
        }
        joined.clear();
    }

    private void eliminate(Player p, String why) {
        if (!alive.remove(p.getUniqueId())) return;
        out.add(p.getUniqueId());
        p.setGameMode(GameMode.SPECTATOR);
        p.teleport(new Location(duels.world, arena.cx() + 0.5, arena.cy() + 8, arena.cz() + 0.5, 0, 60));
        for (UUID u : alive) {
            Player o = Bukkit.getPlayer(u);
            if (o != null) EvadeHCF.msg(o, "&c" + p.getName() + " &7is out (" + why + "). &f" + alive.size() + " &7left.");
        }
        EvadeHCF.msg(p, "You're out (" + why + "). Watching till the end; &f/lms leave &7to go back now.");
        if (alive.size() <= 1) {
            UUID w = alive.isEmpty() ? null : alive.iterator().next();
            Bukkit.getScheduler().runTask(hcf, () -> finish(w, null));
        }
    }

    private void finish(UUID winner, String why) {
        if (state == State.SIGNUP) {
            joined.clear();
            state = State.IDLE;
            return;
        }
        if (state != State.LIVE) return;
        state = State.IDLE;
        Set<UUID> all = new HashSet<>(alive);
        all.addAll(out);
        Set<String> paidIps = new HashSet<>();
        for (UUID u : all) {
            Player p = Bukkit.getPlayer(u);
            boolean firstOnIp = p == null || paidIps.add(Collector.ipKey(p));
            if (hcf.kitpvp != null && hcf.kitpvp.extras != null && (u.equals(winner) || firstOnIp)) hcf.kitpvp.extras.addCoins(u, u.equals(winner) ? 200 : 20);
            if (p != null && p.isOnline() && hcf.kitpvp != null && hcf.kitpvp.in(p)) duels.home(p);
        }
        String msg = winner == null ? "&6&lLAST MAN STANDING &8» &7Over" + (why == null ? "" : " (" + why + ")") + ". No winner."
                : "&6&lLAST MAN STANDING &8» &f" + Bukkit.getOfflinePlayer(winner).getName() + " &7is the last one standing! &e+200 coins";
        for (Player p : duels.world.getPlayers()) p.sendMessage(EvadeHCF.c(msg));
        if (arena != null) {
            duels.clean(arena);
            duels.busy.remove(arena.id());
        }
        alive.clear();
        out.clear();
        border = null;
    }

    // ---------------------------------------------------------------- fighting

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player v) || !in(v)) return;
        Player a = EvadeHCF.attacker(e.getDamager());
        if (a == null) return;
        boolean both = alive.contains(v.getUniqueId()) && alive.contains(a.getUniqueId()) && left >= 3; // 3 s to get your bearings
        if (!both) e.setCancelled(true); // only ever cancel: never undo the anticheat
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !in(p)) return;
        if (!alive.contains(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            e.setCancelled(true);
            return;
        }
        if (!e.isCancelled() && e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            String why = e instanceof EntityDamageByEntityEvent be && EvadeHCF.attacker(be.getDamager()) instanceof Player k ? "killed by " + k.getName()
                    : e.getCause() == EntityDamageEvent.DamageCause.WORLD_BORDER ? "the border" : "died";
            if (hcf.fightLog != null) hcf.fightLog.recap(p, e instanceof EntityDamageByEntityEvent be2 ? EvadeHCF.attacker(be2.getDamager()) : null);
            eliminate(p, why);
        }
    }

    private static final Set<String> TALK = Set.of("lms", "lastmanstanding", "msg", "tell", "w", "r", "reply", "helpop", "report", "ping");
    private static final Set<String> GO_HOME = Set.of("spawn", "hub", "lobby", "leave", "kitpvp", "practice", "l");

    /** Fighters can't /spawn out and stall the round; spectators who use /spawn or /hub just go home. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(org.bukkit.event.player.PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!in(p)) return;
        String label = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        if (TALK.contains(label) || EvadeHCF.staff(p) && label.equals("lms")) return;
        e.setCancelled(true);
        if (out.contains(p.getUniqueId()) && GO_HOME.contains(label)) leaveSpectating(p);
        else EvadeHCF.bad(p, alive.contains(p.getUniqueId()) ? "You're in Last Man Standing. &f/lms leave &cto give up." : "You're watching Last Man Standing. &f/lms leave &cor &f/spawn &cto go back.");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent e) {
        Player p = e.getPlayer();
        if (state != State.LIVE || !alive.contains(p.getUniqueId()) || arena == null) return;
        Location to = e.getTo();
        if (to.getWorld() != duels.world || Math.abs(to.getX() - arena.cx()) > arena.half() + 6 || Math.abs(to.getZ() - arena.cz()) > arena.halfZ() + 6)
            Bukkit.getScheduler().runTask(hcf, () -> {
                if (alive.contains(p.getUniqueId())) {
                    eliminate(p, "left the arena");
                    leaveSpectating(p);
                }
            });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        joined.remove(p.getUniqueId());
        if (alive.contains(p.getUniqueId())) {
            eliminate(p, "logged off");
            p.setGameMode(GameMode.SURVIVAL);
            p.setWorldBorder(null);
        }
        if (out.remove(p.getUniqueId())) {
            p.setGameMode(GameMode.SURVIVAL);
            p.setWorldBorder(null);
        }
    }

    /** Spectators who leave early go home. */
    void leaveSpectating(Player p) {
        if (out.remove(p.getUniqueId())) duels.home(p);
    }
}
