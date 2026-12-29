package com.evaderaid.guard;

import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.InteractionHand;
import com.github.retrooper.packetevents.wrapper.play.client.*;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerExplosion;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.RespawnAnchor;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3.1.0: actions that need a hand the player can't have had free, from going through every open anti-cheat again.
 * <ul>
 *  <li><b>screenact</b>   hits, digs, places or drops while a chest is open on their screen (the game lets go of the mouse)</li>
 *  <li><b>anchoraura</b>  places, charges and sets off respawn anchors with no time in between</li>
 *  <li><b>surround</b>    walls themselves in on all four sides within three ticks</li>
 *  <li><b>faststab</b>    stabs with a spear before the game would let them</li>
 *  <li><b>badpackets</b>  the same position over and over (freecam); <b>spoof</b> skin flicker while walking; <b>clientspoof</b> a second brand</li>
 *  <li><b>kbverify</b>    explosions and wind charges that never push them</li>
 * </ul>
 * Ideas: CultAC and LightningGrim (acting in containers), Grim (spears, explosions), the public check lists of FLARE and
 * TruthfulAC (anchors). The code is our own.
 */
final class Acts implements Listener {
    private final EvadeGuard g;
    private final Map<UUID, A> all = new ConcurrentHashMap<>();

    static final class A {
        volatile long openNs;                    // when we sent the container that should be open now (0 = none)
        long tick, stabTick = -1000;             // client ticks
        final ArrayDeque<long[]> clicks = new ArrayDeque<>(); // block clicks on their way to the main thread: position, hand, tick
        // main thread
        long clickTick = -1000;
        long anchorPos, anchorTick = -1000;
        final ArrayDeque<Boolean> anchorSteps = new ArrayDeque<>();
        final long[] side = {-1000, -1000, -1000, -1000};
        long sideFeet;
        // position and settings (network thread)
        double x, y, z;
        boolean has;
        long posTick;
        int ignorePos, same;
        long sameFrom;
        String brand;
        int skin = -1;
        // explosions: when sent, upward push
        final ArrayDeque<double[]> blasts = new ArrayDeque<>();
        double dy, prevDy, base, best, push;
        int watch;
        long quietUntil;
        final ArrayDeque<Boolean> ignored = new ArrayDeque<>();
        final Map<Integer, Long> hitPk = new ConcurrentHashMap<>(); // entity -> when their client last hit it
        final Map<Long, Long> digPk = new ConcurrentHashMap<>();     // block -> when their client last dug it
        boolean placeClick, placeOwn;                                 // main thread
        final Map<String, ArrayDeque<Long>> viol = new ConcurrentHashMap<>();
    }

    Acts(EvadeGuard g) {
        this.g = g;
    }

    A a(UUID id) {
        return all.computeIfAbsent(id, k -> new A());
    }

    /** 3.1.0: a packet still on its way when somebody leaves makes their entry again; those are cleared now and then. */
    void prune(java.util.function.Predicate<UUID> gone) {
        all.keySet().removeIf(gone);
    }

    void quit(UUID id) {
        all.remove(id);
    }

    // Vein miners, tree fellers, builder's wands and area-damage items make extra events in the player's name. The player's
    // own client never asked for those, so no check may count them against the player.

    /** False when a plugin, not the player's own click, made this hit. */
    boolean ownHit(UUID id, int entity) {
        A a = all.get(id);
        Long t = a == null ? null : a.hitPk.get(entity);
        return t != null && System.currentTimeMillis() - t < 3000;
    }

    /** False when a plugin broke this block in the player's name. */
    boolean ownBreak(UUID id, Block b) {
        A a = all.get(id);
        Long t = a == null ? null : a.digPk.get(b.getBlockKey());
        return t != null && System.currentTimeMillis() - t < 10_000;
    }

    /** False when a plugin placed this block in the player's name: every real one follows its own click. */
    boolean ownPlace(UUID id) {
        A a = all.get(id);
        return a != null && a.placeOwn;
    }

    private static <K> void note(Map<K, Long> m, K k) {
        if (m.size() > 2000) m.clear();
        m.put(k, System.currentTimeMillis());
    }

    private void strike(PData d, A a, String check, String key, int need, long windowMs, String text) {
        if (!g.packetCheck(d, check)) return;
        long now = System.currentTimeMillis();
        ArrayDeque<Long> q = a.viol.computeIfAbsent(check + key, k -> new ArrayDeque<>());
        synchronized (q) {
            q.addLast(now);
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();
            if (q.size() < need) return;
            q.clear();
        }
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p != null && !g.skip(p, d, check)) g.alerts.flag(d, check, text, Math.max(1, g.ci("checks." + check + ".alert-vl", 1)));
        });
    }

    // ================================================================ network thread

    void send(PacketSendEvent e) {
        var t = e.getPacketType();
        boolean open = t == PacketType.Play.Server.OPEN_WINDOW;
        boolean gone = t == PacketType.Play.Server.CLOSE_WINDOW || t == PacketType.Play.Server.RESPAWN || t == PacketType.Play.Server.JOIN_GAME
                || t == PacketType.Play.Server.OPEN_BOOK || t == PacketType.Play.Server.OPEN_SIGN_EDITOR || t == PacketType.Play.Server.DEATH_COMBAT_EVENT
                || t == PacketType.Play.Server.RESOURCE_PACK_SEND || t == PacketType.Play.Server.SHOW_DIALOG || t == PacketType.Play.Server.CLEAR_DIALOG;
        boolean boom = t == PacketType.Play.Server.EXPLOSION;
        boolean put = t == PacketType.Play.Server.PLAYER_POSITION_AND_LOOK || t == PacketType.Play.Server.ENTITY_VELOCITY && self(e);
        if (!open && !gone && !boom && !put) return;
        UUID id = e.getUser() == null ? null : e.getUser().getUUID();
        if (id == null) return;
        A a = a(id);
        if (open) {
            a.openNs = System.nanoTime();
            if (g.sight != null) g.sight.ask(id);
        } else if (gone) {
            a.openNs = 0;
        }
        if (put || gone && t != PacketType.Play.Server.CLOSE_WINDOW) a.quietUntil = System.currentTimeMillis() + 1500;
        if (boom) {
            var k = new WrapperPlayServerExplosion(e).getKnockback();
            if (k == null || k.getX() == 0 && k.getY() == 0 && k.getZ() == 0) return;
            // explosions and wind charges come without a velocity event, so the older movement checks never knew why somebody rose
            PData d = g.dataAsync(id);
            if (d != null) {
                d.velocityAt = System.currentTimeMillis();
                d.velocityH = Math.max(Math.hypot(k.getX(), k.getZ()), Math.abs(k.getY()));
            }
            synchronized (a.blasts) {
                a.blasts.addLast(new double[]{System.nanoTime(), k.getY()});
                while (a.blasts.size() > 20) a.blasts.pollFirst();
            }
            if (g.sight != null) g.sight.ask(id);
        }
    }

    private static boolean self(PacketSendEvent e) {
        return new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityVelocity(e).getEntityId() == e.getUser().getEntityId();
    }

    void receive(PacketReceiveEvent e, PData d) {
        A a = a(d.id);
        PacketTypeCommon t = e.getPacketType();
        if (t == PacketType.Play.Client.ATTACK) note(a.hitPk, new WrapperPlayClientAttack(e).getEntityId());
        else if (t == PacketType.Play.Client.INTERACT_ENTITY) note(a.hitPk, new WrapperPlayClientInteractEntity(e).getEntityId());
        else if (t == PacketType.Play.Client.PLAYER_DIGGING) {
            var b = new WrapperPlayClientPlayerDigging(e).getBlockPosition();
            if (b != null) note(a.digPk, Block.getBlockKey(b.getX(), b.getY(), b.getZ()));
        }
        if (d.bedrock) return;
        if (WrapperPlayClientPlayerFlying.isFlying(t)) {
            position(d, a, new WrapperPlayClientPlayerFlying(e));
        } else if (t == PacketType.Play.Client.CLIENT_TICK_END) {
            a.tick++;
            blast(d, a);
            a.dy = 0;
        } else if (t == PacketType.Play.Client.TELEPORT_CONFIRM) {
            a.ignorePos = 2;
            a.quietUntil = System.currentTimeMillis() + 1500;
        } else if (t == PacketType.Play.Client.CLOSE_WINDOW) {
            a.openNs = 0;
        } else if (t == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            var w = new WrapperPlayClientPlayerBlockPlacement(e);
            var b = w.getBlockPosition();
            synchronized (a.clicks) {
                a.clicks.addLast(new long[]{Block.getBlockKey(b.getX(), b.getY(), b.getZ()), w.getHand() == InteractionHand.OFF_HAND ? 1 : 0, a.tick});
                while (a.clicks.size() > 64) a.clicks.pollFirst();
            }
            screen(e, d, a, "clicked a block");
        } else if (t == PacketType.Play.Client.ATTACK) {
            screen(e, d, a, "hit something");
        } else if (t == PacketType.Play.Client.INTERACT_ENTITY) {
            screen(e, d, a, new WrapperPlayClientInteractEntity(e).getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK ? "hit something" : "clicked an entity");
        } else if (t == PacketType.Play.Client.USE_ITEM) {
            screen(e, d, a, "used an item");
        } else if (t == PacketType.Play.Client.PLAYER_DIGGING) {
            DiggingAction k = new WrapperPlayClientPlayerDigging(e).getAction();
            if (k == DiggingAction.STAB) stab(d, a);
            String what = switch (k) {
                case START_DIGGING -> "started breaking a block";
                case DROP_ITEM, DROP_ITEM_STACK -> "dropped the held item";
                case SWAP_ITEM_WITH_OFFHAND -> "swapped hands";
                case STAB -> "stabbed with a spear";
                default -> null;
            };
            if (what != null) screen(e, d, a, what);
        } else if (t == PacketType.Play.Client.CLIENT_SETTINGS) {
            int skin = new WrapperPlayClientSettings(e).getVisibleSkinSectionMask();
            int keys = g.rules == null ? 0 : g.rules.s(d.id).lastInput;
            if (a.skin >= 0 && skin != a.skin && keys > 0 && (keys & 15) != 0)
                strike(d, a, "spoof", "skin", 5, 20_000, "changed skin layers 5 times in 20 s with movement keys held (skin blinker; the options screen lets go of every key)");
            a.skin = skin;
        } else if (t == PacketType.Play.Client.PLUGIN_MESSAGE) {
            var w = new WrapperPlayClientPluginMessage(e);
            String ch = w.getChannelName();
            if (!"minecraft:brand".equals(ch) && !"MC|Brand".equals(ch)) return;
            byte[] raw = w.getData();
            int skip = raw != null && raw.length > 0 && raw[0] == raw.length - 1 ? 1 : 0; // the length in front of the text
            String b = raw == null ? "" : new String(raw, skip, Math.min(raw.length - skip, 200), java.nio.charset.StandardCharsets.UTF_8);
            if (a.brand == null) { // since 1.20.2 the first one comes before they are in the world, so the server has it
                Player p = Bukkit.getPlayer(d.id);
                a.brand = p == null ? null : p.getClientBrandName();
            }
            if (a.brand != null && !a.brand.equals(b))
                strike(d, a, "clientspoof", "brand", 1, 60_000, "told the server a different client name in the middle of playing (the game says it once)");
            a.brand = b;
        }
    }

    /** They answered a ping we sent after the container, so it was on their screen, and nothing has closed it since. */
    private void screen(PacketReceiveEvent e, PData d, A a, String what) {
        long at = a.openNs;
        if (at == 0 || !d.nativeClient || d.creativeOrSpectator || g.sight == null || g.sight.clockNs(d.id) < at) return;
        strike(d, a, "screenact", "", g.ci("checks.screenact.buffer", 3), 60_000, what + " while a container was open on their screen, 3 times in a minute (the game can't: the mouse belongs to the screen)");
        if (g.cb("checks.screenact.cancel", false)) e.setCancelled(true);
    }

    /** The client itself refuses a stab until the spear is charged; the server lets one through up to 5 ticks early. */
    private void stab(PData d, A a) {
        long gap = a.tick - a.stabTick;
        a.stabTick = a.tick;
        if (!d.nativeClient || d.attackSpeed <= 0 || d.attackSpeed >= 20) return;
        double need = 20.0 / d.attackSpeed;
        if (gap < need - 2) strike(d, a, "faststab", "", g.ci("checks.faststab.buffer", 3), 30_000,
                String.format(java.util.Locale.ROOT, "stabbed %d ticks after the last stab, the game waits %.0f (3 times in 30 s)", gap, Math.ceil(need)));
    }

    /** The game leaves the position out unless it changed by 0.0002 or 20 ticks went by. */
    private void position(PData d, A a, WrapperPlayClientPlayerFlying f) {
        if (!f.hasPositionChanged()) return;
        var l = f.getLocation();
        double dx = l.getX() - a.x, dy = l.getY() - a.y, dz = l.getZ() - a.z;
        boolean had = a.has;
        long since = a.tick - a.posTick;
        a.x = l.getX();
        a.y = l.getY();
        a.z = l.getZ();
        a.has = true;
        a.posTick = a.tick;
        if (a.ignorePos > 0) {
            a.ignorePos--;
            a.same = 0;
            return;
        }
        if (!had) return;
        a.dy = dy;
        if (!d.nativeClient || a.tick < 100 || since >= 19 || dx * dx + dy * dy + dz * dz > 3.9e-8 || System.currentTimeMillis() < a.quietUntil) return;
        if (a.tick - a.sameFrom > 20) {
            a.sameFrom = a.tick;
            a.same = 0;
        }
        if (++a.same >= g.ci("checks.badpackets.repeat-buffer", 5)) {
            a.same = 0;
            strike(d, a, "badpackets", "pos", 2, 30_000, "keeps sending the very same position (the game stays quiet when nobody moves; freecam and packet cheats don't)");
        }
    }

    /** End of a client tick: did the upward push of an explosion they have seen show up in how they move? */
    private void blast(PData d, A a) {
        if (a.watch > 0) {
            a.best = Math.max(a.best, a.dy - a.base);
            if (--a.watch == 0) blasted(d, a);
            return;
        }
        double up = 0;
        boolean any = false;
        long seen = g.sight == null ? 0 : g.sight.clockNs(d.id);
        synchronized (a.blasts) {
            while (!a.blasts.isEmpty() && a.blasts.peekFirst()[0] <= seen) {
                up += a.blasts.pollFirst()[1];
                any = true;
            }
        }
        // the push may already be in this very tick, so the tick before it is the one to compare with
        if (any && up > 0.35 && d.nativeClient && System.currentTimeMillis() > a.quietUntil) {
            a.push = up;
            a.base = a.prevDy;
            a.best = a.dy - a.base;
            a.watch = 3;
        }
        a.prevDy = a.dy;
    }

    private void blasted(PData d, A a) {
        a.prevDy = a.dy;
        if (System.currentTimeMillis() < a.quietUntil) return;
        double push = a.push, best = a.best;
        Bukkit.getScheduler().runTask(g, () -> {
            Player p = Bukkit.getPlayer(d.id);
            if (p == null || g.skip(p, d, "kbverify") || p.isInsideVehicle() || p.isFlying() || p.isGliding() || p.isInWater() || p.isInLava() || p.isDead()
                    || p.isClimbing() || g.lagging()) return;
            var box = p.getBoundingBox().expand(0.3, 0, 0.3);
            box.resize(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY() + push + 0.3, box.getMaxZ());
            for (int x = (int) Math.floor(box.getMinX()); x <= box.getMaxX(); x++)
                for (int y = (int) Math.floor(box.getMinY()); y <= box.getMaxY(); y++)
                    for (int z = (int) Math.floor(box.getMinZ()); z <= box.getMaxZ(); z++) {
                        Block b = p.getWorld().getBlockAt(x, y, z);
                        if (y > p.getY() + 1 && !b.isPassable() || b.getType() == Material.COBWEB || b.getType() == Material.POWDER_SNOW || b.getType() == Material.HONEY_BLOCK) return;
                    }
            if (g.cb("checks.kbverify.blast-debug", false)) g.getLogger().info(String.format(java.util.Locale.ROOT, "[blast] %s push %.2f moved %.2f", d.name, push, best));
            a.ignored.addLast(best < push * 0.3);
            while (a.ignored.size() > 4) a.ignored.pollFirst();
            int n = 0;
            for (boolean i : a.ignored) if (i) n++;
            if (n < 3) return;
            a.ignored.clear();
            g.alerts.flag(d, "kbverify", "took no knockback from 3 explosions or wind charges their game had received", Math.max(1, g.ci("checks.kbverify.alert-vl", 1)));
        });
    }

    // ================================================================ main thread

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent e) {
        a(e.getPlayer().getUniqueId()).placeClick = e.getAction().isRightClick();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (d == null || d.bedrock) return;
        A a = a(d.id);
        Block b = e.getClickedBlock();
        long key = b.getBlockKey();
        int hand = e.getHand() == EquipmentSlot.OFF_HAND ? 1 : 0;
        long tick = -1;
        synchronized (a.clicks) {
            while (!a.clicks.isEmpty()) {
                long[] c = a.clicks.pollFirst();
                if (c[0] == key && c[1] == hand) {
                    tick = c[2];
                    break;
                }
            }
        }
        if (tick < 0) return;
        a.clickTick = tick;
        if (b.getType() != Material.RESPAWN_ANCHOR || e.useInteractedBlock() == Event.Result.DENY || !(b.getBlockData() instanceof RespawnAnchor r)) return;
        boolean glow = e.getItem() != null && e.getItem().getType() == Material.GLOWSTONE;
        if (glow && r.getCharges() < r.getMaximumCharges()) {
            if (r.getCharges() == 0) step(p, d, a, key, tick);
        } else if (r.getCharges() > 0 && hand == 0 && !p.getWorld().isRespawnAnchorWorks()) step(p, d, a, key, tick);
    }

    /** Placed, charged, set off: how many of their own ticks between one step and the next on the same anchor. */
    private void step(Player p, PData d, A a, long key, long tick) {
        boolean chain = a.anchorPos == key && tick - a.anchorTick < 200;
        long took = tick - a.anchorTick;
        a.anchorPos = key;
        a.anchorTick = tick;
        if (!chain || !d.nativeClient || p.getGameMode() == GameMode.CREATIVE) return;
        if (g.cb("checks.anchoraura.debug", false)) g.getLogger().info("[anchor] " + d.name + " " + took);
        a.anchorSteps.addLast(took <= 1);
        int window = g.ci("checks.anchoraura.window", 8), need = g.ci("checks.anchoraura.quick", 6);
        while (a.anchorSteps.size() > window) a.anchorSteps.pollFirst();
        int quick = 0;
        for (boolean q : a.anchorSteps) if (q) quick++;
        if (quick < need) return;
        a.anchorSteps.clear();
        strike(d, a, "anchoraura", "", 1, 60_000, "placed, charged and set off respawn anchors with a tick or less between the steps, " + quick + " times (people need at least 3)");
    }

    /** First of all our place handlers. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlaceFirst(BlockPlaceEvent e) {
        A a = a(e.getPlayer().getUniqueId());
        a.placeOwn = a.placeClick;
        a.placeClick = false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        PData d = g.data(p);
        if (!ownPlace(p.getUniqueId()) || d == null || d.bedrock || !d.nativeClient || p.getGameMode() == GameMode.CREATIVE) return;
        A a = a(d.id);
        long tick = a.clickTick;
        if (tick < 0) return;
        Block b = e.getBlockPlaced();
        if (b.getType() == Material.RESPAWN_ANCHOR) {
            a.anchorPos = b.getBlockKey();
            a.anchorTick = tick;
        }
        Block feet = p.getLocation().add(0, 0.2, 0).getBlock();
        int dx = b.getX() - feet.getX(), dz = b.getZ() - feet.getZ();
        if (b.getY() != feet.getY() || Math.abs(dx) + Math.abs(dz) != 1) return;
        long f = feet.getBlockKey();
        if (f != a.sideFeet) {
            a.sideFeet = f;
            java.util.Arrays.fill(a.side, -1000);
        }
        a.side[dx > 0 ? 0 : dx < 0 ? 1 : dz > 0 ? 2 : 3] = tick;
        for (long s : a.side) if (tick - s > 3) return;
        java.util.Arrays.fill(a.side, -1000);
        strike(d, a, "surround", "", g.ci("checks.surround.buffer", 2), 60_000, "put blocks on all four sides of themselves within 3 ticks, twice in a minute (auto surround; holding the key places one every 4 ticks)");
    }
}
