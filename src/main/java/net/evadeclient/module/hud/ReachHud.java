package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.HitConfirm;
import net.evadeclient.util.Theme;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Distance of your last hit, measured eye-to-hitbox like the server does. Dims once the hit is a few seconds old, and
 * can hide, average your last hits or show your longest one. Purely a readout of hits you already made.
 */
public class ReachHud extends TextHudModule {
    /** How many hits Average keeps. */
    private static final int AVERAGE_OF = 5;

    private final NumberSetting decimals = add(new NumberSetting("Decimals", 2, 0, 3, 1)
            .describe("How many decimal places the distance shows."));
    private final ModeSetting suffix = add(new ModeSetting("Suffix", "blocks", "blocks", "b", "m", "None")
            .describe("What follows the number."));
    private final ModeSetting label = add(new ModeSetting("Label", "None", "None", "Reach:", "Range:")
            .describe("A label before the distance (works with Label/Value Colors)."));
    private final ModeSetting show = add(new ModeSetting("Show", "Last Hit", "Last Hit", "Average", "Last + Best")
            .describe("Your last hit, the average of your last five, or your last hit with the longest one this fight."));
    private final ModeSetting count = add(new ModeSetting("Count", "Every Swing", "Every Swing", "Registered Hits")
            .describe("Every Swing measures each attack you make. Registered Hits leaves out the ones the server didn’t accept."));
    private final BooleanSetting playersOnly = add(new BooleanSetting("Players Only", false)
            .describe("Only measure hits on other players, not mobs."));
    private final NumberSetting fadeAfter = add(new NumberSetting("Dim After (s)", 3, 1, 30, 1)
            .describe("The number dims once your last hit is this old."));
    private final BooleanSetting hideIdle = add(new BooleanSetting("Hide When Idle", false)
            .describe("Hide the widget once your last hit is older than Hide After."));
    private final NumberSetting hideAfter = add(new NumberSetting("Hide After (s)", 10, 2, 120, 1)
            .describe("With Hide When Idle: how long after your last hit the widget disappears. Also ends a fight for Best."));

    private final double[] recent = new double[AVERAGE_OF];
    private int recentCount, recentNext;
    private double last = -1, best = -1;
    private long when;

    public ReachHud() { super("Reach Display", "Distance of your last hit, the average of your last ones or your best.", 4, 152); }

    /** Distance from your eyes to the nearest point of {@code target}'s box, as the server measures it; -1 if unknown. */
    public static double distanceTo(Entity target) {
        if (mc.player == null || target == null) return -1;
        Vec3 eye = mc.player.getEyePosition();
        var box = target.getBoundingBox();
        double x = Math.max(box.minX, Math.min(eye.x, box.maxX));
        double y = Math.max(box.minY, Math.min(eye.y, box.maxY));
        double z = Math.max(box.minZ, Math.min(eye.z, box.maxZ));
        double d = Math.sqrt(eye.distanceToSqr(x, y, z));
        return Double.isFinite(d) ? d : -1;
    }

    @Override
    public void onAttack(Entity target) {
        if (count.is("Every Swing") && counts(target)) measured(distanceTo(target));
    }

    /** Count: Registered Hits. The distance is the one from when you swung, not from when the answer came back. */
    @Override
    public void onServerPacket(Packet<?> packet) {
        if (!(packet instanceof ClientboundDamageEventPacket p) || !isEnabled() || !count.is("Registered Hits") || mc.level == null) return;
        HitConfirm.Hit hit = HitConfirm.of(p);
        if (hit != null && counts(mc.level.getEntity(hit.entityId()))) measured(hit.reach());
    }

    private boolean counts(Entity target) {
        return target != null && (!playersOnly.get() || target instanceof Player);
    }

    private void measured(double d) {
        if (d < 0) return;
        long now = System.currentTimeMillis();
        // A new fight (after Hide After of no hits) starts a fresh best and average.
        if (last >= 0 && now - when > hideAfter.get() * 1000) { best = -1; recentCount = 0; }
        last = d;
        best = Math.max(best, d);
        recent[recentNext] = d;
        recentNext = (recentNext + 1) % AVERAGE_OF;
        recentCount = Math.min(AVERAGE_OF, recentCount + 1);
        when = now;
    }

    private long age() { return System.currentTimeMillis() - when; }

    private boolean stale() { return last < 0 || age() > fadeAfter.get() * 1000; }

    private String fmt(double v) {
        String unit = switch (suffix.get()) {
            case "None" -> "";
            case "b" -> "b";
            case "m" -> " m";
            default -> " blocks";
        };
        String n = v < 0 ? "—" : String.format(Locale.ROOT, "%." + decimals.getInt() + "f", v);
        return n + unit;
    }

    private String prefix() { return label.is("None") ? "" : label.get() + " "; }

    @Override
    protected List<String> lines(boolean preview) {
        if (last < 0 && !preview) {
            if (hideIdle.get()) return new ArrayList<>();
            return new ArrayList<>(List.of(prefix() + fmt(-1)));
        }
        if (!preview && hideIdle.get() && age() > hideAfter.get() * 1000) return new ArrayList<>();
        double shownLast = last < 0 ? 3.0 : last, shownBest = best < 0 ? 3.42 : best;
        String text = switch (show.get()) {
            case "Average" -> prefix() + fmt(last < 0 ? 2.87 : average());
            case "Last + Best" -> prefix() + fmt(shownLast) + "  (best " + fmt(shownBest) + ")";
            default -> prefix() + fmt(shownLast);
        };
        return new ArrayList<>(List.of(text));
    }

    private double average() {
        if (recentCount == 0) return last;
        double sum = 0;
        for (int i = 0; i < recentCount; i++) sum += recent[i];
        return sum / recentCount;
    }

    @Override
    protected int lineColor(int index, int base) {
        return stale() ? Theme.alpha(base, 0.5f) : base;
    }

    /** Test hook: forget every hit. */
    public void resetForTest() { last = -1; best = -1; recentCount = 0; recentNext = 0; }
}
