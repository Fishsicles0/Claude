package net.evadeclient.module.hud;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.util.Theme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mount HUD: a horse's (or any mount's) health, top speed and jump height while you ride it, look at it or open its
 * inventory, plus two vanilla HUD fixes for riding: your hunger bar stays (the mount's hearts move up a row) and the
 * XP bar stays until you charge a jump.
 *
 * <p>Everything comes from the attributes the server already sends every client for the mounts you can see: maximum
 * health, movement speed, jump strength and gravity. Speed is the usual blocks-per-second figure for a mount on flat
 * ground (attribute x 42.16); jump height is worked out by stepping vanilla's jump physics tick by tick from a full
 * charge, so it matches the highest block the mount can clear.
 */
public class MountHud extends TextHudModule {
    /** Blocks per second for a mount's movement-speed attribute (flat ground, full speed). */
    public static final double SPEED_TO_BPS = 42.16;

    public final BooleanSetting showHealth = add(new BooleanSetting("Show Health", true).describe("The mount's health and maximum."));
    public final BooleanSetting showSpeed = add(new BooleanSetting("Show Speed", true).describe("Its top speed on flat ground."));
    public final BooleanSetting showJump = add(new BooleanSetting("Show Jump", true).describe("How high it jumps from a full charge (horses, donkeys, mules)."));
    public final ModeSetting unit = add(new ModeSetting("Speed Unit", "b/s", "b/s", "km/h")
            .describe("Blocks (metres) per second or kilometres per hour."));
    public final BooleanSetting lookedAt = add(new BooleanSetting("Show Looked-At Mount", true)
            .describe("Also show the stats of a horse you're looking at, handy for picking the best one to tame or breed."));
    public final BooleanSetting inInventory = add(new BooleanSetting("Stats In Mount Inventory", true)
            .describe("A stats card next to a horse's, donkey's or llama's inventory."));
    public final BooleanSetting keepHunger = add(new BooleanSetting("Keep Hunger Bar", true)
            .describe("Riding no longer hides your hunger: the mount's hearts sit one row higher."));
    public final BooleanSetting keepXp = add(new BooleanSetting("Keep XP Bar", true)
            .describe("Riding no longer hides your XP bar: the jump bar shows only while you charge a jump."));

    public MountHud() {
        super("Mount HUD", "A mount's health, speed and jump height, and keeps your hunger and XP bars while riding.", 4, 120);
        setEnabled(true);
    }

    public static MountHud active() {
        if (EvadeClient.modules == null) return null;
        MountHud m = EvadeClient.modules.get(MountHud.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** The mount the HUD shows: the one you ride, else (if allowed) a mount under the crosshair. */
    LivingEntity subject() {
        if (mc.player == null) return null;
        if (mc.player.getVehicle() instanceof LivingEntity v) return v;
        if (lookedAt.get() && mc.crosshairPickEntity instanceof LivingEntity e && isJumpingMount(e)) return e;
        return null;
    }

    /** Horses, donkeys, mules, camels, skeleton and zombie horses (every living thing has a jump strength, players included). */
    public static boolean isJumpingMount(LivingEntity e) {
        return e instanceof net.minecraft.world.entity.animal.equine.AbstractHorse && attr(e, Attributes.JUMP_STRENGTH) != null;
    }

    private static AttributeInstance attr(LivingEntity e, Holder<Attribute> a) {
        try {
            return e.getAttributes().hasAttribute(a) ? e.getAttribute(a) : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Top speed in blocks per second, or -1 when the mount has no speed attribute. */
    public static double speedBps(LivingEntity e) {
        AttributeInstance s = attr(e, Attributes.MOVEMENT_SPEED);
        return s == null ? -1 : s.getValue() * SPEED_TO_BPS;
    }

    /**
     * Highest point of a full-charge jump in blocks, or -1 for a mount that can't jump. Steps the jump as vanilla moves
     * an entity: rise by the velocity, then take gravity off and keep 98%.
     */
    public static double jumpHeight(LivingEntity e) {
        AttributeInstance j = attr(e, Attributes.JUMP_STRENGTH);
        if (j == null) return -1;
        AttributeInstance g = attr(e, Attributes.GRAVITY);
        return jumpHeight(j.getValue(), g == null ? 0.08 : g.getValue());
    }

    public static double jumpHeight(double power, double gravity) {
        double y = 0, vy = power, top = 0;
        for (int i = 0; i < 200 && vy > 0; i++) {
            y += vy;
            top = Math.max(top, y);
            vy = (vy - gravity) * 0.98;
        }
        return top;
    }

    /** The stat lines for a mount ("Health: 22 / 30" ...), in the order of the settings. */
    public List<String> statLines(LivingEntity e) {
        List<String> out = new ArrayList<>();
        if (showHealth.get()) out.add("Health: " + num(e.getHealth()) + " / " + num(e.getMaxHealth()));
        double bps = speedBps(e);
        if (showSpeed.get() && bps > 0) {
            boolean kmh = unit.is("km/h");
            out.add(String.format(Locale.ROOT, "Speed: %.1f %s", kmh ? bps * 3.6 : bps, kmh ? "km/h" : "b/s"));
        }
        double jump = jumpHeight(e);
        if (showJump.get() && jump > 0) out.add(String.format(Locale.ROOT, "Jump: %.2f blocks", jump));
        return out;
    }

    private static String num(float v) {
        return Math.abs(v - Math.round(v)) < 0.05f ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }

    @Override
    protected List<String> lines(boolean preview) {
        LivingEntity e = subject();
        if (e == null) {
            if (!preview) return List.of();
            List<String> sample = new ArrayList<>();
            if (showHealth.get()) sample.add("Health: 26 / 30");
            if (showSpeed.get()) sample.add(unit.is("km/h") ? "Speed: 44.3 km/h" : "Speed: 12.3 b/s");
            if (showJump.get()) sample.add("Jump: 4.10 blocks");
            return sample;
        }
        return statLines(e);
    }

    /** The stats card beside a mount's inventory (from the screen's after-render hook). */
    public static void drawInventoryCard(GuiGraphics g, LivingEntity mount, int left, int top) {
        MountHud m = active();
        if (m == null || !m.inInventory.get() || mount == null) return;
        List<String> lines = m.statLines(mount);
        if (lines.isEmpty()) return;
        var font = mc.font;
        int w = 0;
        for (String l : lines) w = Math.max(w, font.width(l));
        w += 12;
        int h = lines.size() * 11 + 9;
        Theme.hudStyle = "Obsidian";
        net.evadeclient.hud.HudDraw.panel(g, left, top, w, h, false);
        Theme.hudStyle = "Evade";
        int y = top + 5;
        for (String l : lines) {
            int cut = l.indexOf(':') + 1;
            g.drawString(font, l.substring(0, cut), left + 7, y, 0xFFB8B8C0, false);
            g.drawString(font, l.substring(cut), left + 7 + font.width(l.substring(0, cut)), y, 0xFFFFFFFF, false);
            y += 11;
        }
    }

    /** Better Mount HUD does the same two fixes itself; both at once would lift the hearts twice. */
    private static final boolean DONE_BY_OTHER = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("bettermounthud");

    /** True while the hunger bar should stay on screen with a mount's hearts above it. */
    public static boolean keepHungerNow() {
        MountHud m = active();
        return m != null && !DONE_BY_OTHER && m.keepHunger.get();
    }

    /** True while the XP bar should stay instead of an idle jump bar. */
    public static boolean keepXpNow() {
        MountHud m = active();
        return m != null && !DONE_BY_OTHER && m.keepXp.get();
    }

    /** Whether an entity is a mount the HUD shows (tests). */
    public static boolean shows(Entity e) {
        MountHud m = active();
        return m != null && e instanceof LivingEntity le && le == m.subject();
    }
}
