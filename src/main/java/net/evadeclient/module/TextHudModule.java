package net.evadeclient.module;

import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.UiFont;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import java.util.List;

/**
 * A HUD element that shows one or more lines of text, e.g. FPS, CPS, ping, coordinates.
 *
 * <p>Subclasses return plain {@link #lines} (or styled ones from {@link #styledLines}); the optional hooks below
 * colour lines per frame, reserve a leading icon area and draw extra content (a bar, a graph) under the text.
 * Every hook defaults to drawing exactly what a plain text element draws.
 */
public abstract class TextHudModule extends HudElementModule {
    public final ColorSetting color = add(new ColorSetting("Text Color", 0xFFFFFFFF)
            .describe("Colour of the widget’s text."));
    public final BooleanSetting brackets = add(new BooleanSetting("Brackets", false)
            .describe("Wraps each line in square brackets, like [120 FPS]."));
    public final BooleanSetting shadow = add(new BooleanSetting("Text Shadow", true)
            .describe("Draws a dark drop shadow under the text so it reads on any background."));
    public final BooleanSetting chroma = add(new BooleanSetting("Chroma", false)
            .describe("Cycles the text through rainbow colours instead of using Text Color."));
    public final ModeSetting textAlign = add(new ModeSetting("Text Align", "Auto", "Auto", "Left", "Center", "Right")
            .describe("Auto lines text up with the screen edge the widget is anchored to, so changing numbers don’t jitter."));
    public final BooleanSetting splitColors = add(new BooleanSetting("Label/Value Colors", false)
            .describe("In lines like \"Ping: 42 ms\", draw the label in Text Color and the value in Value Color."));
    public final ColorSetting valueColor = add(new ColorSetting("Value Color", 0xFFFFD21F)
            .describe("Colour of the value after the label, with Label/Value Colors on."));

    protected TextHudModule(String name, String description, int x, int y) {
        super(name, description, x, y);
        color.chroma(chroma);
    }

    protected TextHudModule(String name, String description, Category category, int x, int y) {
        super(name, description, category, x, y);
        color.chroma(chroma);
    }

    /** Lines to show; return an empty list to hide the element. */
    protected abstract List<String> lines(boolean preview);

    // ---- optional hooks ------------------------------------------------------------------------------

    /** Styled lines shown instead of {@link #lines} when non-null (rebuilt once per tick); children's colours win over Text Color. */
    protected List<Component> styledLines(boolean preview) { return null; }

    /** Colour of line {@code index} this frame ({@code base} is Text Color); called every frame, Chroma still wins. */
    protected int lineColor(int index, int base) { return base; }

    /** Extra height in pixels reserved under the text for {@link #drawExtra}. */
    protected int extraHeight() { return 0; }

    /** Minimum element width in pixels (e.g. so a bar drawn by {@link #drawExtra} has room). */
    protected int minWidth() { return 0; }

    /** Draws under the text every frame, after the background: element left, top of the extra area, element width. */
    protected void drawExtra(GuiGraphics ctx, int left, int y, int width) {}

    /** Width in pixels reserved left of the text for {@link #drawLeading} (e.g. an item icon). */
    protected int leadingWidth() { return 0; }

    /** Room before line {@code index} for a small icon (0: none). Left-aligned lines only. */
    protected int lineIndent(int index) { return 0; }

    /** Draws line {@code index}'s icon in the {@link #lineIndent} room at (x, y) (the line's top). */
    protected void drawLineIcon(GuiGraphics ctx, int index, int x, int y) {}

    /**
     * A value drawn flush right on line {@code index}, in the line's own font (null: none). Left-aligned elements only,
     * so a list reads as a tidy table: labels down the left, numbers down the right.
     */
    protected String lineTrail(int index) { return null; }

    /** Colour of line {@code index}'s trail ({@code base} is Text Color, {@code value} is Value Color). */
    protected int trailColor(int index, int base, int value) { return base; }

    /** Extra pixels after line {@code index}, filled by {@link #drawGap}. */
    protected int lineGap(int index) { return 0; }

    /** Draws in the {@link #lineGap} room after line {@code index}: element left, the gap's top, element width. */
    protected void drawGap(GuiGraphics ctx, int index, int left, int y, int width) {}

    /**
     * Whether the lines are readings ("144 FPS", "Ping: 42 ms"): with the smooth font their numbers are set in JetBrains
     * Mono at full strength and the words around them step back. Widgets that show names, titles or your own text
     * return false and keep one plain style.
     */
    protected boolean readout() { return true; }

    /** The one line a Compact widget shows for a single {@code line}: its value without the label in front. */
    protected String compactLine(String line) {
        int at = labelEnd(line);
        return at > 0 ? line.substring(at) : line;
    }

    /** Each line's trail as a Text, kept while its string and font stay the same. */
    private String[] trailText = new String[4];
    private Component[] trails = new Component[4];
    private net.minecraft.network.chat.Style trailStyle;

    private Component trail(List<Component> lines, int i) {
        if (align() >= 0) return null;
        String t = lineTrail(i);
        if (t == null || t.isEmpty()) return null;
        var style = smoothFont.get() ? monoStyle() : net.minecraft.network.chat.Style.EMPTY;
        if (style != trailStyle) { trailStyle = style; java.util.Arrays.fill(trailText, null); }
        if (i >= trails.length) {
            trailText = java.util.Arrays.copyOf(trailText, i + 4);
            trails = java.util.Arrays.copyOf(trails, i + 4);
        }
        if (!t.equals(trailText[i])) { trailText[i] = t; trails[i] = Component.literal(t).setStyle(style); }
        return trails[i];
    }

    /** Padding beside and above the text, HUD units (10 and 8 pixels at 1080p; tighter with Compact). */
    protected final int padX() { return (compact.get() ? 4 : 5) + (barShown() ? 2 : 0); }

    protected final int padY() { return compact.get() ? 2 : 4; }

    /** Lines sit 10 apart and end with 2 empty units, which count towards the bottom padding. */
    private int boxH(int lines) { return lines * 10 + 2 * padY() - 2; }

    private int gaps(int n) {
        int g = 0;
        for (int i = 0; i < n; i++) g += Math.max(0, lineGap(i));
        return g;
    }

    /** Draws the leading area every frame, after the background: its top-left corner and available height. */
    protected void drawLeading(GuiGraphics ctx, int x, int y, int h) {}

    /** Minimum element height in pixels (e.g. room for an item icon); the text is centred vertically in it. */
    protected int minHeight() { return 0; }

    /** Test hook: the plain lines this element shows right now (not preview). */
    public List<String> textForTest() {
        List<String> l = lines(false), out = new java.util.ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) {
            String t = lineTrail(i);
            out.add(t == null || t.isEmpty() ? l.get(i) : l.get(i) + ": " + t);
        }
        return out;
    }

    /** -1 left, 0 centre, 1 right: how this element's lines line up now. */
    protected final int lineAlign() { return align(); }

    /** The alignment in effect: Text Align, or for Auto the edge the element is anchored to. */

    private int align() {
        return switch (textAlign.get()) {
            case "Left" -> -1;
            case "Center" -> 0;
            case "Right" -> 1;
            default -> x == CENTER ? 0 : x < 0 ? 1 : -1;
        };
    }

    // The text is read once per client tick (20/s) and the styled lines and their widths are rebuilt only when it
    // changed (most widgets show the same text for many ticks), or at once when the smooth font's raster changes (GUI
    // scale, HUD scale or element scale), since glyph advances differ per raster. Nothing is allocated otherwise.
    private List<Component> cachedLines;
    private int[] cachedWidths;
    private int cachedLead;
    private long cachedTick = -1;
    /** Raster the cached lines were built with: 0 = the vanilla font, else the smooth font's raster in quarters. */
    private int cachedFont = -1;
    /** What the cached lines were built from (a copy of this tick's text) and with which text settings. */
    private List<?> cachedSource;
    private int cachedSettings;
    /** This tick's text: styled lines, or plain ones when the widget has none (read at most once a tick). */
    private List<Component> tickStyled;
    private List<String> tickRaw;
    private long tickAt = -1;
    /** Test hook: rebuild text every frame like before (to measure what the per-tick cache saves). */
    public static boolean NO_CACHE = false;

    @Override
    public void forgetText() {
        super.forgetText();
        cachedLines = null;
        cachedSource = null;
        tickStyled = null;
        tickRaw = null;
        tickAt = -1;
        letters.clear();
        shades.clear();
    }

    private void readText() {
        long tick = net.evadeclient.EvadeClient.ticks;
        if (tickAt == tick && !NO_CACHE) return;
        tickAt = tick;
        tickStyled = styledLines(false);
        tickRaw = tickStyled == null ? lines(false) : null;
    }

    /**
     * This tick's text (styled or plain lines), read at most once a tick and shared with drawing: what the HUD cache
     * compares to notice a change.
     */
    public List<?> contentKey() {
        readText();
        return tickStyled != null ? tickStyled : tickRaw;
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        long tick = net.evadeclient.EvadeClient.ticks;
        int fontKey = smoothFont.get() ? smoothQuarters(ctx) : 0;
        if (preview) {
            List<Component> styled = styledLines(true);
            List<Component> lines = build(styled, styled == null ? lines(true) : null, fontKey);
            int[] widths = widths(lines);
            int lead = measure(lines, widths);
            draw(ctx, left, top, lines, widths, lead);
            return;
        }
        if (NO_CACHE || cachedLines == null || cachedTick != tick || cachedFont != fontKey) {
            readText();
            List<?> source = tickStyled != null ? tickStyled : tickRaw;
            int settings = 31 * (31 * (color.get() | 0xFF000000) + (valueColor.get() & 0xFFFFFF))
                    + ((brackets.get() ? 1 : 0) | (splitColors.get() ? 2 : 0) | (compact.get() ? 4 : 0) | (chroma.get() ? 8 : 0));
            if (NO_CACHE || cachedLines == null || cachedFont != fontKey || settings != cachedSettings
                    || source == null || !source.equals(cachedSource)) {
                cachedLines = build(tickStyled, tickRaw, fontKey);
                cachedWidths = widths(cachedLines);
                cachedSource = source == null ? null : List.copyOf(source);
                cachedSettings = settings;
                cachedFont = fontKey;
            }
            cachedLead = measure(cachedLines, cachedWidths);
            cachedTick = tick;
        }
        draw(ctx, left, top, cachedLines, cachedWidths, cachedLead);
    }

    /** The lines as drawn: Compact, Brackets, Label/Value Colors and the smooth font applied to {@code styled} or {@code raw}. */
    private List<Component> build(List<Component> styled, List<String> raw, int fontKey) {
        boolean smooth = fontKey > 0, br = brackets.get();
        net.minecraft.network.chat.Style font = smooth ? UiFont.styleQ(UiFont.Role.BODY, fontKey) : null;
        // Chroma colours letter by letter in one font, so it keeps the plain line.
        net.minecraft.network.chat.Style mono = smooth && readout() && !chroma.get() ? UiFont.monoQ(UiFont.Role.BODY, fontKey) : null;
        List<Component> lines;
        if (styled != null) {
            lines = new java.util.ArrayList<>(styled.size());
            for (Component s : styled) {
                // Children that only set a colour inherit the parent's font.
                MutableComponent t = Component.empty();
                if (smooth) t.setStyle(font);
                if (br) t.append(Component.literal("["));
                if (mono == null) t.append(s);
                else s.visit((st, str) -> {
                    numbers(t, str, st, mono, 0);
                    return java.util.Optional.empty();
                }, net.minecraft.network.chat.Style.EMPTY);
                if (br) t.append(Component.literal("]"));
                lines.add(t);
            }
        } else {
            if (raw == null) raw = List.of();
            lines = new java.util.ArrayList<>(raw.size());
            boolean split = splitColors.get(), small = compact.get() && raw.size() == 1;
            int vc = valueColor.get() & 0xFFFFFF;
            int quiet = Theme.lerpColor(0xFF000000 | color.get(), 0xFF6F7480, 0.55f) & 0xFFFFFF;
            for (String line : raw) {
                String r = small ? compactLine(line) : line;
                int at = split ? labelEnd(r) : -1;
                MutableComponent t;
                if (at > 0) {
                    // "Label: " in the line's colour, the value in Value Color.
                    t = Component.literal(br ? "[" + r.substring(0, at) : r.substring(0, at));
                    var value = net.minecraft.network.chat.Style.EMPTY.withColor(vc);
                    if (mono == null) t.append(Component.literal(r.substring(at)).setStyle(value));
                    else numbers(t, r.substring(at), value, mono, 0);
                    if (br) t.append(Component.literal("]"));
                } else if (mono != null && hasDigit(r)) {
                    t = Component.empty();
                    if (br) t.append(Component.literal("[").withColor(quiet));
                    numbers(t, r, net.minecraft.network.chat.Style.EMPTY, mono, quiet);
                    if (br) t.append(Component.literal("]").withColor(quiet));
                } else {
                    t = Component.literal(br ? "[" + r + "]" : r);
                }
                if (smooth) t.setStyle(font);
                lines.add(t);
            }
        }
        return lines;
    }

    /**
     * Appends {@code s} to {@code to} in runs: numbers in {@code mono}, everything between them in {@code style}, tinted
     * {@code quiet} when that isn't 0.
     */
    private static void numbers(MutableComponent to, String s, net.minecraft.network.chat.Style style,
                                net.minecraft.network.chat.Style mono, int quiet) {
        int n = s.length(), i = 0;
        while (i < n) {
            int j = i;
            boolean num = numberAt(s, i);
            if (num) {
                while (j < n && inNumber(s, j)) j++;
                if (j < n && s.charAt(j) == ' ') j++; // the space after it is a full cell too, so units don't crowd it
            }
            else do j++; while (j < n && !numberAt(s, j));
            var part = num ? style.withFont(mono.getFont()) : quiet != 0 ? style.withColor(quiet) : style;
            // A bar between two numbers ("12 | 9") is spaced like them, evenly on both sides.
            if (!num && s.substring(i, j).equals("| ")) part = part.withFont(mono.getFont());
            to.append(Component.literal(s.substring(i, j)).setStyle(part));
            i = j;
        }
    }

    /** Whether a number starts at {@code i}: a digit (or a sign or point before one) that isn't inside a word like "F3". */
    private static boolean numberAt(String s, int i) {
        if (i > 0 && Character.isLetterOrDigit(s.charAt(i - 1))) return false;
        char c = s.charAt(i);
        if (Character.isDigit(c)) return true;
        return (c == '-' || c == '+' || c == '.') && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1));
    }

    private static boolean inNumber(String s, int i) {
        char c = s.charAt(i);
        if (Character.isDigit(c) || c == '%') return true;
        if ((c == '-' || c == '+') && numberAt(s, i)) return true;
        return (c == '.' || c == ':' || c == ',' || c == '/') && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1))
                && i > 0 && Character.isDigit(s.charAt(i - 1));
    }

    private static boolean hasDigit(String s) {
        for (int i = 0; i < s.length(); i++) if (numberAt(s, i)) return true;
        return false;
    }

    private int[] widths(List<Component> lines) {
        var tr = mc.font;
        int[] widths = new int[lines.size()];
        for (int i = 0; i < lines.size(); i++) widths[i] = tr.width(lines.get(i));
        return widths;
    }

    /** Sets {@link #width} and {@link #height} for these lines (the hooks may change per tick); returns the leading width. */
    private int measure(List<Component> lines, int[] widths) {
        int w = 0;
        for (int i = 0; i < widths.length; i++) {
            Component t = trail(lines, i);
            w = Math.max(w, widths[i] + Math.max(0, lineIndent(i)) + (t == null ? 0 : mc.font.width(t) + 10));
        }
        int lead = lines.isEmpty() ? 0 : Math.max(0, leadingWidth());
        width = lines.isEmpty() ? 40 : Math.max(w + 2 * padX() + lead, Math.max(compact.get() ? 0 : 40, minWidth()));
        naturalWidth = width;
        width = Math.max(width, layoutMinWidth); // a column of chips shares one width (HudFlow)
        height = lines.isEmpty() ? 13 : Math.max(boxH(lines.size()) + Math.max(0, extraHeight()) + gaps(lines.size()), minHeight());
        return lead;
    }

    /**
     * Where the value starts in a "Label: value" line (just after ": "), or -1 when the line has no label: no ": ",
     * or the part before it is long or holds digits (then it is a value itself, like a time "12:30").
     */
    public static int labelEnd(String line) {
        int at = line.indexOf(": ");
        if (at <= 0 || at > 24) return -1;
        for (int i = 0; i < at; i++) if (Character.isDigit(line.charAt(i))) return -1;
        return at + 2;
    }

    private void draw(GuiGraphics ctx, int left, int top, List<Component> lines, int[] widths, int lead) {
        if (lines.isEmpty()) { empty = true; return; }
        var tr = mc.font;
        if (background.get()) {
            if (joinUp > 0 || joinDown > 0 || joinColumn > 0) net.evadeclient.hud.HudDraw.joinedPanel(ctx, left, top, width, height, scale.getFloat(), joinUp, joinDown, joinColumn);
            else Theme.hudBox(ctx, left, top, width, height);
        }
        int px5 = padX(), py = padY();
        drawLeading(ctx, left + px5 - 1, top + 2, height - 4);
        int extra = Math.max(0, extraHeight());
        int textH = boxH(lines.size()) + extra + gaps(lines.size());
        int y = top + py + Math.max(0, (height - textH) / 2);
        int c = color.get();
        int align = align();
        boolean sh = shadow.get(), rainbow = chroma.get();
        // Smooth text gets the soft shadow (1 device px, 35%): a full offset shadow on Inter reads as a double image.
        // on a panel the plate already gives the contrast, so the extra shadow pass is only for bare text
        boolean soft = sh && smoothFont.get() && !background.get();
        if (soft || (sh && smoothFont.get())) sh = false; // smooth text never gets the hard offset shadow
        float px = 1f / Math.max(1f, Theme.deviceScale(ctx));
        for (int i = 0; i < lines.size(); i++) {
            int indent = align < 0 ? Math.max(0, lineIndent(i)) : 0;
            if (indent > 0) drawLineIcon(ctx, i, left + lead + px5, y);
            int x = align < 0 ? left + lead + px5 + indent
                    : align > 0 ? left + width - px5 - widths[i]
                    : left + lead + (width - lead - widths[i]) / 2;
            if (soft && !rainbow) {
                var mm = ctx.pose();
                mm.pushMatrix();
                mm.translate(px, px);
                net.evadeclient.hud.HudDraw.text(ctx, tr, shade(lines.get(i)), x, y,
                        Theme.alpha(0xFF000000, 0.35f * ((lineColor(i, c) >>> 24) / 255f)), false);
                mm.popMatrix();
            }
            if (rainbow) drawChroma(ctx, tr, lines.get(i), x, y, sh);
            else net.evadeclient.hud.HudDraw.text(ctx, tr, lines.get(i), x, y, lineColor(i, c), sh);
            Component t = trail(lines, i);
            if (t != null) {
                int tc = trailColor(i, c, valueColor.get() | 0xFF000000);
                int tx = left + width - px5 - tr.width(t);
                if (soft) {
                    var mm = ctx.pose();
                    mm.pushMatrix();
                    mm.translate(px, px);
                    net.evadeclient.hud.HudDraw.text(ctx, tr, t, tx, y, Theme.alpha(0xFF000000, 0.35f * ((tc >>> 24) / 255f)), false);
                    mm.popMatrix();
                }
                net.evadeclient.hud.HudDraw.text(ctx, tr, t, tx, y, tc, sh);
            }
            y += 10;
            int gap = Math.max(0, lineGap(i));
            if (gap > 0) { drawGap(ctx, i, left, y, width); y += gap; }
        }
        drawExtra(ctx, left, y, width);
    }

    /**
     * Rainbow text: each character's hue drifts with time and its position, so the colour flows across. Letters
     * advance by their exact (fractional) widths, so Smooth Font chroma text keeps the spacing and width of the
     * plain line it stands in for instead of spreading by up to a pixel per letter.
     */
    protected void drawChroma(GuiGraphics ctx, net.minecraft.client.gui.Font tr, Component line, int x, int y, boolean sh) {
        Letters l = letters.get(line);
        if (l == null) {
            if (letters.size() >= 64) letters.clear();
            letters.put(line, l = new Letters(tr, line));
        }
        var m = ctx.pose();
        double t = (System.currentTimeMillis() % 4000L) / 4000.0;
        for (int n = 0; n < l.glyphs.length; n++) {
            float hue = (float) ((t - (x + l.pens[n] + n * 6) / 400.0) % 1.0 + 1.0) % 1.0f;
            int rgb = java.awt.Color.HSBtoRGB(hue, 0.65f, 1f);
            m.pushMatrix();
            try {
                m.translate(l.pens[n], 0);
                net.evadeclient.hud.HudDraw.text(ctx, tr, l.glyphs[n], x, y, 0xFF000000 | rgb, sh);
            } finally {
                m.popMatrix();
            }
        }
    }

    /** A line taken apart for Chroma: one Text per letter and where each starts, made once per line, not per frame. */
    private static final class Letters {
        final Component[] glyphs;
        final float[] pens;

        Letters(net.minecraft.client.gui.Font tr, Component line) {
            int[] cps = line.getString().codePoints().toArray();
            glyphs = new Component[cps.length];
            pens = new float[cps.length];
            float pen = 0;
            for (int i = 0; i < cps.length; i++) {
                glyphs[i] = Component.literal(Character.toString(cps[i])).setStyle(line.getStyle());
                pens[i] = pen;
                pen += tr.getSplitter().stringWidth(glyphs[i]);
            }
        }
    }

    private final java.util.IdentityHashMap<Component, Letters> letters = new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<Component, Component> shades = new java.util.IdentityHashMap<>();

    /** {@code line} without its colours, for the soft shadow under it (made once per line). */
    private Component shade(Component line) {
        Component c = shades.get(line);
        if (c != null) return c;
        if (shades.size() >= 64) shades.clear();
        MutableComponent t = Component.empty();
        line.visit((st, str) -> {
            t.append(Component.literal(str).setStyle(st.withColor((net.minecraft.network.chat.TextColor) null)));
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        shades.put(line, t);
        return t;
    }
}
