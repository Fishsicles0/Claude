package net.evadeclient.cosmetics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.evadeclient.module.misc.Clips;
import net.evadeclient.module.misc.Cosmetics;
import net.evadeclient.util.Combat;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cosmetic particles, all spawned on your own client only: auras and trails on players you can actually see (never on
 * someone behind a wall, sneaking, invisible or a spectator, so a particle never gives anyone away), and your own kill
 * and win effects. Kill effects play only for kills you made (a player you hit in the last 10 s dies), win effects
 * only when a game-end line says you won. Particle Amount scales everything, with a hard cap per tick.
 */
public final class CosmeticFx {
    private static final int MAX_PER_TICK = 40;
    private static final long KILL_WINDOW_MS = 10_000;

    private static final Map<UUID, Long> hitAt = new HashMap<>();
    /** Mobs you damaged (entity id -> when), for Kill Effect On Mobs. */
    private static final Map<Integer, Long> mobHitAt = new HashMap<>();
    private static final Map<UUID, Boolean> wasAlive = new HashMap<>();
    private static final Map<UUID, Float> carry = new HashMap<>();
    private static final Map<UUID, Vec3> lastPos = new HashMap<>();
    private static final Map<UUID, long[]> sight = new HashMap<>();
    private static final List<Effect> effects = new ArrayList<>();
    private static long lastWin;
    private static int budget;
    /** Particles spawned since the last take (tests). */
    private static int spawned;
    /** Kill and win effects started since launch (tests). */
    public static int killEffects, winEffects;
    /** Mob deaths Kill Effect On Mobs answered (tests; counted whether or not a kill effect is worn). */
    public static int mobKills;

    private record Effect(CosmeticItem item, Vec3 at, int[] colors, float size, int length, int[] age, float yaw, long seed) {}
    /** How far each player has walked (blocks), for trail patterns laid out along the path. */
    private static final Map<UUID, Double> walked = new HashMap<>();

    private CosmeticFx() {}

    /** Test hook: lets the next win line play at once (one win effect per 20 s otherwise). */
    public static void resetWinCooldownForTest() { lastWin = 0; }

    public static int takeSpawned() { int s = spawned; spawned = 0; return s; }

    public static void clear() {
        hitAt.clear(); mobHitAt.clear(); wasAlive.clear(); carry.clear(); lastPos.clear(); sight.clear(); effects.clear(); walked.clear();
    }

    // ------------------------------------------------------------------ kills and wins

    public static void onAttack(Entity target) {
        if (target instanceof Player p) hitAt.put(p.getUUID(), System.currentTimeMillis());
        else if (target instanceof net.minecraft.world.entity.LivingEntity) mobHit(target.getId());
    }

    private static void mobHit(int id) {
        mobHitAt.put(id, System.currentTimeMillis());
        if (mobHitAt.size() > 256) mobHitAt.clear();
    }

    public static void onServerPacket(Packet<?> packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !(packet instanceof ClientboundDamageEventPacket d)) return;
        if (d.sourceCauseId() != mc.player.getId()) return;
        Entity e = mc.level.getEntity(d.entityId());
        if (e instanceof Player p && p != mc.player) {
            hitAt.put(p.getUUID(), System.currentTimeMillis());
            // killed in one shot: the death comes in the same tick, before tick() ever saw them alive
            if (!p.isDeadOrDying()) wasAlive.putIfAbsent(p.getUUID(), true);
        }
        else if (e instanceof net.minecraft.world.entity.LivingEntity && e != mc.player) mobHit(e.getId());
    }

    /** A system chat line: a win for you plays your win effect (once per game). */
    public static void onMessage(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || text == null || !CosmeticsEngine.allowed()) return;
        if ("Win".equals(Clips.endOfGame(text, mc.player.getName().getString()))) win();
    }

    /** Plays your win effect around you, if you wear one. */
    public static boolean win() {
        long now = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || now - lastWin < 20_000) return false;
        CosmeticItem item = worn(Slot.WIN_EFFECT);
        if (item == null) return false;
        lastWin = now;
        start(item, mc.player.position());
        winEffects++;
        return true;
    }

    /** Plays your kill effect where {@code victim} fell, if you wear one. */
    public static boolean kill(Vec3 at) {
        CosmeticItem item = worn(Slot.KILL_EFFECT);
        if (item == null) return false;
        start(item, at);
        killEffects++;
        return true;
    }

    private static CosmeticItem worn(Slot slot) {
        Loadout.Worn w = Wardrobe.renderLoadout().get(slot);
        CosmeticItem item = w == null ? null : CosmeticsCatalog.get(w.id());
        if (item == null || item.slot != slot) return null;
        CosmeticAssets.request(item);
        return item.fx() == null ? null : item;
    }

    private static void start(CosmeticItem item, Vec3 at) {
        JsonObject fx = item.fx();
        Minecraft mc = Minecraft.getInstance();
        float yaw = mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null ? mc.gameRenderer.getMainCamera().yRot() : 0f;
        effects.add(new Effect(item, at, colors(fx), num(fx, "size", 1f), lengthOf(str(fx, "type")), new int[1], yaw,
                ThreadLocalRandom.current().nextLong()));
        if (effects.size() > 8) effects.remove(0);
        sound(str(fx, "type"), at);
    }

    /** Kill Effect Sound: a short sound that suits the effect, played only for you, where it happens. */
    private static void sound(String type, Vec3 at) {
        Minecraft mc = Minecraft.getInstance();
        Cosmetics m = net.evadeclient.EvadeClient.modules == null ? null : net.evadeclient.EvadeClient.modules.get(Cosmetics.class);
        if (mc.level == null || m == null || !m.killEffectSound.get()) return;
        net.minecraft.sounds.SoundEvent ev;
        float vol = 0.5f, pitch = 1f;
        switch (type == null ? "" : type) {
            case "lightning" -> { ev = net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER; vol = 0.25f; pitch = 1.5f; }
            case "fireworks" -> ev = net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_TWINKLE;
            case "meteor" -> { ev = net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(); vol = 0.3f; pitch = 1.3f; }
            case "vortex", "spiral", "orbit" -> { ev = net.minecraft.sounds.SoundEvents.ENDER_EYE_DEATH; pitch = 1.2f; }
            case "pillar", "fountain", "rain" -> ev = net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE;
            case "crown", "aurora", "rings" -> { ev = net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP; vol = 0.4f; pitch = 1.4f; }
            default -> { ev = net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME; vol = 0.9f; pitch = 1.2f; }
        }
        mc.level.playLocalSound(at.x, at.y, at.z, ev, net.minecraft.sounds.SoundSource.PLAYERS, vol, pitch, false);
    }

    /** Ticks each kind of kill or win effect plays for. */
    static int lengthOf(String type) {
        return switch (type) {
            case "spiral" -> 40;
            case "ring" -> 14;
            case "pillar", "fountain" -> 24;
            case "vortex", "rain" -> 30;
            case "shape" -> 16;
            case "lightning" -> 12;
            case "fireworks", "aurora" -> 60;
            case "crown", "meteor", "orbit" -> 50;
            case "rings" -> 40;
            default -> 6;
        };
    }

    // ------------------------------------------------------------------ every tick

    public static void tick(Minecraft mc, Cosmetics m) {
        if (mc.level == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        float amount = (float) (m.particles.get() / 100.0);
        budget = Math.round(MAX_PER_TICK * amount);
        // kills: a player you hit recently just died
        if (!hitAt.isEmpty() || !wasAlive.isEmpty()) {
            for (Player p : mc.level.players()) {
                if (p == mc.player) continue;
                boolean alive = p.isAlive() && !p.isDeadOrDying();
                Boolean prev = wasAlive.put(p.getUUID(), alive);
                Long hit = hitAt.get(p.getUUID());
                if (Boolean.TRUE.equals(prev) && !alive && hit != null && now - hit < KILL_WINDOW_MS) {
                    hitAt.remove(p.getUUID());
                    kill(p.position());
                }
            }
            hitAt.values().removeIf(t -> now - t > KILL_WINDOW_MS * 2);
            if (hitAt.isEmpty()) wasAlive.clear();
        }
        // Kill Effect On Mobs: a mob you damaged in the last 10 s is dying (the death the server reported).
        if (!mobHitAt.isEmpty()) {
            Iterator<Map.Entry<Integer, Long>> it = mobHitAt.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                if (now - e.getValue() > KILL_WINDOW_MS) { it.remove(); continue; }
                if (mc.level.getEntity(e.getKey()) instanceof net.minecraft.world.entity.LivingEntity mob && mob.isDeadOrDying()) {
                    it.remove();
                    if (m.killEffectMobs.get()) { mobKills++; kill(mob.position()); }
                }
            }
        }
        tickEffects(mc);
        if (budget <= 0 || (m.hideInCombat.get() && Combat.active())) return;
        double range = m.distance.get();
        for (Player p : mc.level.players()) {
            boolean self = p == mc.player;
            if (self ? !m.showMine.get() : !m.showOthers.get()) continue;
            Loadout l = self ? Wardrobe.renderLoadout() : PlayerCosmetics.get(p.getUUID());
            if (l == null) continue;
            Loadout.Worn aura = l.get(Slot.AURA), trail = l.get(Slot.TRAIL);
            if (aura == null && trail == null) continue;
            if (p.isInvisible() || p.isSpectator() || p.isShiftKeyDown() || p.isDeadOrDying()) continue;
            if (!self && (p.distanceToSqr(mc.player) > range * range || !seen(mc, p, now))) continue;
            Vec3 pos = p.position(), prev = lastPos.put(p.getUUID(), pos);
            if (aura != null) emit(p, CosmeticsCatalog.get(aura.id()), amount, false, pos, prev);
            if (trail != null) emit(p, CosmeticsCatalog.get(trail.id()), amount, true, pos, prev);
        }
        if (lastPos.size() > 256) lastPos.clear();
    }

    /** Line of sight from you to them, checked at most twice a second per player. */
    private static boolean seen(Minecraft mc, Player p, long now) {
        long[] s = sight.computeIfAbsent(p.getUUID(), u -> new long[]{0, 0});
        if (now - s[0] > 500) {
            s[0] = now;
            s[1] = mc.player.hasLineOfSight(p) ? 1 : 0;
        }
        if (sight.size() > 256) sight.clear();
        return s[1] == 1;
    }

    private static void emit(Player p, CosmeticItem item, float amount, boolean trail, Vec3 pos, Vec3 prev) {
        if (item == null) return;
        CosmeticAssets.request(item);
        JsonObject fx = item.fx();
        if (fx == null) return;
        if (trail && (prev == null || prev.distanceToSqr(pos) < 0.0025)) return;   // trails only while moving
        float rate = num(fx, "rate", 4) / 20f * amount;
        UUID key = new UUID(p.getUUID().getMostSignificantBits(), p.getUUID().getLeastSignificantBits() ^ (trail ? 1 : 2));
        float c = carry.getOrDefault(key, 0f) + rate;
        int n = (int) c;
        carry.put(key, c - n);
        if (carry.size() > 512) carry.clear();
        int[] cols = colors(fx);
        float size = num(fx, "size", 1f);
        String particle = str(fx, "particle");
        ThreadLocalRandom r = ThreadLocalRandom.current();
        String pattern = str(fx, "pattern");
        if (!pattern.isEmpty() && pattern(p, fx, pattern, trail, n, cols, size, particle, pos, prev, key, r)) return;
        for (int i = 0; i < n && budget > 0; i++) {
            double x, y, z, vx = 0, vy, vz = 0;
            if (trail) {
                x = pos.x + r.nextGaussian() * 0.15;
                y = pos.y + 0.05 + r.nextDouble() * 0.2;
                z = pos.z + r.nextGaussian() * 0.15;
                vy = 0.01;
            } else {
                double a = r.nextDouble() * Math.PI * 2, rad = 0.35 + r.nextDouble() * 0.25;
                x = pos.x + Math.cos(a) * rad;
                y = pos.y + 0.1 + r.nextDouble() * 1.4;
                z = pos.z + Math.sin(a) * rad;
                vy = 0.02;
            }
            spawn(fx, particle, cols[r.nextInt(cols.length)], size, x, y, z, vx, vy, vz);
        }
    }

    /**
     * Trail and aura patterns (fx "pattern"). Trails are laid out along the path you walked (so they look the same at any
     * frame rate), auras on the clock. False for an unknown pattern (the plain scatter plays instead).
     */
    private static boolean pattern(Player p, JsonObject fx, String pattern, boolean trail, int n, int[] cols, float size,
                                   String particle, Vec3 pos, Vec3 prev, UUID key, ThreadLocalRandom r) {
        double t = (p.tickCount + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 20.0;
        if (trail) {
            if (prev == null) return true;
            double dx = pos.x - prev.x, dz = pos.z - prev.z, step = Math.sqrt(dx * dx + dz * dz);
            if (step < 1e-4 || step > 4) return true;
            double before = walked.getOrDefault(key, 0.0), after = before + step;
            walked.put(key, after);
            if (walked.size() > 256) walked.clear();
            double fx0 = dx / step, fz0 = dz / step, sx = -fz0, sz = fx0;     // forward and to the side
            switch (pattern) {
                case "helix" -> {
                    // two strands twisting round the path at waist height, a turn every 1.6 blocks
                    for (int i = 0; i < Math.max(2, n) && budget > 0; i++) {
                        double f = (i + 1.0) / Math.max(2, n), d = before + step * f, ph = d * Math.PI * 2 / 1.6 + (i % 2) * Math.PI;
                        double bx = prev.x + dx * f - fx0 * 0.35, bz = prev.z + dz * f - fz0 * 0.35;
                        spawn(fx, particle, cols[i % 2 % cols.length], size, bx + sx * Math.cos(ph) * 0.42, pos.y + 0.85 + Math.sin(ph) * 0.42,
                                bz + sz * Math.cos(ph) * 0.42, 0, 0.004, 0);
                    }
                }
                case "ribbon" -> {
                    // one unbroken band at chest height, its colour sliding along it as you go
                    int k = Math.max(2, (int) Math.ceil(step / 0.08));
                    for (int i = 0; i < k && budget > 0; i++) {
                        double f = (i + 1.0) / k, d = before + step * f;
                        int c = cols[(int) Math.floor(d * 1.5) % cols.length];
                        spawn(fx, particle, c, size, prev.x + dx * f - fx0 * 0.4, pos.y + 1.05 + Math.sin(d * 2.2) * 0.12,
                                prev.z + dz * f - fz0 * 0.4, 0, 0, 0);
                    }
                }
                case "footsteps" -> {
                    // a glowing print every 0.62 blocks, left and right in turn, left on the ground behind you
                    for (long s = (long) Math.floor(before / 0.62) + 1; s * 0.62 <= after && budget > 0; s++) {
                        double f = (s * 0.62 - before) / step, side = (s % 2 == 0 ? 0.16 : -0.16);
                        double bx = prev.x + dx * f + sx * side, bz = prev.z + dz * f + sz * side;
                        for (int j = 0; j < 3; j++)
                            spawn(fx, particle, cols[(int) (s % cols.length)], size, bx + fx0 * (j - 1) * 0.07, pos.y + 0.03, bz + fz0 * (j - 1) * 0.07, 0, 0, 0);
                    }
                }
                case "rings" -> {
                    // a ring on the ground every 1.1 blocks that spreads out and fades
                    for (long s = (long) Math.floor(before / 1.1) + 1; s * 1.1 <= after && budget > 0; s++) {
                        double f = (s * 1.1 - before) / step, bx = prev.x + dx * f, bz = prev.z + dz * f;
                        for (int j = 0; j < 12; j++) {
                            double a = j * Math.PI * 2 / 12;
                            spawn(fx, particle, cols[j % cols.length], size, bx + Math.cos(a) * 0.15, pos.y + 0.05, bz + Math.sin(a) * 0.15,
                                    Math.cos(a) * 0.09, 0, Math.sin(a) * 0.09);
                        }
                    }
                }
                case "zigzag" -> {
                    // a crackling bolt along the ground: sharp corners left and right every 0.3 blocks
                    int k = Math.max(2, (int) Math.ceil(step / 0.07));
                    for (int i = 0; i < k && budget > 0; i++) {
                        double f = (i + 1.0) / k, d = before + step * f, z = d / 0.3, tri = 2 * Math.abs(z - Math.floor(z) - 0.5) - 0.5;
                        spawn(fx, particle, cols[r.nextInt(cols.length)], size, prev.x + dx * f + sx * tri * 0.5, pos.y + 0.12,
                                prev.z + dz * f + sz * tri * 0.5, 0, 0.003, 0);
                    }
                }
                case "comet" -> {
                    // a tight, bright head at your heels and a long tail that streams off behind
                    for (int i = 0; i < Math.max(2, n) && budget > 0; i++) {
                        double f = r.nextDouble();
                        spawn(fx, particle, cols[i % cols.length], size * (0.6f + 0.6f * (float) f), prev.x + dx * f + r.nextGaussian() * 0.05,
                                pos.y + 0.25 + r.nextGaussian() * 0.05, prev.z + dz * f + r.nextGaussian() * 0.05, -fx0 * 0.03, 0.01, -fz0 * 0.03);
                    }
                }
                default -> { return false; }
            }
            return true;
        }
        switch (pattern) {
            case "orbit" -> {
                // motes circling you at waist height, three of them, a full turn every 2.4 s
                for (int i = 0; i < 3 && budget > 0 && n > 0; i++) {
                    double a = t * Math.PI * 2 / 2.4 + i * Math.PI * 2 / 3, h = 0.9 + Math.sin(t * 1.7 + i * 2) * 0.25;
                    spawn(fx, particle, cols[i % cols.length], size, pos.x + Math.cos(a) * 0.75, pos.y + h, pos.z + Math.sin(a) * 0.75, 0, 0, 0);
                }
            }
            case "halo" -> {
                // a slowly turning ring of light over your head
                for (int i = 0; i < Math.max(2, n) && budget > 0; i++) {
                    double a = t * 1.4 + r.nextDouble() * Math.PI * 2;
                    spawn(fx, particle, cols[i % cols.length], size, pos.x + Math.cos(a) * 0.42, pos.y + 2.15, pos.z + Math.sin(a) * 0.42, 0, 0.002, 0);
                }
            }
            case "helix" -> {
                // two strands rising round you in a double spiral
                for (int i = 0; i < Math.max(2, n) && budget > 0; i++) {
                    double h = r.nextDouble() * 2.0, a = h * 3.2 - t * 2.4 + (i % 2) * Math.PI;
                    spawn(fx, particle, cols[i % 2 % cols.length], size, pos.x + Math.cos(a) * 0.55, pos.y + h, pos.z + Math.sin(a) * 0.55, 0, 0.012, 0);
                }
            }
            case "ground" -> {
                // a glowing circle round your feet, particles drifting up from its edge
                for (int i = 0; i < n && budget > 0; i++) {
                    double a = r.nextDouble() * Math.PI * 2;
                    spawn(fx, particle, cols[r.nextInt(cols.length)], size, pos.x + Math.cos(a) * 0.7, pos.y + 0.05, pos.z + Math.sin(a) * 0.7, 0, 0.03, 0);
                }
            }
            default -> { return false; }
        }
        return true;
    }

    private static void tickEffects(Minecraft mc) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (Iterator<Effect> it = effects.iterator(); it.hasNext(); ) {
            Effect e = it.next();
            int age = e.age()[0]++;
            if (age >= e.length()) { it.remove(); continue; }
            JsonObject fx = e.item().fx();
            String type = str(fx, "type");
            int count = (int) num(fx, "count", 30);
            // effects you earned get their own allowance (scaled by Particle Amount, never more than the cap)
            int allowance = Math.max(0, Math.round(Math.min(count, MAX_PER_TICK * 2) * (budget / (float) MAX_PER_TICK)));
            if ("spiral".equals(type)) {
                double h = num(fx, "height", 3f);
                int per = Math.max(1, allowance / Math.max(1, e.length() / 2));
                for (int i = 0; i < per; i++) {
                    float t = (age + i / (float) per) / e.length();
                    for (int arm = 0; arm < 2; arm++) {
                        double a = t * Math.PI * 2 * 2.2 + arm * Math.PI, rad = 0.9 * (1 - t * 0.3);
                        spawn(fx, str(fx, "particle"), e.colors()[(age + arm) % e.colors().length], e.size(),
                                e.at().x + Math.cos(a) * rad, e.at().y + t * h, e.at().z + Math.sin(a) * rad, 0, 0.01, 0);
                    }
                }
                if (age == e.length() - 1) burst(e, allowance, e.at().add(0, h, 0), r);
            } else if (!shaped(e, fx, type, age, allowance, r) && age == 0) {
                burst(e, allowance, e.at().add(0, 1.0, 0), r);
            }
        }
    }

    /** One tick of a shaped kill or win effect; false for the plain burst (or an unknown type). */
    private static boolean shaped(Effect e, JsonObject fx, String type, int age, int allowance, ThreadLocalRandom r) {
        Vec3 c = e.at();
        int[] cols = e.colors();
        float size = e.size();
        String part = str(fx, "particle");
        int len = e.length();
        int per = Math.max(1, allowance / Math.max(1, len / 2));
        switch (type) {
            case "ring" -> {
                // two shockwaves race out along the ground
                if (age == 0 || age == 5) {
                    int k = Math.max(12, allowance / 2);
                    for (int i = 0; i < k; i++) {
                        double a = i * Math.PI * 2 / k;
                        spawn(fx, part, cols[i % cols.length], size, c.x + Math.cos(a) * 0.3, c.y + 0.15 + age * 0.04, c.z + Math.sin(a) * 0.3,
                                Math.cos(a) * 0.42, 0.0, Math.sin(a) * 0.42);
                    }
                }
            }
            case "pillar" -> {
                // a column of light shoots up from where they fell, then flares at the top
                for (int i = 0; i < per; i++) {
                    double a = r.nextDouble() * Math.PI * 2, rr = r.nextDouble() * 0.28;
                    spawn(fx, part, cols[r.nextInt(cols.length)], size, c.x + Math.cos(a) * rr, c.y + r.nextDouble() * 0.4, c.z + Math.sin(a) * rr,
                            0, 0.32 + r.nextDouble() * 0.2, 0);
                }
                if (age == len - 1) nova(e, fx, part, allowance, c.add(0, 3.6, 0), 0.22);
            }
            case "nova" -> {
                if (age == 0) nova(e, fx, part, allowance, c.add(0, 1.0, 0), 0.34);
            }
            case "vortex" -> {
                // a whirlpool winds in and up round them, then bursts outwards
                if (age < len - 6) {
                    float t = age / (float) (len - 6);
                    for (int i = 0; i < per; i++) {
                        double a = t * Math.PI * 6 + i * Math.PI * 2 / per, rad = 1.5 * (1 - t) + 0.15;
                        spawn(fx, part, cols[i % cols.length], size, c.x + Math.cos(a) * rad, c.y + 0.2 + t * 1.4, c.z + Math.sin(a) * rad,
                                -Math.sin(a) * 0.12, 0.01, Math.cos(a) * 0.12);
                    }
                } else if (age == len - 6) nova(e, fx, part, allowance, c.add(0, 1.6, 0), 0.3);
            }
            case "rain" -> {
                // a short shower falls on the spot from a little cloud above it
                if (age < len - 8) for (int i = 0; i < per; i++) {
                    double a = r.nextDouble() * Math.PI * 2, rr = Math.sqrt(r.nextDouble()) * 1.1;
                    spawn(fx, part, cols[r.nextInt(cols.length)], size, c.x + Math.cos(a) * rr, c.y + 3.2 + r.nextDouble() * 0.3, c.z + Math.sin(a) * rr,
                            0, -0.28, 0);
                }
            }
            case "shape" -> {
                // a picture drawn in light (heart, star, diamond, crossed swords...) standing where they fell, facing you
                if (age == 0 || age == 7) shapeAt(e, fx, part, str(fx, "shape"), allowance, age == 0 ? 1f : 1.35f);
            }
            case "lightning" -> {
                // a bolt from the sky (struck twice), sparks where it lands
                if (age == 0 || age == 4) bolt(e, fx, part, c, new java.util.Random(e.seed() + age));
                if (age == 0) burst(e, allowance / 2, c.add(0, 0.2, 0), r);
            }
            case "fountain" -> {
                // a fountain that sprays up and falls back around them
                if (age < len - 8) for (int i = 0; i < per; i++)
                    spawn(fx, part, cols[r.nextInt(cols.length)], size, c.x, c.y + 0.3, c.z,
                            r.nextGaussian() * 0.07, 0.42 + r.nextDouble() * 0.16, r.nextGaussian() * 0.07);
            }
            // ---- win effects (played round you)
            case "fireworks" -> {
                // five shells, each a rising streak that bursts into a sphere, in turn round you
                int shot = age / 12, at = age % 12;
                if (shot >= 5) return true;
                java.util.Random sr = new java.util.Random(e.seed() + shot * 31L);
                double ox = (sr.nextDouble() - 0.5) * 5, oz = (sr.nextDouble() - 0.5) * 5, top = 3.2 + sr.nextDouble() * 2.2;
                if (at < 6) {
                    double y = c.y + 0.6 + (top - 0.6) * (at + 1) / 6.0;
                    for (int i = 0; i < 2; i++)
                        spawn(fx, part, cols[(shot) % cols.length], size * 0.6f, c.x + ox, y - i * 0.25, c.z + oz, 0, -0.02, 0);
                } else if (at == 6) {
                    Vec3 b = new Vec3(c.x + ox, c.y + top, c.z + oz);
                    int k = Math.max(16, allowance);
                    int ca = cols[shot % cols.length], cb = cols[(shot + 1) % cols.length];
                    for (int i = 0; i < k; i++) {
                        Vec3 d = fib(i, k);
                        spawn(fx, part, i % 3 == 0 ? cb : ca, size, b.x, b.y, b.z, d.x * 0.28, d.y * 0.28, d.z * 0.28);
                    }
                }
            }
            case "crown" -> {
                // a ring of light turns over your head while sparks rise off it
                int k = 12;
                for (int i = 0; i < k; i++) {
                    double a = age * 0.12 + i * Math.PI * 2 / k, h = 2.25 + ((i % 2 == 0) ? 0.18 : 0);
                    spawn(fx, part, cols[i % cols.length], size, c.x + Math.cos(a) * 0.55, c.y + h, c.z + Math.sin(a) * 0.55, 0, 0.004, 0);
                }
                if (age % 3 == 0) for (int i = 0; i < 3; i++) {
                    double a = r.nextDouble() * Math.PI * 2;
                    spawn(fx, part, cols[r.nextInt(cols.length)], size * 0.7f, c.x + Math.cos(a) * 0.6, c.y + 2.3, c.z + Math.sin(a) * 0.6, 0, 0.08, 0);
                }
            }
            case "aurora" -> {
                // a rippling curtain of light hangs in a ring around you
                for (int i = 0; i < per; i++) {
                    double a = r.nextDouble() * Math.PI * 2, wave = Math.sin(a * 3 + age * 0.18) * 0.5;
                    double h = 2.4 + wave + r.nextDouble() * 1.2;
                    int ci = (int) ((h - 1.9) / 1.8 * cols.length);
                    spawn(fx, part, cols[Math.max(0, Math.min(cols.length - 1, ci))], size, c.x + Math.cos(a) * 2.4, c.y + h, c.z + Math.sin(a) * 2.4,
                            0, -0.015, 0);
                }
            }
            case "rings" -> {
                // rings of light rise from your feet, one after another
                if (age % 8 == 0) {
                    int k = 18;
                    for (int i = 0; i < k; i++) {
                        double a = i * Math.PI * 2 / k;
                        spawn(fx, part, cols[(age / 8) % cols.length], size, c.x + Math.cos(a) * 0.85, c.y + 0.1, c.z + Math.sin(a) * 0.85, 0, 0.16, 0);
                    }
                }
            }
            case "meteor" -> {
                // meteors streak down around you and burst where they land
                if (age % 6 == 0 && age < len - 8) {
                    java.util.Random sr = new java.util.Random(e.seed() + age);
                    double a = sr.nextDouble() * Math.PI * 2, rr = 1.8 + sr.nextDouble() * 1.6;
                    Vec3 land = new Vec3(c.x + Math.cos(a) * rr, c.y + 0.1, c.z + Math.sin(a) * rr);
                    Vec3 from = land.add(-Math.cos(a) * 2.5, 6, -Math.sin(a) * 2.5);
                    for (int i = 0; i < 14; i++) {
                        double f = i / 13.0;
                        Vec3 q = from.lerp(land, f);
                        spawn(fx, part, cols[i < 4 ? 0 : (i % cols.length)], size * (float) (0.5 + f * 0.7), q.x, q.y, q.z, 0, 0, 0);
                    }
                    for (int i = 0; i < 10; i++) {
                        double b = i * Math.PI * 2 / 10;
                        spawn(fx, part, cols[i % cols.length], size * 0.8f, land.x, land.y, land.z, Math.cos(b) * 0.18, 0.12, Math.sin(b) * 0.18);
                    }
                }
            }
            case "orbit" -> {
                // three comets circle you, climbing as they go, and burst at the top
                float t = age / (float) len;
                for (int k = 0; k < 3; k++) {
                    double a = t * Math.PI * 6 + k * Math.PI * 2 / 3, h = 0.2 + t * 2.6;
                    for (int j = 0; j < 2; j++)
                        spawn(fx, part, cols[k % cols.length], size, c.x + Math.cos(a - j * 0.12) * 1.1, c.y + h, c.z + Math.sin(a - j * 0.12) * 1.1, 0, 0, 0);
                }
                if (age == len - 1) nova(e, fx, part, allowance, c.add(0, 2.9, 0), 0.25);
            }
            default -> { return false; }
        }
        return true;
    }

    /** A point on a sphere (unit), the i-th of n spread evenly (Fibonacci). */
    private static Vec3 fib(int i, int n) {
        double y = 1 - 2 * (i + 0.5) / n, rr = Math.sqrt(1 - y * y), a = i * 2.399963229728653;
        return new Vec3(Math.cos(a) * rr, y, Math.sin(a) * rr);
    }

    private static void nova(Effect e, JsonObject fx, String part, int n, Vec3 at, double speed) {
        int k = Math.max(16, n);
        for (int i = 0; i < k; i++) {
            Vec3 d = fib(i, k);
            spawn(fx, part, e.colors()[i % e.colors().length], e.size(), at.x, at.y, at.z, d.x * speed, d.y * speed, d.z * speed);
        }
    }

    /** A jagged bolt from 7 blocks up down to {@code to}. */
    private static void bolt(Effect e, JsonObject fx, String part, Vec3 to, java.util.Random r) {
        Vec3 prev = to.add((r.nextDouble() - 0.5) * 2, 7, (r.nextDouble() - 0.5) * 2);
        int segs = 9;
        for (int s = 1; s <= segs; s++) {
            double f = s / (double) segs, j = s == segs ? 0 : 0.55 * (1 - f * 0.6);
            Vec3 next = new Vec3(to.x + (r.nextDouble() - 0.5) * j, to.y + 7 * (1 - f), to.z + (r.nextDouble() - 0.5) * j);
            for (int i = 0; i < 6; i++) {
                Vec3 q = prev.lerp(next, i / 6.0);
                spawn(fx, part, e.colors()[i == 0 ? 0 : Math.min(1, e.colors().length - 1)], e.size(), q.x, q.y, q.z, 0, 0, 0);
            }
            prev = next;
        }
    }

    /** A picture drawn in light on a vertical plane facing the camera, about a block across, centred 1.3 up. */
    private static void shapeAt(Effect e, JsonObject fx, String part, String shape, int n, float scale) {
        int k = Math.max(24, Math.min(80, n));
        double yaw = Math.toRadians(e.yaw()), rx = Math.cos(yaw), rz = Math.sin(yaw);   // the camera's right
        Vec3 c = e.at().add(0, 1.3, 0);
        for (int i = 0; i < k; i++) {
            double t = i / (double) k, x, y;
            switch (shape) {
                case "star" -> {
                    double edge = (t * 10) % 1, p0 = Math.floor(t * 10);
                    double a0 = p0 * Math.PI / 5 - Math.PI / 2, a1 = (p0 + 1) * Math.PI / 5 - Math.PI / 2;
                    double r0 = p0 % 2 == 0 ? 0.6 : 0.25, r1 = p0 % 2 == 0 ? 0.25 : 0.6;
                    x = Math.cos(a0) * r0 * (1 - edge) + Math.cos(a1) * r1 * edge;
                    y = -(Math.sin(a0) * r0 * (1 - edge) + Math.sin(a1) * r1 * edge);
                }
                case "diamond" -> {
                    double a = t * 4, f = a % 1; int q = (int) a;
                    double[][] v = {{0, 0.6}, {0.42, 0}, {0, -0.6}, {-0.42, 0}};
                    x = v[q][0] + (v[(q + 1) % 4][0] - v[q][0]) * f;
                    y = v[q][1] + (v[(q + 1) % 4][1] - v[q][1]) * f;
                }
                case "swords" -> {
                    // two crossed blades
                    double f = (t * 2) % 1, s = t < 0.5 ? 1 : -1;
                    x = (f - 0.5) * 1.1 * s;
                    y = (f - 0.5) * 1.1;
                    if (Math.abs(f - 0.82) < 0.06) x += 0.12 * s;
                }
                default -> {   // heart
                    double a = t * Math.PI * 2;
                    x = 16 * Math.pow(Math.sin(a), 3) / 17.0 * 0.55;
                    y = (13 * Math.cos(a) - 5 * Math.cos(2 * a) - 2 * Math.cos(3 * a) - Math.cos(4 * a)) / 17.0 * 0.55;
                }
            }
            x *= scale; y *= scale;
            spawn(fx, part, e.colors()[i % e.colors().length], e.size(), c.x + rx * x, c.y + y, c.z + rz * x,
                    rx * x * 0.02, y * 0.02, rz * x * 0.02);
        }
    }

    private static void burst(Effect e, int n, Vec3 at, ThreadLocalRandom r) {
        JsonObject fx = e.item().fx();
        boolean spark = fx.has("spark") && fx.get("spark").getAsBoolean();
        for (int i = 0; i < n; i++) {
            double vx = r.nextGaussian() * 0.18, vy = r.nextDouble() * 0.25, vz = r.nextGaussian() * 0.18;
            spawn(fx, str(fx, "particle"), e.colors()[i % e.colors().length], e.size(), at.x, at.y, at.z, vx, vy, vz);
            if (spark && i % 4 == 0) raw(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, vx * 2, vy * 2, vz * 2);
        }
    }

    private static void spawn(JsonObject fx, String particle, int rgb, float size, double x, double y, double z, double vx, double vy, double vz) {
        if ("soft".equals(particle)) {
            // Evade's soft additive glow: colour over life through the effect's colours (or just this one)
            int[] cols = colors(fx);
            boolean each = fx != null && fx.has("each") && fx.get("each").getAsBoolean();
            int[] grad = cols.length >= 2 && !each ? cols : new int[]{rgb, each ? dim(rgb) : rgb};
            if (SoftParticle.spawn(x, y, z, vx, vy, vz, grad, Math.max(0.1f, Math.min(4f, size)), Math.max(0f, Math.min(3f, num(fx, "sizeEnd", 0.4f))),
                    Math.max(0.2f, Math.min(4f, num(fx, "life", 1.2f))), num(fx, "fade", 0.25f), Math.max(-2f, Math.min(2f, num(fx, "gravity", -0.15f))))) {
                spawned++;
                budget--;
                return;
            }
        }
        ParticleOptions p = switch (particle == null ? "dust" : particle) {
            case "snow" -> ParticleTypes.SNOWFLAKE;
            case "end_rod" -> ParticleTypes.END_ROD;
            case "spark" -> ParticleTypes.ELECTRIC_SPARK;
            case "glow" -> ParticleTypes.GLOW;
            default -> new DustParticleOptions(rgb, Math.max(0.1f, Math.min(2f, size)));
        };
        raw(p, x, y, z, vx, vy, vz);
    }

    private static void raw(ParticleOptions p, double x, double y, double z, double vx, double vy, double vz) {
        var world = Minecraft.getInstance().level;
        if (world == null) return;
        world.addParticle(p, x, y, z, vx, vy, vz);
        spawned++;
        budget--;
    }

    /** The colour a little darker (an "each" particle fades towards it). */
    private static int dim(int rgb) {
        return ((rgb >> 16 & 0xFF) * 3 / 5) << 16 | ((rgb >> 8 & 0xFF) * 3 / 5) << 8 | (rgb & 0xFF) * 3 / 5;
    }

    private static int[] colors(JsonObject fx) {
        JsonArray a = fx != null && fx.has("colors") && fx.get("colors").isJsonArray() ? fx.getAsJsonArray("colors") : null;
        if (a == null || a.isEmpty()) return new int[]{0xFFFFFF};
        int[] out = new int[Math.min(8, a.size())];
        for (int i = 0; i < out.length; i++) {
            JsonElement e = a.get(i);
            int c = Loadout.parseColor(e);
            out[i] = c < 0 ? 0xFFFFFF : c;
        }
        return out;
    }

    private static float num(JsonObject o, String k, float def) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsFloat() : def;
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }
}
