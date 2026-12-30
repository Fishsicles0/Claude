package net.evadeclient.module.visuals;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;

/**
 * Restyles, shrinks, moves, trims or hides the boss health bars at the top of the screen. Vanilla still lays them out;
 * {@code BossBarHudMixin} scales them around the top centre, moves them down by Y Offset, stops after Max Bars and
 * leaves out the bar or the name for Mode.
 */
public class BossBar extends Module {
    /** Vanilla's layout (GUI pixels): the first bar's top, the step to the next one and a bar's height. */
    private static final int FIRST_Y = 12, STEP = 19, BAR_H = 5;

    public final BooleanSetting hide = add(new BooleanSetting("Hide", false)
            .describe("Hides boss bars completely."));
    public final NumberSetting scale = add(new NumberSetting("Scale", 0.8, 0.5, 1.5, 0.05)
            .describe("How big the boss bars are drawn (1 = vanilla size)."));
    public final NumberSetting yOffset = add(new NumberSetting("Y Offset", 0, 0, 100, 1)
            .describe("Move the boss bars down from the top of the screen."));
    public final NumberSetting maxBars = add(new NumberSetting("Max Bars", 6, 1, 6, 1)
            .describe("The most boss bars shown at once. Vanilla also stops at a third of the screen."));
    public final ModeSetting mode = add(new ModeSetting("Mode", "Full", "Full", "Bar Only", "Text Only")
            .describe("Show each bar with the boss’s name, just the bar, or just the name."));

    public final ModeSetting style = add(new ModeSetting("Style", "Evade", "Evade", "Vanilla")
            .describe("Evade: a slim bar on a dark plate that adapts to the sky, with the percentage. Vanilla: the game’s own bars."));
    public final ModeSetting background = add(new ModeSetting("Plate", "Adaptive", "Adaptive", "Solid", "Off")
            .describe("The plate behind the Evade style: follows the brightness behind it, stays the same, or none."));

    /** Bar colours: the server's seven, softened so none of them glows on the dark plate. */
    private static final int[] COLORS = {0xFFE879B9, 0xFF5B9BF5, 0xFFE5484D, 0xFF4CC38A, 0xFFE9C46A, 0xFF9B7BEA, 0xFFE4E6EC};
    private final net.evadeclient.hud.PlateLight light = new net.evadeclient.hud.PlateLight();
    /** The last percentage of each bar as text, so a steady bar allocates nothing. */
    private static final net.minecraft.network.chat.Component[] PERCENT = new net.minecraft.network.chat.Component[101];
    private static int percentRaster;

    /** Draws one bar in Evade's style (its name is drawn by {@link #drawName}); (x, y) is vanilla's 182 x 5 bar. */
    public void drawBar(net.minecraft.client.gui.GuiGraphics ctx, int x, int y, net.minecraft.world.BossEvent bar) {
        boolean text = !mode.is("Bar Only"), line = !mode.is("Text Only");
        net.evadeclient.render.ui.UiShape.legacyScope(true);
        try {
            int x1 = x - 6, x2 = x + 188, y1 = text ? y - 11 : y - 2, y2 = line ? y + 7 : y + 1;
            if (!background.is("Off")) {
                if (background.is("Adaptive")) {
                    float s = scale.getFloat(), gw = ctx.guiWidth(), gh = ctx.guiHeight(), dy = yOffset.getInt();
                    light.follow(0.5f + (x1 - gw / 2f) * s / gw, (dy + y1 * s) / gh, 0.5f + (x2 - gw / 2f) * s / gw, (dy + y2 * s) / gh);
                } else light.off();
                Theme.hudStyle = "Obsidian";
                Theme.hudLight = light.value();
                net.evadeclient.hud.HudDraw.panel(ctx, x1, y1, x2 - x1, y2 - y1, false);
            }
            float f = Math.max(0f, Math.min(1f, bar.getProgress()));
            if (line) {
                int by = y + 1, c = COLORS[bar.getColor().ordinal() % COLORS.length];
                Theme.round(ctx, x, by, x + 182, by + 3, Theme.alpha(0xFFFFFFFF, 0.14f), 1);
                int w = Math.round(182 * f);
                if (w > 0) Theme.round(ctx, x, by, x + w, by + 3, c, 1);
                int notches = switch (bar.getOverlay()) {
                    case NOTCHED_6 -> 6;
                    case NOTCHED_10 -> 10;
                    case NOTCHED_12 -> 12;
                    case NOTCHED_20 -> 20;
                    default -> 0;
                };
                for (int i = 1; i < notches; i++) {
                    int nx = x + Math.round(182f * i / notches);
                    Theme.fill(ctx, nx, by, nx + 1, by + 3, Tokens.OBSIDIAN[3]);
                }
            }
            if (text) {
                var p = percent(ctx, Math.round(f * 100));
                net.evadeclient.hud.HudDraw.text(ctx, mc.font, p, x + 182 - mc.font.width(p), y - 8, Tokens.OBSIDIAN[13], background.is("Off"));
            }
        } finally {
            Theme.hudStyle = "Evade";
            Theme.hudLight = -1f;
            net.evadeclient.render.ui.UiShape.legacyScope(false);
        }
    }

    private static net.minecraft.network.chat.Component percent(net.minecraft.client.gui.GuiGraphics ctx, int p) {
        int g = net.evadeclient.module.HudElementModule.smoothQuarters(ctx);
        if (g != percentRaster) { percentRaster = g; java.util.Arrays.fill(PERCENT, null); }
        if (PERCENT[p] == null) PERCENT[p] = net.minecraft.network.chat.Component.literal(p + "%")
                .setStyle(net.evadeclient.module.HudElementModule.hudMono(ctx));
        return PERCENT[p];
    }

    private net.minecraft.network.chat.Component nameOf, nameText;
    private int nameRaster;

    /** The boss's name at the plate's left edge, in the smooth font (the server's own colours and icons stay). */
    public void drawName(net.minecraft.client.gui.GuiGraphics ctx, net.minecraft.network.chat.Component name, int y) {
        int g = net.evadeclient.module.HudElementModule.smoothQuarters(ctx);
        if (nameText == null || g != nameRaster || !name.equals(nameOf)) {
            nameOf = name;
            nameRaster = g;
            nameText = net.minecraft.network.chat.Component.empty()
                    .setStyle(net.evadeclient.module.HudElementModule.hudFont(ctx)).append(name);
        }
        int x = ctx.guiWidth() / 2 - 91;
        // A long name shrinks to leave room for the percentage.
        int w = mc.font.width(nameText);
        float s = Math.min(1f, 154f / Math.max(1, w));
        ctx.pose().pushMatrix();
        ctx.pose().translate(x, y + 1 + 4 * (1 - s));
        ctx.pose().scale(s, s);
        net.evadeclient.hud.HudDraw.text(ctx, mc.font, nameText, 0, 0, Theme.HUD_TEXT, background.is("Off"));
        ctx.pose().popMatrix();
    }

    public boolean evadeStyle() { return style.is("Evade"); }

    public BossBar() {
        super("Boss Bar", "Slim boss bars with the percentage. Shrink, move, trim or hide them.", Category.VISUALS);
        setEnabled(true);
    }

    public static BossBar active() {
        if (EvadeClient.modules == null) return null;
        BossBar b = EvadeClient.modules.get(BossBar.class);
        return b != null && b.isEnabled() ? b : null;
    }

    /**
     * How many of {@code total} boss bars are drawn on a {@code guiHeight}-tall screen: vanilla's walk (a bar every
     * 19 GUI pixels from y 12, stopping once the next would start past a third of the screen), capped by Max Bars.
     */
    public static int shownBars(int total, int guiHeight) {
        if (total <= 0) return 0;
        BossBar b = active();
        if (b != null && b.hide.get()) return 0;
        int max = b == null ? Integer.MAX_VALUE : b.maxBars.getInt();
        int limit = guiHeight / 3, y = FIRST_Y, drawn = 0;
        while (drawn < total) {
            drawn++;
            y += STEP;
            if (drawn >= max || y >= limit) break;
        }
        return drawn;
    }

    /**
     * How far down (GUI pixels) the boss bars reach with this module's settings: the bottom of the last bar (of the
     * last name, in Text Only) for {@code total} bars on a {@code guiHeight}-tall screen; 0 when none are drawn.
     * Follows Scale, Y Offset, Max Bars and Mode, so top-centre HUD widgets can sit just below the bars.
     */
    public static int bottomGui(int total, int guiHeight) {
        int drawn = shownBars(total, guiHeight);
        if (drawn == 0) return 0;
        BossBar b = active();
        int lastY = FIRST_Y + (drawn - 1) * STEP;
        // A name is drawn 9 pixels above its bar and is 9 tall, so in Text Only the last name ends where its bar would start.
        int bottom = b != null && b.mode.is("Text Only") ? lastY : lastY + BAR_H;
        if (b != null && b.evadeStyle()) bottom += b.mode.is("Text Only") ? 1 : 2; // the plate's edge
        float s = b == null ? 1f : b.scale.getFloat();
        int dy = b == null ? 0 : b.yOffset.getInt();
        return (int) Math.ceil(dy + bottom * s);
    }
}
