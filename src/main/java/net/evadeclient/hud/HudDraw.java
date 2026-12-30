package net.evadeclient.hud;

import net.evadeclient.module.HudElementModule;
import net.evadeclient.util.ColorUtil;
import net.evadeclient.util.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Small drawing helpers shared by the HUD elements. */
public final class HudDraw {
    public static final EquipmentSlot[] ARMOR_TOP_DOWN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private HudDraw() {}

    // ---- panels ----------------------------------------------------------------------------------------

    /** A widget's background panel in its Background Style ({@link Theme#hudStyle}), with the Evade accent edge. */
    public static void panel(GuiGraphics ctx, int x, int y, int w, int h) {
        panel(ctx, x, y, w, h, true);
    }

    /**
     * A widget's background panel in its Background Style ({@link Theme#hudStyle}) and opacity
     * ({@link Theme#hudOpacity}): a soft drop shadow, then the body (see {@link #panelBody}). {@code accentEdge}
     * gives the Evade style its accent top edge; sub-panels inside a widget (Keystrokes' keys) leave it off.
     */
    public static void panel(GuiGraphics ctx, int x, int y, int w, int h, boolean accentEdge) {
        panelShadow(ctx, x, y, w, h);
        panelBody(ctx, x, y, w, h, accentEdge);
    }

    /**
     * The panel's soft drop shadow alone, for widgets that draw several panels and want every shadow under every
     * body. Outline has none; it is a knockout shadow, so it never darkens the translucent body above it, and the
     * Classic theme (square corners) skips it.
     */
    public static void panelShadow(GuiGraphics ctx, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0 || "Outline".equals(Theme.hudStyle)) return;
        // Obsidian plates float on a lighter shadow than the classic Evade panel.
        float a = "Obsidian".equals(Theme.hudStyle) ? 0.28f : 0.5f;
        Theme.shadow(ctx, Theme.SH_HUD, x, y, x + w, y + h, Theme.alpha(0xFF000000, a * Theme.hudOpacity));
    }

    /**
     * The panel's body alone, with anti-aliased corners of radius {@link Theme#R_HUD}:
     * <ul>
     *   <li>Evade: the dark glass fill and, with {@code accentEdge}, an accent top edge that is brightest in the
     *       middle and fades out before the rounded corners.</li>
     *   <li>Solid: an opaque card fill.</li>
     *   <li>Glass: a light frosted fill, a faint white rim and a 1 px highlight just inside the top edge.</li>
     *   <li>Outline: a 1 px accent border only.</li>
     * </ul>
     */
    public static void panelBody(GuiGraphics ctx, int x, int y, int w, int h, boolean accentEdge) {
        if (w <= 0 || h <= 0) return;
        float o = Theme.hudOpacity;
        int x2 = x + w, y2 = y + h, r = Theme.hudRadius;
        switch (Theme.hudStyle) {
            case "Solid" -> Theme.round(ctx, x, y, x2, y2, Theme.hudFill(), r);
            case "Obsidian" -> {
                Theme.round(ctx, x, y, x2, y2, Theme.hudFill(), r);
                obsidianRim(ctx, x, y, x2, y2, r, o);
            }
            case "Glass" -> {
                Theme.round(ctx, x, y, x2, y2, Theme.hudFill(), r);
                Theme.stroke(ctx, x, y, x2, y2, Theme.alpha(0x30FFFFFF, o), r);
                if (h > 3) Theme.fill(ctx, x + r, y + 1, x2 - r, y + 2, Theme.alpha(0x0FFFFFFF, o));
            }
            case "Outline" -> Theme.stroke(ctx, x, y, x2, y2, Theme.alpha(Theme.RED | 0xFF000000, 0.85f * o), r);
            default -> {
                Theme.round(ctx, x, y, x2, y2, Theme.hudFill(), r);
                if (accentEdge) Theme.fadeLine(ctx, x + r, y, x2 - r, Theme.alpha(Theme.RED | 0xFF000000, Math.max(0.35f, o)));
            }
        }
    }

    /** Whether panels in this Background Style can join into one (fills that meet cleanly; Glass and Outline draw rims). */
    public static boolean joinable(String style) {
        return "Evade".equals(style) || "Solid".equals(style) || "Obsidian".equals(style);
    }

    /**
     * Join Stacked Widgets: one piece of a column's shared panel. Drawn in HUD units (the widget's scale undone), so
     * neighbouring pieces meet on the same whole unit with no seam: this one reaches {@code up} units above the widget
     * and {@code down} below, square where it meets a neighbour. The column's top widget ({@code column} > 0, the
     * whole column's height) draws the one shadow and the accent edge.
     */
    public static void joinedPanel(GuiGraphics ctx, int left, int top, int width, int height, float scale, int up, int down, int column) {
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(left, top);
            m.scale(1f / scale, 1f / scale);
            int w = Math.round(width * scale), h = Math.round(height * scale);
            int y1 = -up, y2 = h + down;
            float o = Theme.hudOpacity;
            if (column > 0 && !"Outline".equals(Theme.hudStyle)) panelShadow(ctx, 0, 0, w, column);
            boolean obsidian = "Obsidian".equals(Theme.hudStyle);
            int r = Theme.hudRadius;
            int corners = (up == 0 ? Theme.TL | Theme.TR : 0) | (down == 0 ? Theme.BL | Theme.BR : 0);
            Theme.round(ctx, 0, y1, w, y2, Theme.hudFill(), r, corners);
            if (up == 0) {
                if (obsidian) topRim(ctx, r, 0, w - r, o);
                else if (!"Solid".equals(Theme.hudStyle)) Theme.fadeLine(ctx, r, 0, w - r, Theme.alpha(Theme.RED | 0xFF000000, Math.max(0.35f, o)));
            }
        } finally {
            m.popMatrix();
        }
    }

    /**
     * The Obsidian plate's inner highlight: a hairline all round, faint over a bright scene (the plate's own edge is
     * plain there) and stronger in the dark, where a black plate would otherwise melt into the cave.
     */
    public static void obsidianRim(GuiGraphics ctx, int x1, int y1, int x2, int y2, int r, float opacity) {
        Theme.hairline(ctx, x1, y1, x2, y2, Theme.alpha(0xFFFFFFFF, rimAlpha() * opacity), Math.min(r, 8));
    }

    private static float rimAlpha() {
        return Theme.hudLight < 0f ? 0.08f : 0.13f - 0.06f * Math.min(1f, Theme.hudLight);
    }

    /** One device pixel of the highlight along the top only (joined columns share one outline). */
    private static void topRim(GuiGraphics ctx, int x1, int y, int x2, float opacity) {
        if (x2 <= x1) return;
        var m = ctx.pose();
        float k = Math.max(1f, Theme.deviceScale(ctx));
        m.pushMatrix();
        m.translate(0, y);
        m.scale(1f, 1f / k);
        Theme.fill(ctx, x1, 0, x2, 1, Theme.alpha(0xFFFFFFFF, rimAlpha() * opacity));
        m.popMatrix();
    }

    /**
     * Accent Bar: a slim rounded bar in the accent colour just inside the panel's edge, on the side of the screen the
     * widget is anchored to.
     */
    public static void accentBar(GuiGraphics ctx, int x, int y, int w, int h, boolean right) {
        if (h < 6 || w < 8) return;
        int in = Math.min(4, h / 4), bx = right ? x + w - 3 : x + 1;
        Theme.round(ctx, bx, y + in, bx + 2, y + h - in, Theme.alpha(Theme.RED | 0xFF000000, Math.max(0.6f, Theme.hudOpacity)), 1);
    }

    // ---- text in a widget's font ----------------------------------------------------------------------

    /**
     * {@code s} in the smooth HUD font when {@code smooth} (rasterised for the scale the current widget is drawn at,
     * see {@link HudElementModule#smoothStyle}), else plain (the pixel font).
     */
    public static MutableComponent styled(String s, boolean smooth) {
        MutableComponent t = Component.literal(s);
        return smooth ? t.setStyle(HudElementModule.smoothStyle()) : t;
    }

    /**
     * Shadowed HUD text: smooth (Evade font) text gets the spec's soft shadow, 1 device px at 35% of its alpha, since
     * a full offset shadow on Inter reads as a dark double image; the pixel font keeps the vanilla offset shadow.
     */
    public static void shadowed(GuiGraphics ctx, net.minecraft.client.gui.Font tr, Component t, int x, int y, int color) {
        boolean smooth = !java.util.Objects.equals(t.getStyle().getFont(), net.minecraft.network.chat.Style.EMPTY.getFont());
        if (!smooth) { ctx.drawString(tr, t, x, y, color); return; }
        float px = 1f / Math.max(1f, Theme.deviceScale(ctx));
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(px, px);
        ctx.drawString(tr, t.copy().setStyle(t.getStyle().withColor((net.minecraft.network.chat.TextColor) null)), x, y,
                Theme.alpha(0xFF000000, 0.35f * ((color >>> 24) / 255f)), false);
        m.popMatrix();
        text(ctx, tr, t, x, y, color, false);
    }

    private static final org.joml.Vector2f AT = new org.joml.Vector2f();

    /**
     * HUD text with its origin moved to the nearest whole device pixel (glyph atlases are sampled nearest, so half a
     * pixel off drops thin stems at 1.5 device pixels per unit).
     */
    public static void text(GuiGraphics ctx, net.minecraft.client.gui.Font tr, Component t, float x, float y, int color, boolean shadow) {
        text(ctx, tr, t.getVisualOrderText(), x, y, color, shadow);
    }

    public static void text(GuiGraphics ctx, net.minecraft.client.gui.Font tr, net.minecraft.util.FormattedCharSequence t, float x, float y, int color, boolean shadow) {
        var m = ctx.pose();
        int gs = Theme.gs();
        m.transformPosition(x, y + 7, AT); // the glyphs' baseline: at a half step of scale it isn't whole when y is
        float k = Theme.deviceScale(ctx);
        float dx = (Math.round(AT.x * gs) - AT.x * gs) / k, dy = (Math.round(AT.y * gs) - AT.y * gs) / k;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        dx += x - ix;
        dy += y - iy;
        if (Math.abs(dx) < 2e-3f && Math.abs(dy) < 2e-3f) { ctx.drawString(tr, t, ix, iy, color, shadow); return; }
        m.pushMatrix();
        m.translate(dx, dy);
        ctx.drawString(tr, t, ix, iy, color, shadow);
        m.popMatrix();
    }

    /** {@link #styled} for live numbers: JetBrains Mono, one width per digit, so a changing value never shifts. */
    public static MutableComponent num(String s, boolean smooth) {
        MutableComponent t = Component.literal(s);
        return smooth ? t.setStyle(HudElementModule.monoStyle()) : t;
    }

    /** Width of {@code s} as {@link #num} draws it. */
    public static int numWidth(String s, boolean smooth) {
        return Minecraft.getInstance().font.width(num(s, smooth));
    }

    /** Width of {@code s} in the font {@link #styled} picks. */
    public static int width(String s, boolean smooth) {
        var tr = Minecraft.getInstance().font;
        return smooth ? tr.width(styled(s, true)) : tr.width(s);
    }

    /** {@code s} cut to at most {@code maxWidth} pixels in the font {@link #styled} picks. */
    public static String trim(String s, int maxWidth, boolean smooth) {
        var tr = Minecraft.getInstance().font;
        return tr.getSplitter().plainHeadByWidth(s, Math.max(0, maxWidth), smooth ? HudElementModule.smoothStyle() : Style.EMPTY);
    }

    /** {@code t} at 3/4 size with its top-left at (x, y): the small second line of a card. */
    public static void smallNum(GuiGraphics ctx, Component t, float x, float y, int color) {
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(0.75f, 0.75f);
        if (t.getStyle().equals(HudElementModule.monoStyle())) t = Component.literal(t.getString()).setStyle(HudElementModule.hudMono(ctx));
        text(ctx, Minecraft.getInstance().font, t, 0, 0, color, false);
        m.popMatrix();
    }

    /**
     * A number at 3/4 size, centred on {@code centerX}, in the mono raster made for that size (the full-size raster
     * squeezed to 3/4 loses strokes).
     */
    public static void smallNumCentred(GuiGraphics ctx, String s, boolean smooth, float centerX, float y, int color) {
        var tr = Minecraft.getInstance().font;
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(centerX, y);
        m.scale(0.75f, 0.75f);
        MutableComponent t = Component.literal(s);
        if (smooth) t.setStyle(HudElementModule.hudMono(ctx));
        text(ctx, tr, t, -tr.width(t) / 2f, 0, color, !smooth);
        m.popMatrix();
    }

    // ---- items ------------------------------------------------------------------------------------------

    /** Item icon with vanilla durability bar and count, plus a durability % label underneath. */
    public static void itemWithDurability(GuiGraphics ctx, ItemStack stack, int x, int y, boolean percent) {
        itemWithDurability(ctx, stack, x, y, percent, false);
    }

    /** Item icon with vanilla durability bar and count, plus a durability % label underneath in the widget's font. */
    public static void itemWithDurability(GuiGraphics ctx, ItemStack stack, int x, int y, boolean percent, boolean smooth) {
        String label = null;
        Integer color = null;
        if (percent && stack.isDamageableItem() && stack.getMaxDamage() > 0) {
            float frac = durability(stack);
            label = String.valueOf(Math.round(frac * 100));
            color = ColorUtil.healthColor(frac);
        }
        itemWithDurability(ctx, stack, x, y, label, color, null, smooth);
    }

    /**
     * Item icon with vanilla's durability bar, cooldown sweep and count, plus an optional small label centred under
     * it (e.g. durability).
     *
     * @param label     drawn at 3/4 size under the icon; null (or a null {@code color}) draws none
     * @param color     the label's colour; null draws no label
     * @param countText replaces vanilla's stack count in the corner (e.g. a total across the inventory); null keeps
     *                  vanilla's (nothing for a single item). Legacy formatting codes work ("§c0" is a red 0).
     */
    public static void itemWithDurability(GuiGraphics ctx, ItemStack stack, int x, int y, @Nullable String label,
                                          @Nullable Integer color, @Nullable String countText, boolean smooth) {
        var tr = Minecraft.getInstance().font;
        ctx.renderItem(stack, x, y);
        ctx.renderItemDecorations(tr, stack, x, y, countText);
        if (label != null && color != null) smallNumCentred(ctx, label, smooth, x + 8, y + 17, color);
    }

    /** Fraction of durability left, 1 for items that can't be damaged. */
    public static float durability(ItemStack stack) {
        if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) return 1f;
        return Math.max(0f, 1f - stack.getDamageValue() / (float) stack.getMaxDamage());
    }

    /**
     * {@code text} at 3/4 size, centred on {@code centerX} with its top at {@code y}. With {@code maxWidth > 0} it
     * shrinks further when needed so it is never wider than that.
     */
    public static void smallText(GuiGraphics ctx, Component text, float centerX, float y, int color, float maxWidth) {
        var tr = Minecraft.getInstance().font;
        int w = tr.width(text);
        float s = 0.75f;
        if (maxWidth > 0 && w * s > maxWidth) s = maxWidth / Math.max(1, w);
        ctx.pose().pushMatrix();
        ctx.pose().translate(centerX - w * s / 2f, y);
        ctx.pose().scale(s, s);
        text(ctx, tr, text, 0, 0, color, true);
        ctx.pose().popMatrix();
    }

    /** Draws the four armour pieces in a row (helmet first). Returns the width used. */
    public static int armorRow(GuiGraphics ctx, LivingEntity e, int x, int y, boolean percent) {
        int dx = 0;
        for (EquipmentSlot slot : ARMOR_TOP_DOWN) {
            ItemStack s = e.getItemBySlot(slot);
            if (!s.isEmpty()) itemWithDurability(ctx, s, x + dx, y, percent);
            else Theme.round(ctx, x + dx + 3, y + 3, x + dx + 13, y + 13, 0x30FFFFFF, Theme.R_XS);
            dx += 18;
        }
        return dx;
    }

    /**
     * A progress bar as a capsule: a dark translucent track with the filled part ({@code frac} 0..1, from the left)
     * on top, both with fully rounded ends. A fill shorter than the bar is tall gets a smaller radius (a plain sliver
     * at 1 px), so it never pokes outside the track.
     */
    public static void bar(GuiGraphics ctx, int x, int y, int w, int h, float frac, int color) {
        if (w <= 0 || h <= 0) return;
        Theme.pill(ctx, x, y, x + w, y + h, 0x80000000);
        float f = Float.isNaN(frac) ? 0f : Math.max(0f, Math.min(1f, frac));
        Theme.pill(ctx, x, y, x + Math.round(w * f), y + h, color);
    }

    /** A duration in ticks: "12.5s" under a minute, "1:05" from a minute up. */
    public static String seconds(int ticks) {
        if (ticks >= 1200) {
            int s = ticks / 20;
            return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
        }
        return String.format(Locale.ROOT, "%.1fs", ticks / 20.0);
    }

    /** The time formats a timer widget can offer (see {@link #time}). */
    public static final String[] TIME_FORMATS = {"Decimal", "Whole", "Clock", "Ticks"};

    /**
     * A duration in ticks in one of {@link #TIME_FORMATS}: Decimal "12.5s" (as {@link #seconds}), Whole "13s"
     * (rounded up, so it reads 1s until it is over), Clock "0:13", Ticks "250t". Whole switches to "1:05" from a
     * minute up, like Decimal.
     */
    public static String time(int ticks, String format) {
        int t = Math.max(0, ticks);
        int whole = (t + 19) / 20;
        return switch (format) {
            case "Whole" -> whole >= 60 ? String.format(Locale.ROOT, "%d:%02d", whole / 60, whole % 60) : whole + "s";
            case "Clock" -> String.format(Locale.ROOT, "%d:%02d", whole / 60, whole % 60);
            case "Ticks" -> t + "t";
            default -> seconds(t);
        };
    }

    /** A count that fits a small label: 999, then 1.2k, 12k. */
    public static String shortCount(int n) {
        if (n < 1000) return String.valueOf(n);
        if (n < 10_000) return String.format(Locale.ROOT, "%.1fk", n / 1000.0).replace(".0k", "k");
        return (n / 1000) + "k";
    }

    // ---- screen geometry in HUD units ------------------------------------------------------------------

    /** Width of the screen in HUD units (what {@link Hud} lays elements out in). */
    public static int screenWidth() {
        var mc = Minecraft.getInstance();
        return mc.getWindow() == null ? 0 : Math.round(mc.getWindow().getGuiScaledWidth() / Hud.scale());
    }

    /** Height of the screen in HUD units. */
    public static int screenHeight() {
        var mc = Minecraft.getInstance();
        return mc.getWindow() == null ? 0 : Math.round(mc.getWindow().getGuiScaledHeight() / Hud.scale());
    }

    /**
     * How far down (HUD units) vanilla's boss bars reach right now: the bottom of the last bar drawn, 0 when there
     * are none or the Boss Bar mod hides them. Follows the Boss Bar mod's Scale, Y Offset, Max Bars and Mode and
     * vanilla's own limit of a third of the screen. Top-centre widgets at their default spots sit below this.
     */
    public static int bossBarBottom() {
        var mc = Minecraft.getInstance();
        if (mc.gui == null || mc.getWindow() == null) return 0;
        if (!(mc.gui.getBossOverlay() instanceof net.evadeclient.mixin.BossBarHudAccessor bars)) return 0;
        int n = bars.evade$getBossBars().size();
        if (n == 0) return 0;
        // The Boss Bar mod's own walk: vanilla's layout and third-of-the-screen limit, plus Scale, Y Offset,
        // Max Bars and Mode (0 when hidden).
        int bottomGui = net.evadeclient.module.visuals.BossBar.bottomGui(n, mc.getWindow().getGuiScaledHeight());
        return bottomGui == 0 ? 0 : (int) Math.ceil(bottomGui / Hud.scale());
    }
}
