package net.evadeclient.module;

import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.UiFont;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import java.util.Map;

/**
 * A module that draws a box on screen. It can be dragged and scaled in the HUD editor,
 * and its position and scale are saved with the config.
 *
 * <p>Positions are in HUD units (see {@code Hud.scale()}). A negative coordinate is anchored to the right/bottom
 * edge ({@code -1} is flush with it), {@link #CENTER} as x keeps the element centred horizontally, and every
 * position is clamped onto the screen when it is resolved, so no window size or GUI scale can lose an element.
 */
public abstract class HudElementModule extends Module {
    /** x of an element centred horizontally on the screen. {@link #moveTo} never produces it by accident. */
    public static final int CENTER = Integer.MIN_VALUE;

    /** Position in scaled GUI pixels. Negative values are anchored to the right/bottom edge; see {@link #CENTER}. */
    public int x, y;
    /** Where the element sits in a fresh install (what {@link #resetPosition} goes back to). */
    public final int defaultX, defaultY;
    /**
     * The in-game layout pass ({@link net.evadeclient.hud.HudFlow}): a render offset that keeps this widget inside
     * the safe margin and clear of the widgets before it, and a minimum panel width shared with the widgets stacked
     * in its column. Render-only: stored positions, {@link #resolveX} and the HUD editor are unaffected. Zero outside
     * the HUD's own draw.
     */
    public int layoutDx, layoutDy, layoutMinWidth;
    /** The last computed layout offsets, reused between layout runs (HudFlow recomputes at most every 50 ms). */
    public int flowDx, flowDy;
    /**
     * Join Stacked Widgets (HudFlow, render only, HUD units): how far this widget's panel reaches up and down to meet
     * its neighbours in a joined column, and, on the column's top widget, the whole column's height (its one shadow).
     */
    public int joinUp, joinDown, joinColumn;
    /** The content width before {@link #layoutMinWidth} was applied (the layout pass groups by it). */
    public int naturalWidth;

    /** Unscaled size of the content, set by {@link #render}. */
    protected int width = 20, height = 10;
    /**
     * Set by {@link #render} when it drew nothing this frame (no effects, no cooldowns, nothing equipped), so
     * elements stacked on this one at their default spots close the gap. Preview renders always count as shown.
     */
    protected boolean empty;

    public final NumberSetting scale = add(new NumberSetting("Scale", 1.0, 0.5, 2.5, 0.05)
            .describe("How big the widget is drawn. You can also scroll over it in the HUD editor to resize it."));
    public final BooleanSetting background = add(new BooleanSetting("Background", defaultBackground())
            .describe("Draws a panel behind the widget so it stays readable on bright scenes."));
    public final ModeSetting backgroundStyle =
            add(new ModeSetting("Background Style", "Obsidian", "Obsidian", "Evade", "Solid", "Glass", "Outline")
                    .describe("Look of the panel: Obsidian (calm dark plate), Evade (with a red top edge), Solid, Glass (frosted) or Outline (border only)."));
    public final NumberSetting opacity = add(new NumberSetting("Background Opacity", 100, 10, 100, 5)
            .describe("How see-through the panel is. Lower lets more of the game show through."));
    public final BooleanSetting hideInMenus = add(new BooleanSetting("Hide In Menus", false)
            .describe("Hides it while a menu or inventory is open. Chat doesn’t count."));
    public final BooleanSetting combatOnly = add(new BooleanSetting("Only In Combat", false)
            .describe("Shows it only during a fight: for 8 seconds after you hit something or take damage."));
    public final net.evadeclient.setting.ModeSetting onlyWhile = add(new net.evadeclient.setting.ModeSetting("Only While", "Always",
            "Always", "Holding A Weapon", "Holding A Bow", "Holding Blocks", "Sneaking", "Flying Or Gliding", "Underwater", "On A Server")
            .describe("Shows it only at the moment it matters, like the arrow count only with a bow out. The HUD editor always shows it."));
    public final BooleanSetting smoothFont = add(new BooleanSetting("Smooth Font", true)
            .describe("Draw this widget’s text in Evade’s smooth font instead of the pixel font."));
    /** Locked in the HUD editor: it can't be dragged, nudged or resized there until unlocked (L). Saved, never shown. */
    public final BooleanSetting locked = add(new BooleanSetting("Locked", false).hidden());
    /**
     * The HUD editor stack this widget belongs to ("" for none): widgets in one stack move together and sit one under
     * another (see {@link net.evadeclient.hud.HudStacks}). Saved, never shown.
     */
    public final net.evadeclient.setting.StringSetting stack =
            add(new net.evadeclient.setting.StringSetting("Stack", "", "").maxLength(16).hidden());
    /** Place in its stack, top first. Saved, never shown. */
    public final NumberSetting stackOrder = add(new NumberSetting("Stack Order", 0, 0, 999, 1).hidden());

    /**
     * The smooth (Inter) HUD font at one fixed raster (4 device pixels per unit). Widgets no longer draw with it:
     * they use {@link #smoothStyle()}, rasterised for the scale they are drawn at. Kept for callers without a matrix.
     */
    public static final Style UI_FONT = Style.EMPTY
            .withFont(new net.minecraft.network.chat.FontDescription.Resource(net.minecraft.resources.Identifier.fromNamespaceAndPath("evade", "ui")));

    /** The smooth font for the element being drawn (set around {@link #render} by {@link #renderScaled}). */
    private static Style currentSmooth;

    /**
     * Test hook: while non-null, every element records the background style it was drawn with (name to style),
     * right after {@link Theme#hudStyle} is set for it. Null (the default) costs nothing.
     */
    public static Map<String, String> STYLE_PROBE;

    /**
     * Whether Background starts on for this element. Read once, while the setting is created (before subclass
     * fields exist), so overrides must return a constant.
     */
    protected boolean defaultBackground() { return true; }

    /**
     * Raster of the smooth HUD font for text drawn under {@code ctx}'s current matrix: the device pixels one unit
     * covers there (GUI scale x HUD scale x element scale), rounded and clamped to 1..6. Inter in
     * {@code UiFont.style(BODY, g)} is then rasterised 1:1, so a scaled Smooth Font widget stays as sharp as an
     * unscaled one. Render thread only.
     */
    public static int smoothRaster(GuiGraphics ctx) {
        return Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, Math.round(Theme.deviceScale(ctx))));
    }

    /** The smooth HUD font for text drawn under {@code ctx}'s current matrix (see {@link #smoothRaster}). */
    public static Style hudFont(GuiGraphics ctx) {
        return UiFont.style(UiFont.Role.BODY, smoothRaster(ctx));
    }

    /** The smooth font for the widget being drawn right now, or {@link #UI_FONT} outside a widget's render. */
    public static Style smoothStyle() {
        return currentSmooth != null ? currentSmooth : UI_FONT;
    }

    protected HudElementModule(String name, String description, int defaultX, int defaultY) {
        this(name, description, Category.HUD, defaultX, defaultY);
    }

    protected HudElementModule(String name, String description, Category category, int defaultX, int defaultY) {
        super(name, description, category);
        this.x = this.defaultX = defaultX;
        this.y = this.defaultY = defaultY;
        setVisible(false);
    }

    /**
     * A subclass that declares a setting the base class already has (e.g. its own "Smooth Font") gets the shared
     * one back, so a module never holds two settings with one name (configs and the menu key them by name).
     */
    @Override
    @SuppressWarnings("unchecked")
    protected <S extends Setting<?>> S add(S setting) {
        for (Setting<?> s : getSettings())
            if (s.getName().equals(setting.getName()) && s.getClass() == setting.getClass()) return (S) s;
        return super.add(setting);
    }

    /**
     * Draw the element with its top-left corner at (left, top), in unscaled units.
     * Set {@link #width}/{@link #height} so dragging and anchoring work.
     *
     * @param preview true in the HUD editor: draw sample content if there's nothing to show.
     */
    public abstract void render(GuiGraphics ctx, int left, int top, boolean preview);

    /** Renders at the stored position with this element's scale and background style applied. */
    public void renderScaled(GuiGraphics ctx, int screenW, int screenH, boolean preview) {
        float s = scale.getFloat();
        int left = resolveX(screenW), top = resolveY(screenH);
        ctx.pose().pushMatrix();
        ctx.pose().translate(left + layoutDx, top + layoutDy);
        ctx.pose().scale(s, s);
        Theme.hudStyle = backgroundStyle.get();
        Theme.hudOpacity = opacity.getFloat() / 100f;
        if (STYLE_PROBE != null) STYLE_PROBE.put(getName(), Theme.hudStyle);
        Style outerSmooth = currentSmooth;
        currentSmooth = smoothFont.get() ? hudFont(ctx) : null;
        empty = false;
        try {
            render(ctx, 0, 0, preview);
        } finally {
            currentSmooth = outerSmooth;
            if (preview) empty = false;
            Theme.hudStyle = "Evade";
            Theme.hudOpacity = 1f;
            ctx.pose().popMatrix();
        }
    }

    /**
     * Draws the widget for the menu's live preview with its top-left at (x, y) and an extra {@code fit} factor on
     * top of its own Scale, with its own background style and font, exactly as it looks in game. Returns false if
     * it could not be drawn here (some widgets need a world).
     */
    /** The size the widget had in its last {@link #renderPreview} (unscaled), so the preview can centre it. */
    public int previewW = 20, previewH = 10;

    public boolean renderPreview(GuiGraphics ctx, float x, float y, float fit) {
        float s = scale.getFloat() * fit;
        // On its own here: the width it shares with a column of widgets in game (HudFlow) doesn't apply.
        int keepMin = layoutMinWidth, keepW = width, keepH = height;
        layoutMinWidth = 0;
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, y);
        ctx.pose().scale(s, s);
        Theme.hudStyle = backgroundStyle.get();
        Theme.hudOpacity = opacity.getFloat() / 100f;
        Style outerSmooth = currentSmooth;
        currentSmooth = smoothFont.get() ? hudFont(ctx) : null;
        boolean menuText = net.evadeclient.util.UiFont.menuText;
        net.evadeclient.util.UiFont.menuText = false; // the widget's own colours, as in game
        try {
            render(ctx, 0, 0, true);
            return true;
        } catch (RuntimeException e) {
            return false;
        } finally {
            layoutMinWidth = keepMin;
            previewW = width;
            previewH = height;
            width = keepW;
            height = keepH;
            currentSmooth = outerSmooth;
            net.evadeclient.util.UiFont.menuText = menuText;
            empty = false;
            Theme.hudStyle = "Evade";
            Theme.hudOpacity = 1f;
            ctx.pose().popMatrix();
        }
    }

    /** Visibility rules: hidden while a menu is open (chat excepted), or shown only around a fight. */
    public boolean shouldShow() {
        var screen = mc.screen;
        if (hideInMenus.get() && screen != null && !(screen instanceof net.minecraft.client.gui.screens.ChatScreen)) return false;
        if (combatOnly.get() && !net.evadeclient.util.Combat.active()) return false;
        return whileOk(onlyWhile.get());
    }

    /** Only While: whether its moment is now (no player: shown, as in the title screen previews). */
    private boolean whileOk(String when) {
        if ("Always".equals(when)) return true;
        var p = mc.player;
        if (p == null) return true;
        var hand = p.getMainHandItem();
        return switch (when) {
            case "Holding A Weapon" -> hand.has(net.minecraft.core.component.DataComponents.WEAPON);
            case "Holding A Bow" -> hand.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem
                    || p.getOffhandItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
            case "Holding Blocks" -> hand.getItem() instanceof net.minecraft.world.item.BlockItem
                    || p.getOffhandItem().getItem() instanceof net.minecraft.world.item.BlockItem;
            case "Sneaking" -> p.isShiftKeyDown();
            case "Flying Or Gliding" -> p.getAbilities().flying || p.isFallFlying();
            case "Underwater" -> p.isUnderWater();
            case "On A Server" -> !mc.isLocalServer() && mc.getCurrentServer() != null;
            default -> true;
        };
    }

    /**
     * Whether the element is on screen right now: enabled, allowed by its visibility rules (the HUD editor counts
     * as in game) and not empty the last time it was drawn.
     */
    public boolean isShowing() {
        if (!isEnabled() || empty) return false;
        return mc.screen instanceof net.evadeclient.gui.HudEditorScreen || shouldShow();
    }

    /** Whether the element is still where a fresh install puts it (never dragged, or reset). */
    public boolean atDefaultSpot() { return x == defaultX && y == defaultY; }

    /** Put the element back where a fresh install puts it. */
    public void resetPosition() {
        x = defaultX;
        y = defaultY;
    }

    /** {@link #styled} results kept between frames (created on first use; cleared when the font changes). */
    private java.util.Map<String, net.minecraft.network.chat.MutableComponent> styledCache;
    private Style styledCacheFont;

    /**
     * Text in this element's font: the smooth HUD font while Smooth Font is on, else the pixel font. The same string
     * gives back the same Text from frame to frame, so the game doesn't lay its characters out again (bidirectional
     * reordering included) every frame for labels that rarely change. Don't modify the result.
     */
    protected net.minecraft.network.chat.MutableComponent styled(String s) {
        Style font = smoothFont.get() ? smoothStyle() : null;
        if (styledCache == null) styledCache = new java.util.HashMap<>();
        if (!java.util.Objects.equals(font, styledCacheFont) || styledCache.size() >= 64) {
            styledCache.clear();
            styledCacheFont = font;
        }
        net.minecraft.network.chat.MutableComponent t = styledCache.get(s);
        if (t == null) {
            t = net.evadeclient.hud.HudDraw.styled(s, font != null);
            styledCache.put(s, t);
        }
        return t;
    }

    public int scaledWidth() { return Math.round(width * scale.getFloat()); }
    public int scaledHeight() { return Math.round(height * scale.getFloat()); }

    /** Left edge on a {@code screenW}-wide HUD, kept on screen. */
    public int resolveX(int screenW) {
        int w = scaledWidth();
        int raw = x == CENTER ? (screenW - w) / 2 : x < 0 ? screenW + x + 1 - w : x;
        return clampX(raw, screenW);
    }

    /** Top edge on a {@code screenH}-tall HUD, kept on screen. */
    public int resolveY(int screenH) {
        int raw = y < 0 ? screenH + y + 1 - scaledHeight() : y;
        return clampY(raw, screenH);
    }

    /** {@code left} moved just far enough that the element is on a {@code screenW}-wide screen (left edge wins). */
    protected int clampX(int left, int screenW) {
        return Math.max(0, Math.min(Math.max(0, screenW - scaledWidth()), left));
    }

    /** {@code top} moved just far enough that the element is on a {@code screenH}-tall screen (top edge wins). */
    protected int clampY(int top, int screenH) {
        return Math.max(0, Math.min(Math.max(0, screenH - scaledHeight()), top));
    }

    /**
     * Top edge for this element stacked just above {@code below} (2 units apart), for elements that share a column
     * at their default spots: when {@code below} grows or empties, this one follows. Returns {@link Integer#MIN_VALUE}
     * when {@code below} is off, empty or has been moved, so the caller falls back to its own position.
     */
    protected int stackedAbove(HudElementModule below, int screenH) {
        if (below == null || below == this || !below.atDefaultSpot() || !below.isShowing()) return Integer.MIN_VALUE;
        return clampY(below.resolveY(screenH) - 2 - scaledHeight(), screenH);
    }

    /** Store the position anchored to whichever screen edge it is closest to. */
    public void moveTo(int left, int top, int screenW, int screenH) {
        moveTo(left, top, screenW, screenH, false);
    }

    /**
     * Store the position anchored to whichever screen edge it is closest to; {@code centreX} keeps the element
     * centred horizontally instead (the HUD editor passes it when the element is snapped to the centre line), so
     * it stays centred at every window size.
     */
    public void moveTo(int left, int top, int screenW, int screenH, boolean centreX) {
        int w = scaledWidth(), h = scaledHeight();
        left = Math.max(0, Math.min(screenW - w, left));
        top = Math.max(0, Math.min(screenH - h, top));
        // Right/bottom anchoring is stored as -(gap + 1) so a flush edge (gap 0) is -1, never 0.
        x = centreX ? CENTER : left + w / 2 > screenW / 2 ? -(screenW - left - w) - 1 : left;
        y = top + h / 2 > screenH / 2 ? -(screenH - top - h) - 1 : top;
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
}
