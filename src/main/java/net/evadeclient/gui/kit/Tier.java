package net.evadeclient.gui.kit;

import net.minecraft.client.MinecraftClient;

/**
 * Responsive tiers: one answer to "how much room is there?" that every screen (title, hub, panels, HUD editor, HUD)
 * reads, computed from the window's width in design px (dp: 2 device px each, so a 1080p window is 960 dp wide).
 * <ul>
 *   <li>{@link #COMPACT} below 640 dp (an 854×480 or 1280×720 window): drop descriptions into tooltips, labels next to
 *       icons, secondary columns; one column grids; text roles one step up (see {@code UiFont.floorRole}).</li>
 *   <li>{@link #REGULAR} from 640 dp (1366×768, 1920×1080).</li>
 *   <li>{@link #WIDE} from 1280 dp (2560 device px and up: 1440p, 4K): extra columns and side panels.</li>
 * </ul>
 * Components declare what they drop per tier with {@link #atLeast}: {@code ListRow} hides its inline description at
 * COMPACT (the tooltip still has it), {@code Surface.header} its subtitle. {@link #current()} is cached per window size
 * (free to call every frame). The kit's responsive gametest renders a matrix of window sizes and GUI scales and
 * fails on a truncated headline, partly overlapping controls, or a broken glyph stem.
 */
public enum Tier {
    COMPACT, REGULAR, WIDE;

    /** Tier boundaries in design px. */
    public static final int REGULAR_FROM = 640, WIDE_FROM = 1280;

    private static int cachedFb = -1;
    private static Tier cached = REGULAR;
    /** Tests: pin a tier (null = from the window). */
    public static Tier forced;

    /** The tier for a width in design px. */
    public static Tier of(float widthDp) {
        return widthDp < REGULAR_FROM ? COMPACT : widthDp < WIDE_FROM ? REGULAR : WIDE;
    }

    /** The tier of the game window now. */
    public static Tier current() {
        if (forced != null) return forced;
        var mc = MinecraftClient.getInstance();
        if (mc == null || mc.getWindow() == null) return REGULAR;
        int fb = mc.getWindow().getFramebufferWidth();
        if (fb != cachedFb) { cachedFb = fb; cached = of(fb / 2f); }
        return cached;
    }

    /** Whether this tier is {@code t} or roomier. */
    public boolean atLeast(Tier t) { return ordinal() >= t.ordinal(); }

    /** Whether the window is COMPACT now. */
    public static boolean compact() { return current() == COMPACT; }
}
