package net.evadeclient.module.hud;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.evadeclient.EvadeClient;
import net.evadeclient.hud.HudDraw;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.StringUtil;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Active potion effects with icon, name, level and time left, as a list or a row. Sorts by time, name or helpful
 * first, can blink effects about to run out, colour them by effect or by helpful/harmful, hide permanent or beacon
 * effects, cap how many show, and shrink to one line each (Compact). Effects the server marks as hidden (no icon)
 * stay hidden, as in vanilla.
 */
public class PotionHud extends HudElementModule {
    private final BooleanSetting hideVanilla = add(new BooleanSetting("Hide Vanilla", true)
            .describe("Hide the vanilla effect icons in the top-right while this widget is showing."));
    private final ModeSetting layout = add(new ModeSetting("Layout", "Vertical", "Vertical", "Horizontal")
            .describe("Effects in a column, or side by side in a row."));
    private final ModeSetting sort = add(new ModeSetting("Sort", "Longest First", "Longest First", "Shortest First", "Name", "Helpful First")
            .describe("The order effects are listed in. Permanent effects count as the longest."));
    private final BooleanSetting compact = add(new BooleanSetting("Compact", false)
            .describe("One small line per effect: icon, name and time side by side."));
    private final BooleanSetting showIcon = add(new BooleanSetting("Show Icon", true)
            .describe("The effect’s icon."));
    private final BooleanSetting showName = add(new BooleanSetting("Show Name", true)
            .describe("The effect’s name."));
    private final BooleanSetting showLevel = add(new BooleanSetting("Show Level", true)
            .describe("The level after the name (II, III...). Level I is never written, as in vanilla."));
    private final ModeSetting levelStyle = add(new ModeSetting("Level Style", "Roman", "Roman", "Number")
            .describe("Write levels as Roman numerals (II) or numbers (2)."));
    private final BooleanSetting showDuration = add(new BooleanSetting("Show Duration", true)
            .describe("The time left. Permanent effects show **:**, as in vanilla."));
    private final BooleanSetting blink = add(new BooleanSetting("Blink When Expiring", true)
            .describe("Flash an effect’s icon and turn its time red when it is about to run out."));
    private final NumberSetting blinkBelow = add(new NumberSetting("Blink Below", 10, 1, 60, 1)
            .describe("Seconds left at which an effect starts to blink."));
    private final BooleanSetting durationBar = add(new BooleanSetting("Duration Bar", false)
            .describe("A thin bar under each effect that shrinks as its time runs out."));
    private final ModeSetting colorBy = add(new ModeSetting("Name Color", "Theme", "Theme", "Effect", "Helpful/Harmful")
            .describe("Colour of the effect names: plain, the effect’s own colour, or green for helpful and red for harmful."));
    private final BooleanSetting hideInfinite = add(new BooleanSetting("Hide Permanent", false)
            .describe("Leave out effects that never run out (e.g. from a server or a mod)."));
    private final BooleanSetting hideAmbient = add(new BooleanSetting("Hide Beacon Effects", false)
            .describe("Leave out effects from a beacon or a conduit."));
    private final NumberSetting maxShown = add(new NumberSetting("Max Shown", 0, 0, 20, 1)
            .describe("Show at most this many effects (the first ones in the sort order). 0 shows them all."));
    private static final RenderPipeline GUI = RenderPipelines.GUI_TEXTURED;

    private record Row(MobEffectInstance effect, String name, String time, int nameW, int timeW) {}

    /** The rows shown this tick, sorted (rebuilt once per tick, not every frame). */
    private List<Row> rows = List.of();
    private long rowsTick = -1;

    public PotionHud() {
        super("Potion Effects", "Active effects with time remaining.", -1, -140);
        setEnabled(true);
    }

    /**
     * Whether vanilla's own effect icons should be hidden: only while this widget is actually on screen (so effects
     * never vanish completely, e.g. under Only In Combat, Hide In Menus or the F3 screen).
     */
    public boolean hidesVanilla() {
        if (!isEnabled() || !hideVanilla.get() || !shouldShow()) return false;
        if (mc.debugEntries != null && mc.debugEntries.isOverlayVisible()) return false;
        return onScreen();
    }

    /** Whether the widget's whole box fits on the screen at its resolved position. */
    private boolean onScreen() {
        int sw = HudDraw.screenWidth(), sh = HudDraw.screenHeight();
        if (sw <= 0 || sh <= 0) return true;
        int x = resolveX(sw), y = resolveY(sh);
        return x >= 0 && y >= 0 && x + scaledWidth() <= sw + 1 && y + scaledHeight() <= sh + 1;
    }

    /** At its default spot, the widget sits just above Keystrokes (when that is at its own default spot too). */
    @Override
    public int resolveY(int screenH) {
        if (atDefaultSpot() && EvadeClient.modules != null) {
            int top = stackedAbove(EvadeClient.modules.get(KeystrokesHud.class), screenH);
            if (top != Integer.MIN_VALUE) return top;
        }
        return super.resolveY(screenH);
    }

    /** "IV" for 4, up to 3999; plain digits beyond. */
    public static String roman(int n) {
        if (n <= 0 || n >= 4000) return String.valueOf(n);
        int[] v = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] r = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; i++) while (n >= v[i]) { sb.append(r[i]); n -= v[i]; }
        return sb.toString();
    }

    /** The name with its level as chosen (level I is left out, as vanilla does). */
    private String name(MobEffectInstance e) {
        String name = showName.get() ? I18n.get(e.getDescriptionId()) : "";
        int level = e.getAmplifier() + 1;
        if (!showLevel.get() || level <= 1) return name;
        String lv = levelStyle.is("Number") ? String.valueOf(level) : roman(level);
        return name.isEmpty() ? lv : name + " " + lv;
    }

    private Comparator<MobEffectInstance> order() {
        // Permanent effects count as the longest.
        Comparator<MobEffectInstance> longest = (a, b) -> {
            if (a.isInfiniteDuration() != b.isInfiniteDuration()) return a.isInfiniteDuration() ? -1 : 1;
            return Integer.compare(b.getDuration(), a.getDuration());
        };
        return switch (sort.get()) {
            case "Shortest First" -> longest.reversed();
            case "Name" -> Comparator.comparing((MobEffectInstance e) -> I18n.get(e.getDescriptionId()))
                    .thenComparing(longest);
            case "Helpful First" -> Comparator.comparingInt((MobEffectInstance e) -> rank(e.getEffect().value().getCategory()))
                    .thenComparing(longest);
            default -> longest;
        };
    }

    private static int rank(MobEffectCategory c) {
        return c == MobEffectCategory.BENEFICIAL ? 0 : c == MobEffectCategory.NEUTRAL ? 1 : 2;
    }

    private List<Row> rows(boolean preview) {
        long tick = EvadeClient.ticks;
        if (!preview && tick == rowsTick) return rows;
        List<MobEffectInstance> effects = new ArrayList<>();
        if (!preview) {
            java.util.Set<Object> active = new java.util.HashSet<>();
            for (MobEffectInstance e : mc.player.getActiveEffects()) active.add(e.getEffect());
            fullTicks.keySet().retainAll(active);       // a finished effect starts its bar afresh next time
        }
        for (MobEffectInstance e : mc.player.getActiveEffects()) {
            if (!e.showIcon()) continue;
            if (hideInfinite.get() && e.isInfiniteDuration()) continue;
            if (hideAmbient.get() && e.isAmbient()) continue;
            effects.add(e);
        }
        if (effects.isEmpty() && preview) {
            effects.add(new MobEffectInstance(MobEffects.SPEED, 20 * 95, 1));
            effects.add(new MobEffectInstance(MobEffects.STRENGTH, 20 * 30, 1));
            effects.add(new MobEffectInstance(MobEffects.POISON, 20 * 6, 0));
        }
        effects.sort(order());
        int max = maxShown.getInt();
        if (max > 0 && effects.size() > max) effects = new ArrayList<>(effects.subList(0, max));
        float tickRate = mc.level == null ? 20f : mc.level.tickRateManager().tickrate();
        boolean smooth = smoothFont.get();
        List<Row> out = new ArrayList<>(effects.size());
        for (MobEffectInstance e : effects) {
            String n = name(e);
            String t = !showDuration.get() ? "" : e.isInfiniteDuration() ? "**:**" : StringUtil.formatTickDuration(e.getDuration(), tickRate);
            out.add(new Row(e, n, t, n.isEmpty() ? 0 : HudDraw.width(n, smooth), t.isEmpty() ? 0 : HudDraw.width(t, smooth)));
        }
        if (preview) return out;
        rows = out;
        rowsTick = tick;
        return out;
    }

    /** Longest time left seen per effect since it was (re)applied: the full length of its Duration Bar. */
    private final java.util.Map<Object, Integer> fullTicks = new java.util.HashMap<>();

    /** How much of an effect is left, 0-1 (1 for permanent ones), remembering its starting length. */
    float remaining(MobEffectInstance e) {
        if (e.isInfiniteDuration()) return 1f;
        int d = e.getDuration();
        Integer full = fullTicks.get(e.getEffect());
        if (full == null || d > full) { fullTicks.put(e.getEffect(), d); full = d; }
        return full <= 0 ? 0f : Math.min(1f, d / (float) full);
    }

    /** Whether an effect is about to run out (for Blink When Expiring). */
    private boolean expiring(MobEffectInstance e) {
        return blink.get() && !e.isInfiniteDuration() && e.getDuration() < blinkBelow.getInt() * 20;
    }

    private int nameColor(MobEffectInstance e) {
        var type = e.getEffect().value();
        return switch (colorBy.get()) {
            case "Effect" -> Theme.lerpColor(0xFF000000 | type.getColor(), 0xFFFFFFFF, 0.25f); // lifted a little, so dark ones read
            case "Helpful/Harmful" -> switch (type.getCategory()) {
                case BENEFICIAL -> Theme.OK;
                case HARMFUL -> Theme.DANGER;
                default -> Theme.TEXT;
            };
            default -> Theme.TEXT;
        };
    }

    /** Size of one effect's tile: {w, h}. */
    private int[] tile(Row r) {
        boolean icon = showIcon.get();
        boolean hasName = r.nameW > 0, hasTime = r.timeW > 0;
        if (compact.get()) {
            int w = 3 + (icon ? 11 : 0);
            if (hasName) w += r.nameW + (hasTime ? 4 : 0);
            if (hasTime) w += r.timeW;
            return new int[]{Math.max(w + 3, icon ? 16 : 12), 12};
        }
        int textW = Math.max(r.nameW, r.timeW);
        int w = (icon ? 25 : 4) + textW + (textW > 0 ? 4 : 0);
        int h = icon ? 22 : (hasName && hasTime ? 22 : 12);
        return new int[]{Math.max(w, icon ? 24 : 12), h};
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        List<Row> list = rows(preview);
        if (list.isEmpty()) {
            width = 110;
            height = 12;
            empty = true;
            return;
        }
        boolean horizontal = layout.is("Horizontal");
        int[][] sizes = new int[list.size()][];
        int w = 0, h = 0;
        for (int i = 0; i < list.size(); i++) {
            sizes[i] = tile(list.get(i));
            if (horizontal) { w += sizes[i][0] + (i > 0 ? 2 : 0); h = Math.max(h, sizes[i][1]); }
            else { w = Math.max(w, sizes[i][0]); h += sizes[i][1]; }
        }
        width = horizontal ? w : Math.max(w, compact.get() ? 40 : 60);
        height = h + (horizontal ? 0 : 2);
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);
        int x = left, y = top + (horizontal ? 0 : 1);
        for (int i = 0; i < list.size(); i++) {
            drawTile(ctx, list.get(i), x, y, horizontal ? sizes[i][0] : width, sizes[i][1], preview, !horizontal && onRight());
            if (horizontal) x += sizes[i][0] + 2;
            else y += sizes[i][1];
        }
    }

    /** Whether the list is drawn on the right half: right-anchored and not moved across by the small-window layout. */
    private boolean onRight() {
        if (this.x >= 0) return false;
        var win = net.minecraft.client.Minecraft.getInstance().getWindow();
        return win == null || layoutDx > -win.getGuiScaledWidth() / 2;
    }

    /** {@code mirror}: a right-anchored list puts the icon on the right and right-aligns its text. */
    private void drawTile(GuiGraphics ctx, Row r, int x, int y, int w, int h, boolean preview, boolean mirror) {
        var tr = mc.font;
        boolean smooth = smoothFont.get();
        MobEffectInstance e = r.effect;
        boolean expiring = expiring(e);
        // The editor preview never blinks (an icon that is missing in a still reads as broken).
        boolean blinkOff = !preview && expiring && (System.currentTimeMillis() / 250) % 2 == 0;
        int timeColor = expiring ? Theme.RED_BRIGHT : Theme.TEXT_DIM;
        boolean icon = showIcon.get();
        if (compact.get()) {
            int cx = x + 3;
            if (icon) {
                if (!blinkOff) ctx.blitSprite(GUI, Gui.getMobEffectSprite(e.getEffect()), cx, y + 1, 9, 9);
                cx += 11;
            }
            if (r.nameW > 0) {
                net.evadeclient.hud.HudDraw.shadowed(ctx, tr, HudDraw.styled(r.name, smooth), cx, y + 2, nameColor(e));
                cx += r.nameW + 4;
            }
            if (r.timeW > 0) net.evadeclient.hud.HudDraw.shadowed(ctx, tr, HudDraw.styled(r.time, smooth), cx, y + 2, timeColor);
            bar(ctx, e, x + 3, y + h - 1, w - 6, preview, mirror);
            return;
        }
        bar(ctx, e, x + 4, y + h - 2, w - 8, preview, mirror);
        int tx = x + (icon ? 25 : 4);
        int ix = mirror ? x + w - 22 : x + 4; // the same 4-unit inset as the text on the other side
        if (icon && !blinkOff) ctx.blitSprite(GUI, Gui.getMobEffectSprite(e.getEffect()), ix, y + (h - 18) / 2, 18, 18);
        int maxW = Math.max(0, w - (icon ? 25 : 4) - 2);
        int edge = x + w - (icon ? 25 : 4); // the right edge of mirrored text
        if (r.nameW > 0 && r.timeW > 0) {
            String nm = HudDraw.trim(r.name, maxW, smooth);
            line(ctx, tr, nm, smooth, mirror, tx, edge, y + 2, nameColor(e));
            line(ctx, tr, r.time, smooth, mirror, tx, edge, y + 11, timeColor);
        } else if (r.nameW > 0) {
            line(ctx, tr, HudDraw.trim(r.name, maxW, smooth), smooth, mirror, tx, edge, y + (h - 8) / 2, nameColor(e));
        } else if (r.timeW > 0) {
            line(ctx, tr, r.time, smooth, mirror, tx, edge, y + (h - 8) / 2, timeColor);
        }
    }

    /** Duration Bar: a 1-unit bar in the effect's colour, shrinking towards the icon side. */
    private void bar(GuiGraphics ctx, MobEffectInstance e, int x, int y, int w, boolean preview, boolean mirror) {
        if (!durationBar.get() || w <= 2) return;
        float f = preview ? 0.6f : remaining(e);
        int len = Math.round(w * f);
        int col = 0xFF000000 | e.getEffect().value().getColor();
        ctx.fill(x, y, x + w, y + 1, 0x40FFFFFF);
        if (len > 0) {
            if (mirror) ctx.fill(x + w - len, y, x + w, y + 1, col);
            else ctx.fill(x, y, x + len, y + 1, col);
        }
    }

    /** Test hook: Duration Bar's fill (0-1) for one of your active effects, or -1 if you don't have it. */
    public float barForTest(net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect) {
        if (mc.player == null) return -1;
        MobEffectInstance e = mc.player.getEffect(effect);
        return e == null ? -1 : remaining(e);
    }

    private static void line(GuiGraphics ctx, net.minecraft.client.gui.Font tr, String text, boolean smooth, boolean mirror,
                             int left, int right, int y, int color) {
        var t = HudDraw.styled(text, smooth);
        net.evadeclient.hud.HudDraw.shadowed(ctx, tr, t, mirror ? right - tr.width(t) : left, y, color);
    }

    /** Test hook: the lines this widget would show right now, as "name|time", in order. */
    public List<String> rowsForTest() {
        List<String> out = new ArrayList<>();
        for (Row r : rows(true)) out.add(r.name + "|" + r.time);
        return out;
    }
}
