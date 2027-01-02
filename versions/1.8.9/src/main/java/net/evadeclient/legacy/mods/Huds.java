package net.evadeclient.legacy.mods;

import com.mojang.blaze3d.platform.GlStateManager;
import net.evadeclient.legacy.module.HudModule;
import net.evadeclient.legacy.module.Keys;
import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.module.Setting;
import net.evadeclient.legacy.ui.Gfx;
import net.evadeclient.legacy.ui.Images;
import net.evadeclient.legacy.ui.Type;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The on-screen widgets. */
public final class Huds {
    private Huds() {}
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    private static String[] one(String s) { return new String[] {s}; }

    // ---- text widgets -------------------------------------------------------------------------------------------

    public static final class Fps extends HudModule.Text {
        private final Setting.Bool reverse = bool("Reverse Text", false);
        public Fps() { super("FPS", "Frames per second.", "nav/hud", true, 0, 0, 6, 6); }
        @Override protected String[] lines(boolean sample) { int f = MinecraftClient.getCurrentFps(); return one(reverse.on() ? "FPS " + f : f + " FPS"); }
    }

    public static final class Cps extends HudModule.Text {
        private static final ArrayDeque<Long> LEFT = new ArrayDeque<Long>(), RIGHT = new ArrayDeque<Long>();
        private final Setting.Mode show = mode("Show", "Left | Right", "Left", "Right");
        public Cps() { super("CPS", "Clicks per second.", "mouse", true, 0, 0, 6, 23); }
        /** The game saw a click ({@code code} is the game's own: -100 left, -99 right). */
        public static void click(int code) { if (code == -100) LEFT.add(now()); else if (code == -99) RIGHT.add(now()); }
        private static long now() { return System.nanoTime() / 1000000; }
        private static int count(ArrayDeque<Long> q) { long t = now(); while (!q.isEmpty() && t - q.peek() > 1000) q.poll(); return q.size(); }
        public static int left() { return count(LEFT); }
        public static int right() { return count(RIGHT); }
        @Override protected String[] lines(boolean sample) {
            return one((show.is("Left") ? "" + left() : show.is("Right") ? "" + right() : left() + " | " + right()) + " CPS");
        }
    }

    public static final class Coords extends HudModule.Text {
        private final Setting.Bool facing = bool("Facing", true), biome = bool("Biome", true), decimals = bool("Decimals", false);
        public Coords() { super("Coordinates", "Your position, facing and biome.", "nav/waypoint", true, 0, 0, 6, 40); }
        @Override protected String[] lines(boolean sample) {
            Entity p = mc.player;
            if (p == null) return new String[] {"X 128  Y 64  Z -42", "South (+Z)", "Plains"};
            List<String> l = new ArrayList<String>();
            l.add(decimals.on() ? String.format(Locale.ROOT, "X %.1f  Y %.1f  Z %.1f", p.x, p.y, p.z)
                    : "X " + MathHelper.floor(p.x) + "  Y " + MathHelper.floor(p.y) + "  Z " + MathHelper.floor(p.z));
            if (facing.on()) l.add(new String[] {"South (+Z)", "West (-X)", "North (-Z)", "East (+X)"}[MathHelper.floor(p.yaw / 90 + 0.5) & 3]);
            if (biome.on()) l.add(mc.world.getBiome(new BlockPos(p.x, 64, p.z)).name);
            return l.toArray(new String[0]);
        }
    }

    public static int ping() {
        if (mc.player == null || mc.getNetworkHandler() == null) return -1;
        PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(mc.player.getUuid());
        return e == null ? -1 : e.getLatency();
    }

    public static final class Ping extends HudModule.Text {
        public Ping() { super("Ping", "Your latency to the server.", "bars", false, 0, 0, 6, 77); }
        @Override public boolean visible() { return !mc.isIntegratedServerRunning(); }
        @Override protected String[] lines(boolean sample) { int p = sample && ping() <= 0 ? 24 : ping(); return one(p < 0 ? "- ms" : p + " ms"); }
    }

    public static final class ServerAddress extends HudModule.Text {
        public ServerAddress() { super("Server Address", "The server you\u2019re playing on.", "nav/server", false, 0, 0, 6, 94); }
        @Override public boolean visible() { return mc.getCurrentServerEntry() != null; }
        @Override protected String[] lines(boolean sample) { return one(mc.getCurrentServerEntry() == null ? "play.example.net" : mc.getCurrentServerEntry().address); }
    }

    public static final class Clock extends HudModule.Text {
        private final Setting.Bool twelve = bool("12 Hour", true), seconds = bool("Seconds", false);
        private SimpleDateFormat format;
        private String pattern = "";
        public Clock() { super("Clock", "The time on your computer.", "clock", false, 0, 0, 6, 111); }
        @Override protected String[] lines(boolean sample) {
            String p = (twelve.on() ? "h:mm" : "HH:mm") + (seconds.on() ? ":ss" : "") + (twelve.on() ? " a" : "");
            if (!p.equals(pattern)) format = new SimpleDateFormat(pattern = p, Locale.ENGLISH);
            return one(format.format(new Date()));
        }
    }

    public static final class Memory extends HudModule.Text {
        public Memory() { super("Memory", "Java memory usage.", "chip", false, 0, 0, 6, 128); }
        @Override protected String[] lines(boolean sample) {
            Runtime r = Runtime.getRuntime();
            long used = r.totalMemory() - r.freeMemory();
            return one(used * 100 / r.maxMemory() + "%  " + (used >> 20) + " / " + (r.maxMemory() >> 20) + " MB");
        }
    }

    public static final class Speed extends HudModule.Text {
        public Speed() { super("Speed", "How fast you\u2019re moving, in blocks per second.", "gauge", false, 0, 0, 6, 145); }
        @Override protected String[] lines(boolean sample) {
            Entity p = mc.player;
            double v = p == null ? 0 : Math.sqrt((p.x - p.prevX) * (p.x - p.prevX) + (p.z - p.prevZ) * (p.z - p.prevZ)) * 20;
            return one(String.format(Locale.ROOT, "%.2f b/s", v));
        }
    }

    public static final class DayCounter extends HudModule.Text {
        public DayCounter() { super("Day Counter", "The world\u2019s day number.", "calendar", false, 0, 0, 6, 162); }
        @Override protected String[] lines(boolean sample) { return one("Day " + (mc.world == null ? 12 : mc.world.getLevelProperties().getTimeOfDay() / 24000 + 1)); }
    }

    public static final class Playtime extends HudModule.Text {
        private final long start = System.currentTimeMillis();
        public Playtime() { super("Playtime", "How long you\u2019ve played this session.", "hourglass", false, 0, 0, 6, 179); }
        @Override protected String[] lines(boolean sample) {
            long s = (System.currentTimeMillis() - start) / 1000;
            return one(s >= 3600 ? s / 3600 + "h " + s / 60 % 60 + "m" : s / 60 + "m " + s % 60 + "s");
        }
    }

    public static final class Saturation extends HudModule.Text {
        public Saturation() { super("Saturation", "Your hidden hunger saturation.", "apple", false, 1, 2, 130, 40); }
        @Override protected String[] lines(boolean sample) {
            return one(String.format(Locale.ROOT, "%.1f Saturation", mc.player == null ? 5f : mc.player.getHungerManager().getSaturationLevel()));
        }
    }

    public static final class PackDisplay extends HudModule.Text {
        public PackDisplay() { super("Pack Display", "Shows your active resource pack.", "layers", false, 2, 0, 6, 26); }
        @Override protected String[] lines(boolean sample) {
            List<?> on = mc.getResourcePackLoader().getSelectedResourcePacks();
            if (on.isEmpty()) return one("Default Pack");
            String n = ((net.minecraft.client.resource.ResourcePackLoader.Entry) on.get(on.size() - 1)).getName();
            return one(n.replaceAll("\u00a7.", "").replaceAll("(?i)\\.zip$", "").trim());
        }
    }

    /** Hits in a row on whoever you attack, counted when the server confirms the hit. */
    public static final class Combo extends HudModule.Text {
        private final Setting.Bool hideZero = bool("Hide At Zero", true);
        private static int target, count;
        private static long hitAt, lastConfirm;
        public Combo() { super("Combo Counter", "Hits in a row without being hit.", "hash", true, 1, 2, 0, 74); }
        public static void attacked(Entity e) { target = e.getEntityId(); hitAt = System.currentTimeMillis(); }
        public static void hurt(Entity e) {
            if (e == mc.player) { count = 0; return; }
            long t = System.currentTimeMillis();
            if (e.getEntityId() == target && t - hitAt < 1000) { count++; lastConfirm = t; }
        }
        public static int count() { if (System.currentTimeMillis() - lastConfirm > 3000) count = 0; return count; }
        @Override public boolean visible() { return !hideZero.on() || count() > 0; }
        @Override protected String[] lines(boolean sample) { int c = sample ? 3 : count(); return one(c == 0 ? "No Combo" : c + (c == 1 ? " Hit" : " Hits")); }
    }

    public static final class Reach extends HudModule.Text {
        private final Setting.Bool hideIdle = bool("Hide When Not Fighting", true);
        private static double last;
        private static long at;
        public Reach() { super("Reach Display", "The distance of your last hit.", "ruler", false, 1, 2, 0, 92); }
        public static void attacked() {
            if (mc.result == null || mc.result.pos == null || mc.player == null) return;
            last = mc.result.pos.distanceTo(mc.player.getCameraPosVec(1));
            at = System.currentTimeMillis();
        }
        public static double last() { return last; }
        @Override public boolean visible() { return !hideIdle.on() || System.currentTimeMillis() - at <= 5000; }
        @Override protected String[] lines(boolean sample) {
            return one(sample ? "2.84 blocks" : System.currentTimeMillis() - at > 5000 ? "No hits" : String.format(Locale.ROOT, "%.2f blocks", last));
        }
    }

    // ---- drawn widgets -----------------------------------------------------------------------------------------

    public static final class Watermark extends HudModule {
        public Watermark() { super("Watermark", "The Evade logo in a corner.", "watermark", true, 2, 0, 6, 6); background.set(false); }
        @Override protected void draw(boolean sample) {
            width = 72; height = 18;
            panel(0, 0, width, height);
            Images.draw("logo_mark_brand", 0, 0, 18, 0xFFFFFFFF);
            Images.draw("logo_word", 19, 1, 16, 0xFFFFFFFF);
        }
    }

    public static final class Keystrokes extends HudModule {
        private final Setting.Bool mouse = bool("Mouse Buttons", true), cps = bool("Show CPS", true), space = bool("Space Bar", true);
        private final Setting.Colour pressed = colour("Pressed Colour", 0xFFE11D2E);
        private final float[] glow = new float[8];
        private long last;
        public Keystrokes() { super("Keystrokes", "Shows your movement keys, mouse and space presses.", "nav/keyboard", true, 2, 2, 6, 66); }

        @Override protected void draw(boolean sample) {
            long now = System.nanoTime();
            float dt = Math.min(0.1f, (now - last) / 1e9f);
            last = now;
            net.minecraft.client.option.GameOptions o = mc.options;
            key(0, 24, 0, 22, 22, o.forwardKey.getCode(), null, dt);
            key(1, 0, 24, 22, 22, o.leftKey.getCode(), null, dt);
            key(2, 24, 24, 22, 22, o.backKey.getCode(), null, dt);
            key(3, 48, 24, 22, 22, o.rightKey.getCode(), null, dt);
            float y = 48;
            if (mouse.on()) {
                key(4, 0, y, 34, 22, o.attackKey.getCode(), Cps.left() + " CPS", dt);
                key(5, 36, y, 34, 22, o.useKey.getCode(), Cps.right() + " CPS", dt);
                y += 24;
            }
            if (space.on()) { key(6, 0, y, 70, 12, o.jumpKey.getCode(), null, dt); y += 14; }
            width = 70; height = y - 2;
        }

        private void key(int i, float x, float y, float w, float h, int code, String sub, float dt) {
            float target = Keys.down(code) ? 1 : 0;
            glow[i] += (target - glow[i]) * Math.min(1, dt * 22);
            if (background.on()) Gfx.rect(x, y, w, h, 3.5f, Gfx.mix(PANEL, pressed.get(), glow[i]));
            else if (glow[i] > 0.02f) Gfx.rect(x, y, w, h, 3.5f, Gfx.alpha(pressed.get(), glow[i]));
            if (i == 6) { Gfx.rect(x + w / 2 - 14, y + h / 2 - 0.75f, 28, 1.5f, 0.75f, ink()); return; }
            String n = code == -100 ? "LMB" : code == -99 ? "RMB" : Keys.name(code);
            n = Type.BODY.fit(n, w - 4, 8.5f);
            boolean two = sub != null && cps.on();
            text(n, x + w / 2 - textWidth(n) / 2, y + (two ? 7.5f : h / 2), ink());
            if (two) Type.BODY.centered(sub, x + w / 2, y + 16, 6.5f, Gfx.mix(DIM, ink(), glow[i]));
        }
    }

    public static final class Direction extends HudModule {
        private static final String[] NAMES = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        private final Setting.Bool degrees = bool("Degrees", true);
        public Direction() { super("Direction HUD", "Compass strip with your heading.", "compass", false, 1, 0, 0, 6); }
        @Override protected void draw(boolean sample) {
            width = 180; height = degrees.on() ? 25 : 16;
            panel(0, 0, width, height);
            float yaw = mc.player == null ? 0 : ((mc.player.yaw % 360) + 360) % 360;
            for (int a = 0; a < 360; a += 15) {
                float d = ((a - yaw) % 360 + 540) % 360 - 180, x = 90 + d * 1.6f;
                if (x < 8 || x > 172) continue;
                float f = Math.min(1, (84 - Math.abs(x - 90)) / 24);
                if (a % 45 == 0) { String n = NAMES[a / 45]; Type.BODY.centered(n, x, 9, 8.5f, Gfx.alpha(a % 90 == 0 ? ink() : DIM, f)); }
                else Gfx.rect(x - 0.25f, 7, 0.5f, 4, 0, Gfx.alpha(0xFF636976, f));
            }
            Gfx.rect(89.5f, 1, 1, 3, 0.5f, 0xFFE11D2E);
            if (degrees.on()) { String s = Math.round(yaw) % 360 + "\u00b0"; Type.BODY.centered(s, 90, 19, 7.5f, DIM); }
        }
    }

    private static void item(ItemStack s, float x, float y, boolean overlay) {
        float d = Gfx.scale();
        Gfx.end();
        GlStateManager.pushMatrix();
        GlStateManager.translate(Gfx.gx(x), Gfx.gy(y), 0);
        GlStateManager.scale(d, d, 1);
        GlStateManager.enableRescaleNormal();
        DiffuseLighting.enable();
        mc.getItemRenderer().renderInGuiWithOverrides(s, 0, 0);
        if (overlay) mc.getItemRenderer().renderGuiItemOverlay(mc.textRenderer, s, 0, 0);
        DiffuseLighting.disable();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
        Gfx.resume();
    }

    public static final class Armor extends HudModule {
        private final Setting.Bool hand = bool("Held Item", true), horizontal = bool("Horizontal", true);
        private final Setting.Mode number = mode("Durability", "Percent", "Uses Left", "Off");
        public Armor() { super("Armor HUD", "Your armour and held item with durability.", "armor", true, 2, 2, 6, 6); }
        @Override public boolean visible() { return !stacks(false).isEmpty(); }

        private List<ItemStack> stacks(boolean sample) {
            List<ItemStack> l = new ArrayList<ItemStack>();
            if (mc.player != null) {
                for (int i = 3; i >= 0; i--) if (mc.player.inventory.armor[i] != null) l.add(mc.player.inventory.armor[i]);
                if (hand.on() && mc.player.inventory.getMainHandStack() != null) l.add(mc.player.inventory.getMainHandStack());
            }
            if (l.isEmpty() && sample) Collections.addAll(l, new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE), new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS), new ItemStack(Items.DIAMOND_SWORD));
            return l;
        }

        @Override protected void draw(boolean sample) {
            List<ItemStack> l = stacks(sample);
            boolean nums = !number.is("Off");
            if (horizontal.on()) { width = l.size() * 20 + 4; height = nums ? 31 : 22; }
            else { width = nums ? 44 : 22; height = l.size() * 18 + 4; }
            panel(0, 0, width, height);
            for (int i = 0; i < l.size(); i++) {
                ItemStack s = l.get(i);
                float x = horizontal.on() ? 4 + i * 20 : 3, y = horizontal.on() ? 3 : 3 + i * 18;
                item(s, x, y, !s.isDamageable());
                if (!nums || !s.isDamageable()) continue;
                int left = s.getMaxDamage() - s.getDamage(), pct = Math.round(left * 100f / s.getMaxDamage());
                String t = number.is("Percent") ? String.valueOf(pct) : String.valueOf(left);
                int c = pct > 50 ? 0xFF34D399 : pct > 20 ? 0xFFFBBF24 : 0xFFF43F5E;
                if (horizontal.on()) Type.BODY.centered(t, x + 8, 25, 7, c);
                else Type.BODY.draw(t, 22, y + 8, 8.5f, c);
            }
        }
    }

    public static final class Potions extends HudModule {
        private final Setting.Bool hideVanilla = bool("Blink When Ending", true);
        public Potions() { super("Potion Effects", "Active effects with time remaining.", "potion", true, 0, 1, 6, 60); }
        @Override public boolean visible() { return mc.player != null && !mc.player.getStatusEffectInstances().isEmpty(); }

        @Override protected void draw(boolean sample) {
            List<StatusEffectInstance> l = new ArrayList<StatusEffectInstance>();
            if (mc.player != null) l.addAll(mc.player.getStatusEffectInstances());
            if (l.isEmpty() && sample) Collections.addAll(l, new StatusEffectInstance(1, 1900, 1), new StatusEffectInstance(5, 600, 0));
            Collections.sort(l, new Comparator<StatusEffectInstance>() {
                @Override public int compare(StatusEffectInstance a, StatusEffectInstance b) { return b.getDuration() - a.getDuration(); }
            });
            float w = 0;
            String[] names = new String[l.size()];
            for (int i = 0; i < names.length; i++) {
                StatusEffectInstance e = l.get(i);
                int a = e.getAmplifier();
                names[i] = I18n.translate(e.getTranslationKey()) + (a > 0 && a < 5 ? " " + new String[] {"", "II", "III", "IV", "V"}[a] : a >= 5 ? " " + (a + 1) : "");
                w = Math.max(w, textWidth(names[i]));
            }
            width = w + 34; height = l.size() * 22 + 4;
            panel(0, 0, width, height);
            boolean right = anchorX == 2;
            for (int i = 0; i < names.length; i++) {
                StatusEffectInstance e = l.get(i);
                float y = 2 + i * 22;
                StatusEffect type = StatusEffect.STATUS_EFFECTS[e.getEffectId()];
                if (type.hasIcon()) effectIcon(type.getIconLevel(), right ? width - 22 : 4, y + 2);
                int s = e.getDuration() / 20;
                String t = e.isPermanent() ? "\u221e" : String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
                boolean ending = s < 10 && !e.isPermanent();
                int c = ending ? 0xFFF43F5E : DIM;
                if (ending && hideVanilla.on() && System.currentTimeMillis() / 400 % 2 == 0) c = Gfx.alpha(c, 0.45f);
                text(names[i], right ? width - 27 - textWidth(names[i]) : 27, y + 6, ink());
                float tw = Type.BODY.width(t, 8);
                Type.BODY.draw(t, right ? width - 27 - tw : 27, y + 16, 8, c);
            }
        }

        private void effectIcon(int index, float x, float y) {
            mc.getTextureManager().bindTexture(INVENTORY);
            GlStateManager.enableTexture();
            GlStateManager.color(1, 1, 1, Gfx.fade);
            float s = Gfx.scale() * 16 / 18f;
            GlStateManager.pushMatrix();
            GlStateManager.translate(Gfx.gx(x), Gfx.gy(y), 0);
            GlStateManager.scale(s, s, 1);
            net.minecraft.client.gui.DrawableHelper.drawTexture(0, 0, index % 8 * 18, 198 + index / 8 * 18, 18, 18, 256, 256);
            GlStateManager.popMatrix();
        }
        private static final net.minecraft.util.Identifier INVENTORY = new net.minecraft.util.Identifier("textures/gui/container/inventory.png");
    }

    public static final class ItemCounter extends HudModule {
        private final Setting.Bool arrows = bool("Arrows", true), apples = bool("Golden Apples", true), pots = bool("Healing Potions", true), pearls = bool("Ender Pearls", true), blocks = bool("Held Item", false);
        public ItemCounter() { super("Item Counter", "Counts the fight items in your inventory.", "hash", false, 2, 2, 6, 40); }
        @Override public boolean visible() { return !list(false).isEmpty(); }

        private List<ItemStack> list(boolean sample) {
            List<ItemStack> out = new ArrayList<ItemStack>();
            if (arrows.on()) count(out, Items.ARROW, 0, sample);
            if (apples.on()) count(out, Items.GOLDEN_APPLE, 0, sample);
            if (pots.on()) count(out, Items.POTION, 16421, sample);
            if (pearls.on()) count(out, Items.ENDER_PEARL, 0, sample);
            ItemStack held = mc.player == null ? null : mc.player.inventory.getMainHandStack();
            if (blocks.on() && held != null && !held.isDamageable()) {
                for (ItemStack s : out) if (s.getItem() == held.getItem()) return out;
                count(out, held.getItem(), held.getDamage(), false);
            }
            return out;
        }

        private static void count(List<ItemStack> out, Item item, int damage, boolean sample) {
            int n = 0;
            if (mc.player != null) for (ItemStack s : mc.player.inventory.main) {
                if (s == null || s.getItem() != item) continue;
                if (item == Items.POTION ? (s.getDamage() & 16399) != 16389 : item != Items.GOLDEN_APPLE && s.getDamage() != damage) continue; // splash healing of any level
                n += s.count;
            }
            if (n == 0 && sample) n = 12;
            if (n > 0) { ItemStack s = new ItemStack(item, 1, damage); s.count = n; out.add(s); }
        }

        @Override protected void draw(boolean sample) {
            List<ItemStack> l = list(sample);
            float x = 3;
            width = 3;
            for (ItemStack s : l) width += 20 + textWidth(String.valueOf(s.count)) + 5;
            height = 22;
            panel(0, 0, width, height);
            for (ItemStack s : l) {
                item(new ItemStack(s.getItem(), 1, s.getDamage()), x, 3, false);
                String t = String.valueOf(s.count);
                text(t, x + 18, 11, ink());
                x += 20 + textWidth(t) + 5;
            }
        }
    }

    /** Keeps you sprinting (or sneaking) without holding the key; the same as holding it. */
    public static final class ToggleSprint extends HudModule.Text {
        private final Setting.Bool sprint = bool("Toggle Sprint", true), keepRunning = bool("Keep Sprint While Running", true), sneak = bool("Toggle Sneak", false), show = bool("Show Status", true);
        private boolean sprinting = true, sneaking, sprintHeld, sneakHeld, offByHeldKey;
        public ToggleSprint() { super("Toggle Sprint", "Sprint (or sneak) without holding the key.", "sprint", true, 1, 0, 0, 36); }
        @Override public boolean visible() { return show.on() && (sprint.on() && sprinting || sneak.on() && sneaking); }
        @Override public void tick() {
            boolean s = Keys.down(mc.options.sprintKey.getCode()) && mc.currentScreen == null, n = Keys.down(mc.options.sneakKey.getCode()) && mc.currentScreen == null;
            // Keep Sprint While Running: the sprint key never turns sprint off while going forward, or just before it.
            boolean keep = keepRunning.on() && mc.options.forwardKey.isPressed();
            if (s && !sprintHeld && sprint.on() && !(keep && sprinting)) { sprinting = !sprinting; offByHeldKey = !sprinting; }
            if (!s) offByHeldKey = false;
            else if (keep && offByHeldKey) { sprinting = true; offByHeldKey = false; }
            if (n && !sneakHeld && sneak.on()) sneaking = !sneaking;
            sprintHeld = s; sneakHeld = n;
            if (!sneak.on() || mc.player.abilities.flying) sneaking = false;
        }
        @Override protected void onDisable() { sneaking = false; }
        public boolean sprints() { return on() && sprint.on() && sprinting; }
        public boolean sneaks() { return on() && sneak.on() && sneaking && mc.currentScreen == null; }
        @Override protected String[] lines(boolean sample) { return one(sneaks() ? "Sneaking (Toggled)" : mc.player != null && mc.player.isSprinting() || sample ? "Sprinting (Toggled)" : "Sprint On"); }
    }

    /** All the widgets, in list order. */
    public static Module[] all() {
        return new Module[] {new Fps(), new Cps(), new Keystrokes(), new Armor(), new Potions(), new Combo(), new Reach(), new Coords(), new Direction(),
                new Ping(), new ItemCounter(), new Saturation(), new Speed(), new ServerAddress(), new PackDisplay(), new Clock(), new Playtime(), new DayCounter(), new Memory(), new Watermark()};
    }
}
