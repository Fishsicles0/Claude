package net.evadeclient.module.hud;

import net.evadeclient.api.ApiWidgets;
import net.evadeclient.api.ApiWidgets.Meter;
import net.evadeclient.gui.Motion;
import net.evadeclient.hud.Hud;
import net.evadeclient.hud.HudDraw;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Energy Bar: the class energy a server shares ({@code meter.set}), over the hotbar where the eyes already are. The bar
 * is cut at what abilities cost: the part that already pays for one is bright, the rest is dimmer, and reaching a mark
 * lights the bar up for a moment. Nothing on servers that don't send any.
 */
public class EnergyBarHud extends HudElementModule {
    private static final int BAR = 5, ICON = 16;
    private static final long FLASH_MS = 450;
    private static final List<Meter> SAMPLE = List.of(new Meter("sample", "Bard Energy", 64, 100, 0, 0, 0xFFFFC828, List.of(30.0, 45.0)));

    public final NumberSetting barWidth = add(new NumberSetting("Bar Width", 130, 60, 240, 5).describe("How long the bar is."));
    public final BooleanSetting showMarks = add(new BooleanSetting("Ability Marks", true)
            .describe("Marks what abilities cost, on servers that say so, and lights the bar up when you can use one."));

    /** Per meter: how many marks were reached when last drawn, and when the last one was. */
    private record Reached(int marks, long at) {}

    private final Map<String, Reached> reached = new HashMap<>();

    public EnergyBarHud() {
        super("Energy Bar", "Your class’s energy, such as a Bard’s, on servers that share it.", CENTER, -74);
        setEnabled(true);
    }

    /** At its default spot it stays above the hearts and the game's own messages there, whatever the GUI scale. */
    @Override
    public int resolveY(int screenH) {
        if (!atDefaultSpot()) return super.resolveY(screenH);
        return clampY(screenH - (int) Math.ceil((-defaultY - 1) / Math.min(1f, Hud.scale())) - scaledHeight(), screenH);
    }

    @Override
    protected void onWorldLeft() { reached.clear(); }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        List<Meter> list = ApiWidgets.meters();
        if (list.isEmpty() && preview) list = SAMPLE;
        if (list.isEmpty()) {
            empty = true;
            reached.clear();
            return;
        }
        boolean small = compact.get();
        int pad = small ? 3 : 4, row = small ? Math.max(8, BAR) : 8 + 2 + BAR, w = barWidth.getInt();
        int numW = 0;
        for (Meter m : list) {
            numW = Math.max(numW, mc.font.width(styledNum(String.valueOf((long) m.max()))));
            if (!small) w = Math.max(w, mc.font.width(styled(m.label())) + 8 + numW);
        }
        boolean icons = false;
        for (Meter m : list) icons |= icon(m) != null;
        int side = icons ? (small ? (int) Math.ceil(TeamHud.iconSize(ctx)) : ICON) + 5 : 0;
        width = pad * 2 + side + w + (small ? 5 + numW : 0);
        height = pad * 2 + list.size() * (row + 3) - 3 - (small ? 0 : 1);
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);
        long now = System.currentTimeMillis();
        int y = top + pad - (small ? 0 : 1), x = left + pad + side;
        for (Meter m : list) {
            double value = m.now(now);
            int n = 0;
            for (double k : m.marks()) if (value >= k) n++;
            boolean full = value >= m.max();
            if (full) n++;
            Reached before = reached.get(m.id());
            if (before == null || before.marks != n) reached.put(m.id(), before = new Reached(n, before != null && n > before.marks ? now : 0));
            float flash = showMarks.get() && Motion.level() != Motion.Level.OFF ? Math.max(0f, 1f - (now - before.at) / (float) FLASH_MS) : 0f;
            boolean ready = n > 0 || m.marks().isEmpty();
            int color = m.color() | 0xFF000000;
            Component num = styledNum(String.valueOf((long) value));
            int right = left + width - pad;
            ItemStack icon = icon(m);
            float is = small ? TeamHud.iconSize(ctx) : ICON;
            if (icon != null) TeamHud.icon(ctx, icon, left + pad, y + (row - is) / 2f, is);
            if (!small) HudDraw.shadowed(ctx, mc.font, styled(m.label()), x, y, Theme.HUD_TEXT);
            HudDraw.shadowed(ctx, mc.font, num, right - mc.font.width(num), y, ready ? Theme.lerpColor(color, 0xFFFFFFFF, 0.25f + 0.75f * flash) : Tokens.OBSIDIAN[13]);
            bar(ctx, m, value, x, small ? y + (8 - BAR) / 2 : y + 10, w, color, flash);
            y += row + 3;
        }
    }

    /** The class a meter belongs to, from the first word of its label ("Bard Energy"); null for any other meter. */
    private static ItemStack icon(Meter m) {
        int at = m.label().indexOf(' ');
        return TeamHud.classIcon(at < 0 ? m.label() : m.label().substring(0, at));
    }

    private void bar(GuiGraphics ctx, Meter m, double value, int x, int y, int w, int color, float flash) {
        boolean marks = showMarks.get() && !m.marks().isEmpty();
        double paid = value; // up to the highest mark reached
        if (marks && value < m.max()) {
            paid = 0;
            for (double k : m.marks()) if (value >= k) paid = k;
        }
        Theme.round(ctx, x, y, x + w, y + BAR, 0x99000000, 2);
        int end = x + (int) Math.round(w * value / m.max()), bright = x + (int) Math.round(w * paid / m.max());
        if (end > bright) Theme.round(ctx, x, y, end, y + BAR, Theme.alpha(color, 0.45f), 2);
        if (bright > x) Theme.round(ctx, x, y, bright, y + BAR, Theme.lerpColor(color, 0xFFFFFFFF, 0.7f * flash), 2, bright < end ? Theme.TL | Theme.BL : Theme.TL | Theme.BL | Theme.TR | Theme.BR);
        // A thin light edge along the filled part, stronger while it flashes.
        if (end > x + 2) Theme.fill(ctx, x + 1, y, end - 1, y + 1, Theme.alpha(0xFFFFFFFF, 0.28f + 0.4f * flash));
        if (!marks) return;
        for (double k : m.marks()) {
            int at = x + (int) Math.round(w * k / m.max());
            Theme.fill(ctx, at, y, at + 1, y + BAR, value >= k ? 0xB3000000 : 0x8CFFFFFF);
        }
    }
}
