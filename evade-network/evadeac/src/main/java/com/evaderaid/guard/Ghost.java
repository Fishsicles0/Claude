package com.evaderaid.guard;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The ghost watcher (1.1.0). While a player is fighting, a fake player that exists only in THEIR game (no server
 * entity, nothing for anyone else, nothing to render: it's invisible and kept out of the tab list) follows them,
 * always a couple of blocks behind their back.
 *
 * A normal client can only hit what is under its crosshair, and the ghost is never in front of them, so a normal
 * player can't hit it. Kill aura, trigger bots and "hit everything around me" cheats attack nearby players from
 * the client's entity list, so they hit it. A hit on the ghost while it was well away from where the player was
 * looking is flagged as "Ghost (kill aura)". The hit packet is dropped, so nothing happens in game.
 *
 * Cost: per watched player, one teleport packet per tick to that one player. No server entity, no world access.
 */
final class Ghost extends PacketListenerAbstract {
    static final class G {
        final int eid;
        final UUID uuid;
        final String name;
        long until;
        volatile double x, y, z;
        /** 1.4.5: where it stood lately (ms, x, y, z); their screen shows it a ping late. */
        final java.util.concurrent.ConcurrentLinkedDeque<double[]> trail = new java.util.concurrent.ConcurrentLinkedDeque<>();
        int hits, closeHits;
        final ArrayDeque<Long> facing = new ArrayDeque<>();
        boolean forced; // staff /guard ghost: stays until its time is up, fight or not
        // 1.8.1 parking (see shouldPark)
        volatile boolean parked;
        float lastYaw;
        boolean hasYaw;
        long parkUntil;
        // 1.1.0 lure: a ghost that stands still off to one side, IN view, for 2-3 s. Nobody can see it (invisible),
        // so a hand on a mouse has no reason to turn to it. Aim assist pulls toward any "player" near the crosshair.
        boolean lure;
        double startAngle = -1, minAngle = 999;
        int towardTicks, ticks;

        G(int eid, UUID uuid, String name) {
            this.eid = eid;
            this.uuid = uuid;
            this.name = name;
        }
    }

    private static final java.util.regex.Pattern VALID = java.util.regex.Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private final EvadeGuard g;
    /** watched player -> their ghost */
    final Map<UUID, G> active = new ConcurrentHashMap<>();
    /** watched player -> their lure (aim assist test), separate from the watcher */
    final Map<UUID, G> lures = new ConcurrentHashMap<>();
    long luresSent;
    private final Map<UUID, Long> cooldown = new HashMap<>();
    long spawned, caught;

    private Ghost(EvadeGuard g) {
        super(PacketListenerPriority.LOW);
        this.g = g;
    }

    static Ghost register(EvadeGuard g) {
        Ghost gh = new Ghost(g);
        gh.loadNames();
        PacketEvents.getAPI().getEventManager().registerListener(gh);
        Bukkit.getScheduler().runTaskTimer(g, gh::tick, 1L, 1L);
        return gh;
    }

    void unregister() {
        PacketEvents.getAPI().getEventManager().unregisterListener(this);
        for (UUID u : new ArrayList<>(active.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) stop(p);
        }
        active.clear();
        for (var l : lures.entrySet()) { // 3.1.0: a reload in the middle of a lure left it standing on their screen
            Player p = Bukkit.getPlayer(l.getKey());
            if (p == null) continue;
            send(p, new WrapperPlayServerDestroyEntities(l.getValue().eid));
            send(p, new WrapperPlayServerPlayerInfoRemove(l.getValue().uuid));
            unteam(p, l.getValue());
        }
        lures.clear();
    }

    private org.bukkit.configuration.ConfigurationSection c() {
        return g.section("ghost"); // 1.6.0: thread-safe copy
    }

    private static void send(Player p, PacketWrapper<?> w) {
        PacketEvents.getAPI().getPlayerManager().sendPacketSilently(p, w);
    }

    // ---------------------------------------------------------------- who gets a ghost

    /** Combat VL that makes "suspects" mode watch someone. */
    private double combatVl(PData d) {
        double v = 0;
        for (var e : d.vl.entrySet()) {
            String k = e.getKey();
            if (k.equals("reach") || k.equals("aim") || k.equals("multiaura") || k.equals("wallhit") || k.equals("criticals")
                    || k.equals("clicks") || k.startsWith("EvadeAC") || k.startsWith("Matrix")) v += e.getValue();
        }
        return v;
    }

    private boolean fighting(PData d, long now) {
        long last = 0;
        for (long[] h : d.hits) last = Math.max(last, h[0]);
        return now - last < c().getLong("fight-seconds", 6) * 1000L || now - d.attackedAt < c().getLong("fight-seconds", 6) * 1000L;
    }

    private void tick() {
        if (!c().getBoolean("enabled", true)) {
            if (!active.isEmpty()) unregisterAll();
            return;
        }
        long now = System.currentTimeMillis();
        String mode = c().getString("watch", "fighters");
        for (Player p : Bukkit.getOnlinePlayers()) {
            PData d = g.data(p);
            if (d == null) continue;
            G lu = lures.get(p.getUniqueId());
            if (lu != null) lureTick(p, d, lu, now);
            G gh = active.get(p.getUniqueId());
            boolean ok = !p.isDead() && !g.skip(p, d, "ghost");
            if (gh != null) {
                if (!ok || now > gh.until) {
                    g.alerts.debug(d, "&8ghost #" + gh.eid + " leaves (" + (!ok ? "not checked right now" : "fight over") + ")");
                    if (c().getBoolean("log", false)) g.getLogger().info("ghost " + gh.eid + " for " + p.getName() + " leaves: ok=" + ok + " lag/skip, late=" + (now - gh.until));
                    stop(p);
                    continue;
                }
                if (fighting(d, now) && !forced(gh)) gh.until = Math.max(gh.until, now + c().getLong("fight-seconds", 6) * 1000L);
                move(p, gh, false);
                continue;
            }
            if (!ok || mode.equals("off") || active.size() >= c().getInt("max-ghosts", 60)) continue;
            Long cd = cooldown.get(p.getUniqueId());
            if (cd != null && now < cd) continue;
            if (!fighting(d, now)) continue;
            if (mode.equals("suspects") && combatVl(d) < c().getDouble("suspect-vl", 2)) continue;
            start(p, c().getLong("fight-seconds", 6) * 1000L);
        }
    }

    private static boolean forced(G gh) {
        return gh.forced;
    }

    private void unregisterAll() {
        for (UUID u : new ArrayList<>(active.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) stop(p);
            else active.remove(u);
        }
    }

    // ---------------------------------------------------------------- spawn / move / remove

    /** A name that looks like a real player but isn't online (so nothing clashes in their tab list). */
    private volatile String[] nameCache = new String[0];
    private long nameCacheAt;

    private String fakeName() {
        List<String> pool = new ArrayList<>();
        // Bukkit.getOfflinePlayers() lists every player who ever joined, and getName() of an offline player reads their .dat
        // file: up to 400 files. Sample them at start and every 10 minutes, off the main thread; made-up names fill the gap until then.
        if (System.currentTimeMillis() - nameCacheAt > 600_000L) loadNames();
        String[] off = nameCache;
        for (int i = 0; i < Math.min(off.length, 400); i++) {
            String n = off[ThreadLocalRandom.current().nextInt(off.length)];
            if (n != null && Bukkit.getPlayerExact(n) == null) pool.add(n);
            if (pool.size() >= 8) break;
        }
        if (!pool.isEmpty()) return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        return madeUp();
    }

    private void loadNames() {
        nameCacheAt = System.currentTimeMillis();
        Bukkit.getScheduler().runTaskAsynchronously(g, () -> nameCache = sampleNames());
    }

    private static String[] sampleNames() {
        OfflinePlayer[] all = Bukkit.getOfflinePlayers();
        List<String> pick = new ArrayList<>();
        for (int i = 0; i < Math.min(all.length, 400); i++) {
            String n = all[ThreadLocalRandom.current().nextInt(all.length)].getName();
            if (n != null && VALID.matcher(n).matches()) pick.add(n);
        }
        return pick.toArray(new String[0]);
    }

    private static String madeUp() {
        String[] a = {"Shadow", "Frost", "Ember", "Night", "Storm", "Viper", "Echo", "Raven", "Blaze", "Drift"};
        return a[ThreadLocalRandom.current().nextInt(a.length)] + ThreadLocalRandom.current().nextInt(10, 9999);
    }

    G start(Player p, long millis) {
        G old = active.get(p.getUniqueId());
        if (old != null) return old;
        G gh = spawn(p, millis, behind(p));
        active.put(p.getUniqueId(), gh);
        spawned++;
        PData d = g.data(p);
        if (d != null) g.alerts.debug(d, "&8ghost #" + gh.eid + " (" + gh.name + ") is watching");
        return gh;
    }

    /** Puts a still, invisible lure about 35° to one side of where they look, at eye height, 3 blocks out. */
    G lure(Player p, long millis) {
        if (lures.containsKey(p.getUniqueId())) return null;
        Location eye = p.getEyeLocation();
        int side = ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
        double yaw = Math.toRadians(eye.getYaw() + side * c().getDouble("lure-angle", 35));
        double dist = c().getDouble("lure-distance", 3.0);
        Vector3d at = new Vector3d(eye.getX() - Math.sin(yaw) * dist, eye.getY() - 1.5, eye.getZ() + Math.cos(yaw) * dist);
        G gh = spawn(p, millis, at);
        gh.lure = true;
        lures.put(p.getUniqueId(), gh);
        luresSent++;
        return gh;
    }

    private void lureTick(Player p, PData d, G lu, long now) {
        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection();
        Vector to = new Vector(lu.x - eye.getX(), lu.y + 1.5 - eye.getY(), lu.z - eye.getZ());
        double ang = Math.toDegrees(look.angle(to));
        // how close the crosshair is to any REAL player: following a real enemy past the lure means nothing
        double real = 180;
        // 1.4.5: where they SEE the real players: their screen shows them a ping late, so every recent position counts
        // (soak test: a fair bot at 120 ms tracking a Speed II opponent who ran past the lure looked "pulled")
        long since = now - p.getPing() - 200;
        for (Player o : p.getWorld().getPlayers()) {
            if (o == p || o.getLocation().distanceSquared(eye) > 100) continue;
            Vector t = o.getLocation().add(0, 1.2, 0).toVector().subtract(eye.toVector());
            real = Math.min(real, Math.toDegrees(look.angle(t)));
            PData od = g.data(o);
            if (od == null) continue;
            int n = 0;
            for (var it = od.history.descendingIterator(); it.hasNext(); ) {
                PData.Snap sn = it.next();
                if (n++ >= 3 && sn.at() < since) break;
                Vector c = sn.box().getCenter().add(new Vector(0, 0.3, 0)).subtract(eye.toVector());
                real = Math.min(real, Math.toDegrees(look.angle(c)));
            }
        }
        // 1.8.1: a real player walking into the lure's line means their clicks would land on the lure instead of the
        // real player (the client picks the closest entity under the crosshair). Take the lure away at once, no verdict.
        if (realNear(p, lu.x, lu.y, lu.z, c().getDouble("lure-clear-degrees", 25))) {
            lures.remove(p.getUniqueId());
            send(p, new WrapperPlayServerDestroyEntities(lu.eid));
            send(p, new WrapperPlayServerPlayerInfoRemove(lu.uuid));
            unteam(p, lu);
            g.alerts.debug(d, "&8lure taken away: a real player came into its line");
            return;
        }
        if (lu.startAngle < 0) lu.startAngle = ang;
        lu.ticks++;
        if (ang <= c().getDouble("lure-lock-degrees", 8) && ang + c().getDouble("lure-real-margin", 15) < real) lu.towardTicks++; // locked on the lure, not on a person
        lu.minAngle = Math.min(lu.minAngle, ang);
        if (now < lu.until && !p.isDead()) return;
        lures.remove(p.getUniqueId());
        if (p.isOnline()) {
            send(p, new WrapperPlayServerDestroyEntities(lu.eid));
            send(p, new WrapperPlayServerPlayerInfoRemove(lu.uuid));
            unteam(p, lu);
        }
        g.deep.lureResult(p, d, lu.startAngle, lu.minAngle, lu.towardTicks, lu.ticks, false);
    }

    private G spawn(Player p, long millis, Vector3d at) {
        int eid = Bukkit.getUnsafe().nextEntityId();
        // the watcher and the lure must never share a name: taking one's team away would give the other its pushing back
        G o1 = active.get(p.getUniqueId()), o2 = lures.get(p.getUniqueId());
        String name = fakeName();
        for (int i = 0; i < 6 && (o1 != null && name.equals(o1.name) || o2 != null && name.equals(o2.name)); i++) name = i < 3 ? fakeName() : madeUp();
        G gh = new G(eid, UUID.randomUUID(), name);
        gh.until = System.currentTimeMillis() + millis;
        UserProfile prof = new UserProfile(gh.uuid, gh.name);
        var info = new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(prof, c().getBoolean("in-tab", false), ThreadLocalRandom.current().nextInt(20, 90), GameMode.SURVIVAL, null, null);
        send(p, new WrapperPlayServerPlayerInfoUpdate(EnumSet.of(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED, WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_GAME_MODE,
                WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LATENCY), info));
        gh.x = at.x;
        gh.y = at.y;
        gh.z = at.z;
        // 3.0.0: players push each other on their own screen, and this fake one pushed fair fighters around a little (found
        // with real clients). A team with collisions off stops that; it exists on this one player's screen only.
        send(p, new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams("w" + gh.eid, com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode.CREATE,
                new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.ScoreBoardTeamInfo(net.kyori.adventure.text.Component.text(gh.name), net.kyori.adventure.text.Component.empty(), net.kyori.adventure.text.Component.empty(),
                        com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.NameTagVisibility.NEVER, com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.CollisionRule.NEVER,
                        net.kyori.adventure.text.format.NamedTextColor.WHITE, com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.OptionData.NONE), gh.name));
        send(p, new WrapperPlayServerSpawnEntity(eid, Optional.of(gh.uuid), EntityTypes.PLAYER, at, 0f, p.getLocation().getYaw(), p.getLocation().getYaw(), 0, Optional.empty()));
        if (c().getBoolean("invisible", true))
            send(p, new WrapperPlayServerEntityMetadata(eid, List.of(new EntityData<>(0, EntityDataTypes.BYTE, (byte) 0x20))));
        return gh;
    }

    private void unteam(Player p, G gh) {
        send(p, new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams("w" + gh.eid, com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.TeamMode.REMOVE,
                (com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams.ScoreBoardTeamInfo) null));
    }

    void stop(Player p) {
        G gh = active.remove(p.getUniqueId());
        if (gh == null) return;
        cooldown.put(p.getUniqueId(), System.currentTimeMillis() + c().getLong("cooldown-seconds", 20) * 1000L);
        if (!p.isOnline()) return;
        send(p, new WrapperPlayServerDestroyEntities(gh.eid));
        send(p, new WrapperPlayServerPlayerInfoRemove(gh.uuid));
            unteam(p, gh);
    }

    /** Debug only: where our own fake players stand for this player. */
    String where(UUID u) {
        G a = active.get(u), l = lures.get(u);
        return (a == null ? "" : String.format(Locale.ROOT, " ghost %.2f %.2f %.2f", a.x, a.y, a.z)) + (l == null ? "" : String.format(Locale.ROOT, " lure %.2f %.2f %.2f", l.x, l.y, l.z));
    }

    void forget(UUID u) {
        active.remove(u);
        lures.remove(u);
        cooldown.remove(u);
    }

    /**
     * 1.8.1: is a real (non-spectator) player standing roughly in line with this spot, as the watched player sees it?
     * Then a click toward that real player can land on the invisible ghost/lure first (it is closer), which takes the
     * hit away from them and can look like "hit the ghost".
     */
    private boolean realNear(Player p, double gx, double gy, double gz, double degrees) {
        Location eye = p.getEyeLocation();
        Vector toGhost = new Vector(gx - eye.getX(), gy + 0.9 - eye.getY(), gz - eye.getZ());
        if (toGhost.lengthSquared() < 1e-6) return false;
        for (Player o : p.getWorld().getPlayers()) {
            if (o == p || o.getGameMode() == org.bukkit.GameMode.SPECTATOR || o.isDead()) continue;
            Vector t = o.getLocation().add(0, 0.9, 0).toVector().subtract(eye.toVector());
            if (t.lengthSquared() > 12 * 12) continue;
            if (Math.toDegrees(toGhost.angle(t)) < degrees) return true;
        }
        return false;
    }

    /**
     * 1.8.1: when the watched player may turn round toward the ghost (a real player is behind them, or their head is
     * turning fast), the ghost is parked under the ground behind them. A hand can't put a crosshair on it there (the
     * ground is in the way), so no fair hit is ever taken by it, while "hit everything near me" cheats still find it.
     */
    private boolean shouldPark(Player p, G gh) {
        Location l = p.getLocation();
        float yaw = l.getYaw();
        boolean turning = gh.hasYaw && Math.abs(Ghost.wrap(yaw - gh.lastYaw)) > c().getDouble("park-turn-degrees", 25);
        gh.lastYaw = yaw;
        gh.hasYaw = true;
        if (turning) gh.parkUntil = System.currentTimeMillis() + 400 + Math.min(400, p.getPing());
        if (System.currentTimeMillis() < gh.parkUntil) return true;
        Vector look = l.getDirection().setY(0);
        if (look.lengthSquared() < 1e-6) return false;
        look.normalize();
        for (Player o : p.getWorld().getPlayers()) {
            if (o == p || o.getGameMode() == org.bukkit.GameMode.SPECTATOR || o.isDead()) continue;
            Vector t = o.getLocation().toVector().subtract(l.toVector()).setY(0);
            if (t.lengthSquared() > 8 * 8 || t.lengthSquared() < 1e-6) continue;
            if (Math.toDegrees(look.angle(t)) > 90) return true; // someone behind them: they may spin round to them
        }
        return false;
    }

    static float wrap(float a) {
        a %= 360f;
        if (a > 180) a -= 360;
        if (a < -180) a += 360;
        return a;
    }

    /** Behind their back, at their feet height, a little to one side so it isn't hidden inside their own body. */
    private Vector3d behind(Player p) {
        Location l = p.getLocation();
        double dist = c().getDouble("distance", 2.2);
        double yaw = Math.toRadians(l.getYaw());
        Vector dir = new Vector(-Math.sin(yaw), 0, Math.cos(yaw)); // where they look, flat
        Vector side = new Vector(dir.getZ(), 0, -dir.getX()).multiply(0.4 * Math.sin(System.currentTimeMillis() / 700.0));
        return new Vector3d(l.getX() - dir.getX() * dist + side.getX(), l.getY() + 0.1, l.getZ() - dir.getZ() * dist + side.getZ());
    }

    private void move(Player p, G gh, boolean force) {
        Vector3d at = behind(p);
        boolean park = c().getBoolean("park", true) && shouldPark(p, gh);
        if (park) {
            // 2.5 blocks down: the head (y + 1.8) stays 0.7 under the ground the player stands on
            at = new Vector3d(at.x, p.getLocation().getY() - 2.5, at.z);
        }
        gh.parked = park;
        if (!force && Math.abs(at.x - gh.x) + Math.abs(at.y - gh.y) + Math.abs(at.z - gh.z) < 0.03) return;
        long now = System.currentTimeMillis();
        gh.trail.addLast(new double[]{now, gh.x, gh.y, gh.z});
        while (gh.trail.size() > 40) gh.trail.pollFirst();
        gh.x = at.x;
        gh.y = at.y;
        gh.z = at.z;
        send(p, new WrapperPlayServerEntityTeleport(gh.eid, at, p.getLocation().getYaw(), 0f, false));
    }

    // ---------------------------------------------------------------- the catch

    @Override
    public void onPacketReceive(PacketReceiveEvent e) {
        boolean attackPkt = e.getPacketType() == PacketType.Play.Client.ATTACK; // 1.6.0: newer protocol's own attack packet
        if ((e.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY && !attackPkt) || e.getUser() == null) return;
        UUID id = e.getUser().getUUID();
        if (id == null) return;
        G gh = active.get(id), lu = lures.get(id);
        if (gh == null && lu == null) return;
        int eid;
        boolean attack;
        if (attackPkt) {
            eid = new com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientAttack(e).getEntityId();
            attack = true;
        } else {
            WrapperPlayClientInteractEntity w = new WrapperPlayClientInteractEntity(e);
            eid = w.getEntityId();
            attack = w.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK;
        }
        if (gh == null || eid != gh.eid) gh = lu;
        if (gh == null || eid != gh.eid) return;
        G hit = gh;
        e.setCancelled(true); // it doesn't exist on the server; don't let it reach the game
        if (!attack) return;
        double gx = hit.x, gy = hit.y, gz = hit.z;
        Bukkit.getScheduler().runTask(g, () -> caught(id, hit, gx, gy, gz));
    }

    private void caught(UUID id, G gh, double gx, double gy, double gz) {
        Player p = Bukkit.getPlayer(id);
        PData d = g.data(id);
        if (p == null || d == null) return;
        Location eye = p.getEyeLocation();
        Vector from = eye.toVector();
        Vector dir0 = eye.getDirection();
        // 1.4.1: judged two ticks later. The game aims with the rotation it sends right AFTER the attack, so the
        // server's rotation now is a tick old; a fighter spinning round (live Dec 16: 57-70 degrees, 0.7-1.0 blocks)
        // swept over the ghost. It only counts "behind" if the ghost's box was off-screen before, at and after the hit.
        Vector[] dirs = {dir0, null, null};
        Bukkit.getScheduler().runTaskLater(g, () -> {
            Player p1 = Bukkit.getPlayer(id);
            if (p1 != null) dirs[1] = p1.getEyeLocation().getDirection();
        }, 1L);
        Bukkit.getScheduler().runTaskLater(g, () -> {
            Player p2 = Bukkit.getPlayer(id);
            if (p2 == null) return;
            dirs[2] = p2.getEyeLocation().getDirection();
            judge(p2, d, gh, gx, gy, gz, from, dirs);
        }, 2L);
    }

    private void judge(Player p, PData d, G gh, double gx, double gy, double gz, Vector eyeV, Vector[] dirs) {
        if (gh.lure) {
            // 1.8.1: the lure stands IN view on purpose, so a fair click can land on it. Lures are judged only by the
            // aim pull (Deep.lureResult), never by hits on them.
            g.alerts.debug(d, "&8hit on the aim lure (not counted; lures only judge aim pull)");
            return;
        }
        Vector to = new Vector(gx - eyeV.getX(), gy + 0.9 - eyeV.getY(), gz - eyeV.getZ());
        double dist = to.length();
        double angle = 180;
        boolean onScreen = false;
        // every spot the ghost stood on lately counts: their screen shows it a ping late (soak test, 80 ms: a fair
        // fighter turned fast and clicked the ghost where it had been a moment before)
        java.util.List<double[]> spots = new java.util.ArrayList<>();
        spots.add(new double[]{0, gx, gy, gz});
        long since = System.currentTimeMillis() - p.getPing() - 250;
        for (double[] t : gh.trail) if (t[0] >= since) spots.add(t);
        for (double[] sp : spots) {
            org.bukkit.util.BoundingBox box = new org.bukkit.util.BoundingBox(sp[1] - 0.3, sp[2], sp[3] - 0.3, sp[1] + 0.3, sp[2] + 1.8, sp[3] + 0.3)
                    .expand(c().getDouble("box-allowance", 0.5));
            Vector t2 = new Vector(sp[1] - eyeV.getX(), sp[2] + 0.9 - eyeV.getY(), sp[3] - eyeV.getZ());
            dist = Math.min(dist, t2.length());
            for (Vector dir : dirs) {
                if (dir == null) continue;
                angle = Math.min(angle, Math.toDegrees(dir.angle(t2.clone().normalize())));
                if (box.contains(eyeV) || box.rayTrace(eyeV, dir, 7.0) != null) onScreen = true;
            }
        }
        // A normal client only hits what's under its crosshair. Off to the side = impossible by hand = counts.
        // Facing it = they (or a rotating aura) turned to it: only a burst counts (auras hit it ~10 times a second).
        boolean behind = !onScreen && angle >= c().getDouble("min-angle", 45) && dist >= c().getDouble("min-distance", 1.5);
        caught++;
        if (behind) {
            gh.hits++;
            g.alerts.flag(d, "ghost", String.format(Locale.ROOT, "hit the invisible watcher behind their back (%d° from where they looked, %.1f blocks; %d this fight)",
                    Math.round(angle), dist, gh.hits), 1.0);
            return;
        }
        // 1.8.1: they were facing it. If a real player stood in that same line, the click was meant for them and the
        // ghost was simply closer; never count that (it was the main way a fair fighter could "hit the ghost").
        if (realNear(p, gx, gy, gz, c().getDouble("facing-clear-degrees", 30))) {
            g.alerts.debug(d, "&8ghost hit while a real player was in that line (not counted)");
            return;
        }
        gh.closeHits++;
        long now = System.currentTimeMillis();
        gh.facing.addLast(now);
        while (!gh.facing.isEmpty() && now - gh.facing.peekFirst() > c().getLong("burst-ms", 2000)) gh.facing.pollFirst();
        int burst = c().getInt("burst-hits", 4);
        if (gh.facing.size() < burst) {
            g.alerts.debug(d, "&8ghost hit while facing it (" + Math.round(angle) + "°), " + gh.facing.size() + "/" + burst + " for a burst");
            return;
        }
        gh.facing.clear();
        g.alerts.flag(d, "ghost", String.format(Locale.ROOT, "hit the invisible watcher %d times in %.1f s after turning to it (%d° last time, %.1f blocks; %d this fight)",
                burst, c().getLong("burst-ms", 2000) / 1000.0, Math.round(angle), dist, gh.closeHits), 1.0);
    }

    String status() {
        return "watching " + active.size() + " now, " + spawned + " ghosts and " + luresSent + " aim lures since restart, " + caught + " caught hits";
    }
}


