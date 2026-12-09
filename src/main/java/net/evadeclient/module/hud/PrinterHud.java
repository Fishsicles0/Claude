package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.module.misc.Schematics;
import net.evadeclient.schematic.Printer;
import net.evadeclient.schematic.SchematicVerifier;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.util.Theme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The schematic printer's card: what it's doing (printing, waiting and why, off), how much of the build is done with
 * a progress bar, its speed and the time left, which way to turn for blocks that need another facing, and the block
 * it places. Shows only while the Printer setting is on and a schematic is loaded. Everything it reads is already
 * worked out by the printer and the verifier: the card itself costs nothing but drawing a few lines.
 */
public class PrinterHud extends TextHudModule {
    private final BooleanSetting showIcon = add(new BooleanSetting("Block Icon", true)
            .describe("The block the printer is placing (or needs next) on the left."));
    private final BooleanSetting showBar = add(new BooleanSetting("Progress Bar", true)
            .describe("A bar under the text with how much of the build is done."));
    private final BooleanSetting showSpeed = add(new BooleanSetting("Speed And Time Left", true)
            .describe("Blocks a second and roughly how long the rest of the build takes at that speed."));
    private final ColorSetting barColor = add(new ColorSetting("Bar Color", 0xFF3BE37A).opaque()
            .describe("Colour of the progress bar."));

    private static final int GOOD = 0xFF3BE37A, WAIT = 0xFFFFD21F, BAD = 0xFFFF4D5E, DIM = 0xFF9B9BA6;
    /** Per line: 0 normal, 1 dim, 2 good, 3 waiting, 4 bad. */
    private final List<Integer> kinds = new ArrayList<>();
    private ItemStack icon = ItemStack.EMPTY;
    private float done = -1;
    private Object seenResult;
    private int placedAtResult;

    public PrinterHud() {
        super("Printer HUD", "The schematic printer's status, progress, speed and which way to turn.", 4, 300);
        setEnabled(true);
    }

    @Override
    protected List<String> lines(boolean preview) {
        kinds.clear();
        Schematics s = Schematics.get();
        boolean real = s != null && s.isEnabled() && !s.blockedByServer() && s.placement() != null && s.printerSettingOn();
        if (!real) {
            if (!preview) { icon = ItemStack.EMPTY; done = -1; return List.of(); }
            icon = new ItemStack(net.minecraft.world.item.Items.STONE_BRICKS);
            done = 0.48f;
            return line(List.of("Printer · Printing", "48% · 12,430 of 25,896", "6.0 blocks/s · 38m left", "→ Turn right to face East: 3 blocks"),
                    2, 0, 1, 3);
        }
        List<String> out = new ArrayList<>();
        Printer p = s.printer();
        String why = s.printerBlockReason();
        boolean on = s.printingActive();
        // Title
        if (why != null) { out.add("Printer · Not here"); kinds.add(4); }
        else if (!on) { out.add("Printer · Off (" + s.printerToggleName() + ")"); kinds.add(1); }
        else if (p.waiting() == null) { out.add("Printer · Printing"); kinds.add(2); }
        else { out.add("Printer · Waiting"); kinds.add(3); }
        // Progress, from the verifier's last full pass.
        var r = s.verifier().last();
        if (r != null && s.verifier().placement() == s.placement()) {
            // A full check of a huge build takes a few seconds: count what the printer placed since, so the bar moves live.
            if (r != seenResult) { seenResult = r; placedAtResult = p.placedTotal(); }
            int total = r.count(SchematicVerifier.CORRECT) + r.count(SchematicVerifier.MISSING) + r.count(SchematicVerifier.WRONG)
                    + r.count(SchematicVerifier.WRONG_STATE) + r.count(SchematicVerifier.UNLOADED);
            int correct = Math.min(total, r.count(SchematicVerifier.CORRECT) + Math.max(0, p.placedTotal() - placedAtResult));
            int todo = total - correct;
            done = total == 0 ? 1f : correct / (float) total;
            float pct = done * 100;
            String ps = correct > 0 && pct < 0.1f ? "<0.1%" : String.format(Locale.ROOT, pct > 0 && pct < 10 ? "%.1f%%" : "%.0f%%", pct);
            out.add(String.format(Locale.ROOT, "%s · %,d of %,d", ps, correct, total));
            kinds.add(0);
            double rate = p.rate();
            if (showSpeed.get() && on && p.waiting() == null && rate > 0.2 && todo > 0) {
                out.add(String.format(Locale.ROOT, "%.1f blocks/s · %s left", rate, eta(todo / rate)));
                kinds.add(1);
            }
        } else {
            done = -1;
            out.add("Checking the build…");
            kinds.add(1);
        }
        // What it waits for.
        if (why != null) { out.add(why); kinds.add(4); }
        else if (on && p.waiting() != null) {
            Direction d = p.bestFace();
            if (d != null && mc.player != null) {
                float diff = Mth.wrapDegrees(d.toYRot() - mc.player.getYRot());
                String turn = Math.abs(diff) < 45 ? "↑ Face " : Math.abs(diff) > 135 ? "↓ Turn around to face " : diff > 0 ? "→ Turn right to face " : "← Turn left to face ";
                int n = p.faceHints().get(d);
                out.add(turn + Printer.name(d) + ": " + n + (n == 1 ? " block" : " blocks"));
            } else out.add(p.waiting());
            kinds.add(3);
        }
        // Icon: the block placed last, else the one it needs in the hotbar.
        Item it = on && p.waiting() != null && p.waitingItem() != null ? p.waitingItem() : p.lastItem();
        if (it == null && !p.hotbarNeeds().isEmpty()) it = p.hotbarNeeds().keySet().iterator().next();
        if (it == null || !icon.is(it)) icon = it == null ? ItemStack.EMPTY : new ItemStack(it);
        return out;
    }

    private List<String> line(List<String> l, int... k) {
        for (int v : k) kinds.add(v);
        return l;
    }

    static String eta(double seconds) {
        long s = Math.round(seconds);
        if (s < 60) return s + "s";
        long m = s / 60;
        if (m < 60) return m + "m";
        long h = m / 60;
        return h < 48 ? h + "h " + (m % 60) + "m" : (h / 24) + "d " + (h % 24) + "h";
    }

    @Override
    protected int lineColor(int index, int base) {
        if (index >= kinds.size()) return base;
        return switch (kinds.get(index)) {
            case 1 -> DIM;
            case 2 -> GOOD;
            case 3 -> WAIT;
            case 4 -> BAD;
            default -> base;
        };
    }

    @Override
    protected int leadingWidth() { return showIcon.get() && !icon.isEmpty() ? 20 : 0; }

    @Override
    protected int minHeight() { return showIcon.get() && !icon.isEmpty() ? 20 : 0; }

    @Override
    protected void drawLeading(GuiGraphics ctx, int x, int y, int h) {
        if (showIcon.get() && !icon.isEmpty()) ctx.renderItem(icon, x + 1, y + Math.max(0, (h - 16) / 2));
    }

    @Override
    protected int extraHeight() { return showBar.get() && done >= 0 ? 5 : 0; }

    @Override
    protected int minWidth() { return 120; }

    @Override
    protected void drawExtra(GuiGraphics ctx, int left, int y, int width) {
        if (!showBar.get() || done < 0) return;
        int x0 = left + 4, x1 = left + width - 4;
        if (x1 <= x0) return;
        int top = y + 1, bottom = top + 3;
        int c = barColor.get();
        ctx.fill(x0, top, x1, bottom, Theme.alpha(c, 0.18f));
        ctx.fill(x0, top, x0 + Math.round((x1 - x0) * Math.max(0f, Math.min(1f, done))), bottom, c);
    }
}
