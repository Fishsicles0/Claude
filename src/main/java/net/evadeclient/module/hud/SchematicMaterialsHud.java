package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.module.misc.Schematics;
import net.evadeclient.schematic.Materials;
import net.evadeclient.schematic.SchematicVerifier;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Schematic: the loaded schematic at a glance. Its name and how much is built (a percentage and a bar in your accent),
 * blocks left and still to get, what the verifier found wrong, the layer you're showing, and the items with the most
 * left to place, each with its icon. In your HUD's own text colour, value colour and background style. Hidden while
 * no schematic is loaded, and whenever Schematics is off (including when a server has switched it off).
 */
public class SchematicMaterialsHud extends TextHudModule {
    private final BooleanSetting showName = add(new BooleanSetting("Show Name", true)
            .describe("The schematic's name on the first line, with how much of it is built."));
    private final BooleanSetting showBar = add(new BooleanSetting("Progress Bar", true)
            .describe("A bar under the name that fills as you build."));
    private final ModeSetting barColor = add(new ModeSetting("Bar Color", "Accent", "Accent", "Value Color", "Custom")
            .describe("The bar in your accent colour, this widget's Value Color, or a colour of your own."));
    private final ColorSetting customBar = add(new ColorSetting("Custom Bar Color", 0xFF34D399)
            .describe("The bar's colour when Bar Color is Custom."));
    private final BooleanSetting showMissing = add(new BooleanSetting("Show Still To Get", true)
            .describe("Adds how many blocks you still need beyond what’s in your inventory."));
    private final BooleanSetting showVerifier = add(new BooleanSetting("Show Verifier", true)
            .describe("With the Verifier on: how many blocks are wrong and in the way."));
    private final NumberSetting topItems = add(new NumberSetting("Top Items", 3, 0, 8, 1)
            .describe("Also lists this many of the items with the most left to place, with their icons."));

    private static final int ICON = 10;
    private static final int TITLE = 0, STAT = 1, BAD = 2, WARN = 3, ITEM = 4;

    /** One line: its label, the number shown flush right (left-aligned only), its item icon and its kind. */
    private record Row(String label, String value, Item item, int kind) {}

    /** The rows of the last {@link #lines} call. */
    private final List<Row> rows = new ArrayList<>();
    private float built;

    /** Names and free text, not a reading: one plain style. */
    @Override
    protected boolean readout() { return false; }

    public SchematicMaterialsHud() {
        super("Schematic Materials", "Your schematic at a glance: built %, blocks left, what's wrong, the items you need.", 4, 262);
    }

    @Override
    protected List<String> lines(boolean preview) {
        rows.clear();
        Schematics s = Schematics.get();
        boolean sample = preview && (s == null || s.placement() == null);
        if (!sample && (s == null || !s.isEnabled() || s.blockedByServer() || s.placement() == null)) return List.of();
        int missing = 0;
        List<Materials.Entry> list;
        if (sample) {
            list = List.of(new Materials.Entry(net.minecraft.world.item.Items.STONE_BRICKS, 900, 520, 64),
                    new Materials.Entry(net.minecraft.world.item.Items.SPRUCE_PLANKS, 400, 210, 0),
                    new Materials.Entry(net.minecraft.world.item.Items.GLASS, 120, 40, 16));
        } else {
            list = s.materials();
        }
        int need = 0, placed = 0;
        for (Materials.Entry e : list) { need += e.needed(); placed += e.placed(); missing += e.missing(); }
        int left = Materials.totalLeft(list);
        built = need == 0 ? 0f : placed / (float) need;
        if (showName.get()) rows.add(new Row(sample ? "My Base" : s.placement().schematic.name, Math.round(built * 100) + "%", null, TITLE));
        rows.add(new Row("Materials left", num(left), null, STAT));
        if (showMissing.get()) rows.add(new Row("Still to get", num(missing), null, missing > 0 ? WARN : STAT));
        if (!sample && showVerifier.get() && s.verifier().last() != null && s.verifier().placement() == s.placement() && verifierOn(s)) {
            var r = s.verifier().last();
            int wrong = r.count(SchematicVerifier.WRONG) + r.count(SchematicVerifier.WRONG_STATE), extra = r.count(SchematicVerifier.EXTRA);
            if (wrong > 0) rows.add(new Row("Wrong", num(wrong), null, BAD));
            if (extra > 0) rows.add(new Row("In the way", num(extra), null, WARN));
        }
        // The printer's state and, while it prints, which way to face (yellow: it waits for you).
        String ps = sample ? null : s.printerStatus();
        var card = net.evadeclient.EvadeClient.modules.get(PrinterHud.class);
        if (ps != null && (card == null || !card.isEnabled())) {
            rows.add(new Row(ps, "", null, STAT));
            if (s.printingActive()) for (String h : s.printer().hintLines()) rows.add(new Row(h, "", null, WARN));
        }
        int n = topItems.getInt();
        for (int i = 0; i < list.size() && i < n; i++) {
            Materials.Entry e = list.get(i);
            if (e.left() == 0) break;
            rows.add(new Row(Materials.name(e.item()), num(e.left()), e.item(), ITEM));
        }
        // Left-aligned: labels down the left, numbers flush right. Centred or right-aligned: "Label: value" lines.
        boolean table = lineAlign() < 0;
        List<String> out = new ArrayList<>(rows.size());
        for (Row r : rows) out.add(table || r.value.isEmpty() ? r.label : r.kind == TITLE ? r.label + "  " + r.value : r.label + ": " + r.value);
        return out;
    }

    private static String num(int v) { return String.format(Locale.ROOT, "%,d", v); }

    private static boolean verifierOn(Schematics s) {
        for (var st : s.getSettings()) if (st.getName().equals("Verifier") && st.get() instanceof Boolean b) return b;
        return false;
    }

    private Row row(int i) { return i >= 0 && i < rows.size() ? rows.get(i) : null; }

    private boolean table() { return lineAlign() < 0; }

    private boolean barUnderTitle() { return table() && showName.get() && showBar.get(); }

    @Override
    protected String lineTrail(int index) {
        Row r = row(index);
        return r == null || !table() ? null : r.value;
    }

    @Override
    protected int trailColor(int index, int base, int value) {
        Row r = row(index);
        int a = base >>> 24;
        if (r == null) return base;
        int c = switch (r.kind) {
            case TITLE -> barColor();
            case BAD -> net.evadeclient.util.Tokens.DANGER;
            case WARN -> net.evadeclient.util.Tokens.WARN;
            default -> splitColors.get() ? value : base;
        };
        return (c & 0xFFFFFF) | a << 24;
    }

    @Override
    protected int lineIndent(int index) { Row r = row(index); return r != null && r.item != null ? ICON + 3 : 0; }

    @Override
    protected void drawLineIcon(GuiGraphics ctx, int index, int x, int y) {
        Row r = row(index);
        if (r == null || r.item == null) return;
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x, y - 1);
        m.scale(ICON / 16f, ICON / 16f);
        ctx.renderItem(new ItemStack(r.item), 0, 0);
        m.popMatrix();
    }

    @Override
    protected int lineColor(int index, int base) {
        // The name in full text colour; labels a step quieter so the numbers on the right lead.
        Row r = row(index);
        if (r == null || r.kind == TITLE) return base;
        return Theme.alpha(base, (r.kind == ITEM ? 0.72f : 0.80f) * ((base >>> 24) / 255f));
    }

    @Override
    protected int lineGap(int index) { return index == 0 && barUnderTitle() && row(0) != null && row(0).kind == TITLE ? 6 : 0; }

    @Override
    protected void drawGap(GuiGraphics ctx, int index, int left, int y, int width) { bar(ctx, left + 4, left + width - 4, y + 1); }

    @Override
    protected int extraHeight() { return showName.get() && showBar.get() && !table() ? 5 : 0; }

    @Override
    protected int minWidth() { return 120; }

    @Override
    protected void drawExtra(GuiGraphics ctx, int left, int y, int width) {
        if (showName.get() && showBar.get() && !table()) bar(ctx, left + 4, left + width - 4, y + 1);
    }

    private int barColor() {
        return switch (barColor.get()) {
            case "Value Color" -> valueColor.get();
            case "Custom" -> customBar.get();
            default -> Theme.RED;
        } | 0xFF000000;
    }

    /** The build bar: a faint track, the filled part in the bar colour with a soft glow and a bright cap. */
    private void bar(GuiGraphics ctx, int x0, int x1, int by) {
        float f = Math.max(0f, Math.min(1f, built));
        int c = barColor();
        Theme.pill(ctx, x0, by, x1, by + 3, Theme.alpha(0xFFFFFFFF, 0.12f));
        int fill = x0 + Math.round((x1 - x0) * f);
        if (fill > x0 + 1) {
            Theme.pill(ctx, x0, by - 1, fill, by + 4, Theme.alpha(c, 0.25f));
            Theme.pill(ctx, x0, by, fill, by + 3, c);
        }
    }
}
