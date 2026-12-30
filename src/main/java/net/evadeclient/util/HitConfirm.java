package net.evadeclient.util;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.evadeclient.module.mods.HitSound;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Hits the server confirmed were yours: it sends a damage event for every hurt entity naming who caused it, and
 * when that is you, it's a confirmed hit (melee, or your arrow, trident or other projectile). Only entities you hurt
 * are ever noted, and never their health. Feeds the crosshair hit marker, Hit Sound, Damage Numbers, Reach Display
 * and Combo Counter.
 *
 * <p>Servers running a version before 1.19.4 (through a version bridge) can't say who caused a hit: every hit arrives
 * as nameless "generic" damage. There, a hit counts as yours when it lands on what you swung at in the last half
 * second. A server that has named a cause once is never guessed about.
 */
public final class HitConfirm {
    private HitConfirm() {}

    /** One confirmed hit: where the entity was, when, whether it was a projectile, and your swing's damage if known. */
    public record Hit(int entityId, Vec3 pos, long at, boolean projectile, float damage, boolean crit, double reach) {
        public Hit(int entityId, Vec3 pos, long at, boolean projectile, float damage, boolean crit) {
            this(entityId, pos, at, projectile, damage, crit, -1);
        }
    }

    /** Your last melee swing at an entity, waiting for the server to confirm it (or not). */
    private record Pending(int entityId, float damage, boolean crit, float oldDamage, boolean oldCrit, Rules rules, double reach, long at) {
        boolean old(boolean nameless) { return rules == Rules.OLD || rules == Rules.OLD_IF_NAMELESS && nameless; }
    }

    /** Which game's damage a swing deals: 1.9 and newer, 1.8, or 1.8 only if the server turns out to be an old one. */
    public enum Rules { NEW, OLD, OLD_IF_NAMELESS }

    private static final long CONFIRM_WINDOW_MS = 1500;
    /** The same for a server that doesn't say who caused a hit: short, so other people's hits are seldom taken for yours. */
    private static final long NAMELESS_WINDOW_MS = 500;
    private static final int KEEP = 32;
    private static final List<Pending> pending = new ArrayList<>();
    private static final List<Hit> hits = new ArrayList<>();
    private static volatile long lastHitMs;
    /** The world {@link #namesCauses} is about, and whether its server has said who caused a hit. */
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static boolean namesCauses;
    /** The damage event looked at last and what it was, so every mod asking about one event gets one answer. */
    private static ClientboundDamageEventPacket seen;
    private static Hit seenHit;

    /**
     * You're about to attack {@code target}: {@code damage} is your swing's damage as the client knows it, and
     * {@code reach} how far away the target's box is (-1 when unknown). The old ones are the same under 1.8's rules.
     */
    public static void swing(Entity target, float damage, boolean crit, float oldDamage, boolean oldCrit, Rules rules, double reach) {
        long now = System.currentTimeMillis();
        pending.removeIf(p -> now - p.at > CONFIRM_WINDOW_MS || p.entityId == target.getId());
        pending.add(new Pending(target.getId(), damage, crit, oldDamage, oldCrit, rules, reach, now));
    }

    /** The hit this damage event confirms as yours, or null when it isn't one (client thread). Asking twice is fine. */
    public static Hit of(ClientboundDamageEventPacket packet) {
        if (packet == seen) return seenHit;
        Hit hit = read(packet);
        seen = packet;
        seenHit = hit;
        if (hit != null) {
            add(hit);
            Combat.hit(); // spears and arrows never go through the usual attack
            HitSound.onHit(hit);
        }
        return hit;
    }

    private static Hit read(ClientboundDamageEventPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;
        if (world.get() != mc.level) {
            world = new WeakReference<>(mc.level);
            namesCauses = false;
        }
        int self = mc.player.getId();
        if (packet.sourceCauseId() >= 0) namesCauses = true;
        boolean nameless = !namesCauses && packet.sourceCauseId() < 0 && packet.sourceType().is(DamageTypes.GENERIC);
        if (packet.entityId() == self || packet.sourceCauseId() != self && !nameless) return null;
        Entity e = mc.level.getEntity(packet.entityId());
        if (e == null) return null;
        boolean projectile = !nameless && packet.sourceDirectId() != self;
        long now = System.currentTimeMillis();
        Pending swing = projectile ? null : take(e.getId(), now, nameless ? NAMELESS_WINDOW_MS : CONFIRM_WINDOW_MS);
        if (nameless && swing == null) return null;
        Vec3 top = e.position().add(0, e.getBbHeight(), 0);
        if (swing == null) return new Hit(e.getId(), top, now, projectile, -1, false, -1);
        boolean old = swing.old(nameless);
        return new Hit(e.getId(), top, now, projectile, old ? swing.oldDamage : swing.damage, old ? swing.oldCrit : swing.crit, swing.reach);
    }

    /** Your waiting swing at {@code entityId} from the last {@code window} ms, taken off the list. */
    private static Pending take(int entityId, long now, long window) {
        for (int i = pending.size() - 1; i >= 0; i--) {
            Pending p = pending.get(i);
            if (p.entityId == entityId && now - p.at <= window) return pending.remove(i);
        }
        return null;
    }

    /** Records a hit (also the test hook). */
    public static void add(Hit hit) {
        hits.add(hit);
        while (hits.size() > KEEP) hits.removeFirst();
        lastHitMs = hit.at();
    }

    /** Hits newer than {@code ms} milliseconds, oldest first. */
    public static List<Hit> recent(long ms) {
        long now = System.currentTimeMillis();
        hits.removeIf(h -> now - h.at() > 10_000);
        List<Hit> out = new ArrayList<>();
        for (Hit h : hits) if (now - h.at() <= ms) out.add(h);
        return out;
    }

    /** Milliseconds since your last confirmed hit (Long.MAX_VALUE if none). */
    public static long sinceLastHit() {
        long l = lastHitMs;
        return l == 0 ? Long.MAX_VALUE : System.currentTimeMillis() - l;
    }

    /** Whether your last confirmed hit was a critical one (by your own swing). */
    public static boolean lastWasCrit() { return !hits.isEmpty() && hits.getLast().crit(); }

    /** Forget everything (tests, leaving a world). */
    public static void clear() {
        pending.clear();
        hits.clear();
        lastHitMs = 0;
        namesCauses = false;
        seen = null;
        seenHit = null;
    }
}
