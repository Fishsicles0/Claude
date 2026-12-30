package net.evadeclient.gui;

import net.evadeclient.module.misc.Schematics;
import net.evadeclient.schematic.Placement;
import net.evadeclient.schematic.SchematicIO;
import net.evadeclient.schematic.SchematicThumb;
import net.evadeclient.util.Notifications;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Dropdown;
import net.evadeclient.gui.kit.EmptyState;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Progress;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.gui.kit.Segmented;
import net.evadeclient.gui.kit.Toggle;
import net.evadeclient.schematic.Materials;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.module.misc.StreamerMode;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Schematics: the files in the schematics folder (newest first, searchable) with a Load button each, and a card for
 * the loaded one: its exact position (typed X / Y / Z for the lowest corner, − / + and the arrow keys, ~ for where you
 * stand, pasted "x y z"), Place here / Looking at / Saved spot, exact turns and mirrors, Undo / Redo, layers, the
 * verifier and the material list. Only reads files and changes what Evade draws.
 */
public final class SchematicBrowserScreen extends EvadePanelScreen {
    private static final int ROW_H = 34;
    private List<String> files = List.of();
    private long listedAt;

    public SchematicBrowserScreen(Screen parent) {
        super("Schematics", parent);
    }

    /** Opens the browser over {@code parent} (null: over the game). */
    public static void open(Screen parent) {
        Minecraft.getInstance().setScreen(new SchematicBrowserScreen(parent));
    }

    /** The menu's sidebar entry. */
    public static void openFromMenu() { open(Minecraft.getInstance().screen); }

    private static Schematics mod() { return Schematics.get(); }

    @Override protected int prefWidth() { return 760; }
    @Override protected int prefHeight() { return 480; }
    @Override protected boolean hasSearch() { return true; }
    @Override protected String searchHint() { return "Search schematics"; }
    @Override protected String headerIcon() { return "schematic"; }

    @Override
    protected String subtitle() {
        Schematics m = mod();
        if (m != null && m.blockedByServer()) return "This server has switched Schematics off";
        return files.size() + " file" + (files.size() == 1 ? "" : "s") + " · .litematic, .schem, .nbt";
    }

    @Override
    protected void renderHeaderRight(GuiGraphics ctx, int right, int y, int mx, int my) {
        int x = button("folder", "Open folder", "folder", right, y, GHOST, b -> Schematics.openFolder()) - Tokens.S1;
        button("refresh", "Refresh", "reset", x, y, GHOST, b -> listedAt = 0);
    }

    private List<String> shown() {
        if (System.currentTimeMillis() - listedAt > 2000) {
            files = Schematics.files();
            listedAt = System.currentTimeMillis();
        }
        String q = search.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return files;
        List<String> out = new ArrayList<>();
        for (String f : files) if (f.toLowerCase(Locale.ROOT).contains(q)) out.add(f);
        return out;
    }

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        Schematics m = mod();
        int y = top;
        boolean loaded = m != null && m.placement() != null;
        if (loaded) {
            if (inView(y, 20)) section("LOADED", null, cx, y - 2);
            y += 20;
            int h = loadedHeight(m);
            if (inView(y, h)) renderLoaded(ctx, m, y, h, mx, my);
            y += h + Tokens.S6;
        }
        List<String> list = shown();
        if (inView(y, 20)) section("FILES", String.valueOf(list.size()), cx, y - 2);
        y += 20;
        if (list.isEmpty()) {
            boolean none = search.isBlank();
            int h = EmptyState.draw(kit, "empty", cx + cw / 2, y + 10, none ? "schematic" : "search",
                    none ? "No schematics yet" : "Nothing matches",
                    none ? "Put .litematic, .schem or .nbt files in the schematics folder." : "Try part of the file name.",
                    none ? "Open folder" : null, Schematics::openFolder);
            return y - top + h + 30;
        }
        int i = 0;
        for (String f : list) {
            if (inView(y, ROW_H)) {
                float a = enter(i), fd = Theme.fade;
                Theme.fade = fd * a;
                try { renderRow(ctx, m, f, y + Math.round((1 - a) * 6), mx, my, !loaded); } finally { Theme.fade = fd; }
            }
            i++;
            y += ROW_H;
        }
        return y - top + 6;
    }

    // ------------------------------------------------------------------ the loaded card

    private static final int HEAD_H = 96, ROW = 50, AXIS_FIELD_W = 64, STEP = 24, GAP = 14;
    private static final List<String> ROTATIONS = List.of("0°", "90°", "180°", "270°");
    private static final List<String> MIRRORS = List.of("None", "Front-back", "Left-right");
    private static final String[] AXES = {"X", "Y", "Z"};
    private final boolean[] axisFocused = new boolean[3];
    private final String[] axisTyped = new String[3];
    /** The placement's revision when box i was last in step with it: leaving the box only moves it if nothing else did. */
    private final int[] axisRev = new int[3];

    /** One labelled group of controls on the card: a CAPS label over controls {@code w} wide. */
    private record Cluster(String label, int w, boolean breakBefore, Draw draw) {}
    private interface Draw { void at(int x, int by); }

    /** The card's control groups, in reading order (they wrap onto more rows on a narrow window). */
    private List<Cluster> clusters(Schematics m, Placement p) {
        List<Cluster> out = new ArrayList<>();
        int axisW = axisWidth();
        out.add(new Cluster("POSITION  ·  LOWEST CORNER", axisW * 3 + Tokens.S4 * 2, false, (x, by) -> {
            for (int i = 0; i < 3; i++) axis(m, p, i, x + i * (axisW + Tokens.S4), by);
        }));
        int hereW = Button.width(kit, "Place here", Button.Size.SM, null, false);
        int lookW = Button.width(kit, "Looking at", Button.Size.SM, null, false);
        int backW = Button.width(kit, "Saved spot", Button.Size.SM, "pin", false);
        out.add(new Cluster("MOVE TO", hereW + lookW + backW + Tokens.S2 * 2, false, (x, by) -> {
            boolean inWorld = minecraft != null && minecraft.player != null;
            drawButton("here", "Place here", null, x, by + 2, hereW, Button.Size.SM, PRIMARY, inWorld, b -> {
                if (minecraft != null && minecraft.player != null) m.moveTo(minecraft.player.blockPosition());
            });
            kit.tooltip("here", "Lowest corner at your feet", null, x, by + 2, x + hereW, by + 22);
            int lx = x + hereW + Tokens.S2;
            BlockPos look = inWorld ? m.lookSpot() : null;
            drawButton("look", "Looking at", null, lx, by + 2, lookW, Button.Size.SM, SECONDARY, look != null, b -> {
                BlockPos l = m.lookSpot();
                if (l != null) m.moveTo(l);
            });
            kit.tooltip("look", look != null ? "Lowest corner on the block you're looking at" : "Look at a block (close this, look, then open it again)",
                    look != null && !StreamerMode.hidesCoordinates() ? look.getX() + ", " + look.getY() + ", " + look.getZ() : null, lx, by + 2, lx + lookW, by + 22);
            int bx = lx + lookW + Tokens.S2;
            BlockPos saved = m.savedSpot();
            drawButton("back", "Saved spot", "pin", bx, by + 2, backW, Button.Size.SM, SECONDARY, saved != null, b -> m.putBack());
            kit.tooltip("back", saved != null ? "Back exactly where it was saved, unturned" : "This file doesn't say where it was saved",
                    saved != null ? (StreamerMode.hidesCoordinates() ? null : saved.getX() + ", " + saved.getY() + ", " + saved.getZ())
                            : "Evade's own saves and WorldEdit .schem files do", bx, by + 2, bx + backW, by + 22);
        }));
        out.add(new Cluster("ROTATE", Segmented.width(kit, ROTATIONS), true, (x, by) -> {
            Segmented.draw(kit, "rotate", x, by + 1, ROTATIONS, ROTATIONS.get(p.rotation()), true, v -> m.setRotation(ROTATIONS.indexOf(v)));
            kit.tooltip("rotate", "Turn clockwise from the file's own facing", "Keeps the build's " + (mode(m, "Turn Around").equals("Corner") ? "lowest corner" : "middle")
                    + " in place (Turn Around in the module's settings)", x, by + 1, x + Segmented.width(kit, ROTATIONS), by + 1 + Segmented.H);
        }));
        out.add(new Cluster("MIRROR", Segmented.width(kit, MIRRORS), false, (x, by) ->
                Segmented.draw(kit, "mirror", x, by + 1, MIRRORS, MIRRORS.get(p.mirror()), true, v -> m.setMirror(MIRRORS.indexOf(v)))));
        ModeSettingRef layers = modeSetting(m, "Layers");
        out.add(new Cluster("LAYERS", 104, false, (x, by) -> {
            if (layers != null) Dropdown.draw(kit, "layers", x, by, 104, layers.modes(), layers.value(), true, layers.set());
        }));
        out.add(new Cluster("VERIFIER", Toggle.MD_W, false, (x, by) ->
                Toggle.draw(kit, "verify", x, by + 5, false, setting(m, "Verifier"), true, () -> toggle(m, "Verifier"))));
        return out;
    }

    private int axisWidth() { return 12 + STEP + 2 + AXIS_FIELD_W + 2 + STEP; }

    /** Lays the clusters out from the card's left inset; returns each one's {x, row}. */
    private int[][] layout(List<Cluster> cl) {
        int left = cx + 14, right = cx + cw - 14, x = left, row = 0;
        int[][] at = new int[cl.size()][];
        for (int i = 0; i < cl.size(); i++) {
            Cluster c = cl.get(i);
            int w = Math.max(c.w(), c.label() == null ? 0 : capsWidth(c.label()));
            if (x > left && (c.breakBefore() || x + w > right)) { row++; x = left; }
            at[i] = new int[]{x, row};
            x += w + GAP;
        }
        return at;
    }

    private int loadedHeight(Schematics m) {
        if (m == null || m.placement() == null) return 0;
        int[][] at = layout(clusters(m, m.placement()));
        int rows = at.length == 0 ? 1 : at[at.length - 1][1] + 1;
        return HEAD_H + rows * ROW + 4;
    }

    /** The loaded schematic: map, name and facts, stat tiles and the build ring; then position, turn and view tools. */
    private void renderLoaded(GuiGraphics ctx, Schematics m, int y, int h, int mx, int my) {
        Placement p = m.placement();
        int x1 = cx, x2 = cx + cw, y2 = y + h;
        Paint.surface(ctx, x1, y, x2, y2, Tokens.R_MD, Tokens.E3, 0, kit.mx - x1);
        // The accent light from the left over the head only, and a soft accent glow behind the map.
        Paint.hgradient(ctx, x1, y, x1 + cw * 0.55f, y + HEAD_H, Tokens.R_MD, Theme.alpha(Tokens.ACCENT_SURFACE, 0.30f), Theme.alpha(Tokens.ACCENT_SURFACE, 0f));
        int mapX = x1 + 14, mapY = y + 14, map = HEAD_H - 28;
        drawMap(ctx, m, p, mapX, mapY, map, mx, my);

        // Top right: Undo / Redo, Materials, Unload.
        int by = y + 12;
        int ux = button("unload", "Unload", "close", x2 - 10, by, GHOST_DANGER, b -> m.unload());
        int mw = Button.width(kit, "Materials", Button.Size.SM, "list", false);
        int mxl = ux - Tokens.S2 - mw;
        drawButton("mats", "Materials", "list", mxl, by, mw, Button.Size.SM, SECONDARY, true, b -> MaterialListScreen.open(this));
        int rx = mxl - Tokens.S3 - 24;
        glyphButton("redo", rx, by - 2, 24, "redo", "Redo (Ctrl+Y)", m.canRedo(), false, b -> m.redoPlacement());
        rx -= 26;
        glyphButton("undo", rx, by - 2, 24, "undo", "Undo the last move, turn or mirror (Ctrl+Z)", m.canUndo(), false, b -> m.undoPlacement());

        // Name, format badge and where it sits.
        int tx = mapX + map + Tokens.S6;
        int textW = rx - Tokens.S4 - tx;
        String name = ellipsize(p.schematic.name, Role.TITLE, Math.max(40, textW - Badge.width(kit, p.schematic.format) - Tokens.S3));
        kit.textCentredY(name, tx, y + 22, Tokens.N950, Role.TITLE);
        Badge.draw(kit, tx + width(name, Role.TITLE) + Tokens.S3, y + 22 - Badge.H / 2, p.schematic.format, Badge.Tone.ACCENT);
        BlockPos o = p.origin(), far = p.farCorner();
        String where = StreamerMode.hidesCoordinates() ? "Placed (coordinates hidden)"
                : o.getX() + ", " + o.getY() + ", " + o.getZ() + "  →  " + far.getX() + ", " + far.getY() + ", " + far.getZ();
        kit.textCentredY(ellipsize(where, Role.SMALL, Math.max(40, x2 - 80 - tx)), tx, y + 40, Tokens.N700, Role.SMALL);

        // Stat tiles, then the build ring on the right.
        int ringR = 21, ringCx = x2 - 14 - ringR - 2, ringCy = y + 66;
        int sx = tx, sy = y + 52, right = ringCx - ringR - Tokens.S5;
        sx = tile(ctx, sx, sy, right, "SIZE", p.sizeX() + " × " + p.sizeY() + " × " + p.sizeZ(), Tokens.N950);
        sx = tile(ctx, sx, sy, right, "BLOCKS", String.format(java.util.Locale.ROOT, "%,d", solidBlocks(p)), Tokens.N950);
        String turn = p.rotation() * 90 + "°" + (p.mirror() != Placement.MIRROR_NONE ? " · " + Placement.mirrorName(p.mirror()) : "");
        sx = tile(ctx, sx, sy, right, "TURNED", turn, Tokens.N950);
        var r = m.verifier().last();
        if (r != null && m.verifier().placement() == p && setting(m, "Verifier")) {
            int wrong = r.count(net.evadeclient.schematic.SchematicVerifier.WRONG) + r.count(net.evadeclient.schematic.SchematicVerifier.WRONG_STATE);
            int extra = r.count(net.evadeclient.schematic.SchematicVerifier.EXTRA);
            sx = tile(ctx, sx, sy, right, "WRONG", String.format(java.util.Locale.ROOT, "%,d", wrong), wrong > 0 ? Tokens.DANGER : Tokens.N950);
            tile(ctx, sx, sy, right, "IN THE WAY", String.format(java.util.Locale.ROOT, "%,d", extra), extra > 0 ? Tokens.WARN : Tokens.N950);
        } else {
            int need = 0;
            for (Materials.Entry e : m.materials()) need += e.missing();
            tile(ctx, sx, sy, right, "STILL TO GET", String.format(java.util.Locale.ROOT, "%,d", need), need > 0 ? Tokens.A400 : Tokens.OK);
        }
        float built = kit.anim("built", built(m), net.evadeclient.gui.Motion.SMOOTH);
        ring(ctx, ringCx, ringCy, ringR, built);
        String pct = Math.round(built * 100) + "%";
        int pw = UiFont.tabularWidth(font, pct, kit.role(Role.STRONG), smooth);
        UiFont.drawTabular(ctx, font, pct, Math.round(ringCx - pw / 2f), Math.round(UiFont.centredY(kit.role(Role.STRONG), ringCy - 3, smooth)), Tokens.N950, kit.role(Role.STRONG), smooth);
        int bw = UiFont.capsWidth(font, "BUILT", Role.CAPS_SM, 0.9f, smooth);
        UiFont.caps(ctx, font, "BUILT", Math.round(ringCx - bw / 2f), Math.round(ringCy + 5), Tokens.N600, Role.CAPS_SM, 0.9f, smooth);

        List<Cluster> cl = clusters(m, p);
        int[][] at = layout(cl);
        int lastRow = -1;
        for (int i = 0; i < cl.size(); i++) {
            Cluster c = cl.get(i);
            int ly = y + HEAD_H + at[i][1] * ROW + 4, cby = ly + 14;
            if (at[i][1] != lastRow) {
                Paint.fadeLine(ctx, x1 + 12, ly - 5, x2 - 12, Theme.alpha(Tokens.LINE, 0.05f));
                lastRow = at[i][1];
            }
            if (c.label() != null) cluster(c.label(), at[i][0], ly);
            c.draw().at(at[i][0], cby);
        }
        // Keyboard hint under the position fields, only while one is being typed in.
        for (int i = 0; i < 3; i++) if (kit.isFocused("pos:" + i)) {
            String hint = "Enter to move  ·  Up / Down one block, Shift ten  ·  ~ is where you stand  ·  paste x y z into any box";
            kit.textCentredY(ellipsize(hint, Role.TINY, cw - 28), x1 + 14, y2 - 6, Tokens.N600, Role.TINY);
            break;
        }
    }

    /** One axis: its letter, −, the typed box, +. */
    private void axis(Schematics m, Placement p, int i, int x, int by) {
        BlockPos o = p.origin();
        int cur = i == 0 ? o.getX() : i == 1 ? o.getY() : o.getZ();
        String id = "pos:" + i;
        kit.textCentredY(AXES[i], x, by + 12, Tokens.N800, Role.STRONG);
        int bx = x + 12;
        glyphButton(id + "-", bx, by, STEP, "minus", AXES[i] + " − 1 (Shift: − 10)", true, false, b -> step(m, i, -1));
        int fx = bx + STEP + 2;
        boolean focus = kit.isFocused(id);
        String text = SearchField.text(kit, id);
        if (focus && !axisFocused[i]) axisRev[i] = p.revision();
        if (focus) {
            // Keep only what a coordinate can hold (and pasted "x y z" / F3+C text).
            String clean = text.replaceAll("[^0-9~+\\-., /@a-z]", "");
            if (!clean.equals(text)) { SearchField.set(kit, id, clean); text = clean; }
            if (!text.equals(axisTyped[i])) { SearchField.invalid(kit, id, false); axisTyped[i] = text; }
        } else {
            // Leaving the box (Tab, a click on the world side) moves it too, unless a button moved it meanwhile.
            if (axisFocused[i] && p.revision() == axisRev[i]) apply(m, i, false);
            String shown = StreamerMode.hidesCoordinates() ? "" : String.valueOf(cur);
            if (!SearchField.text(kit, id).equals(shown)) SearchField.set(kit, id, shown);
            SearchField.invalid(kit, id, false);
            axisTyped[i] = null;
        }
        axisFocused[i] = focus;
        SearchField.draw(kit, id, fx, by, AXIS_FIELD_W, StreamerMode.hidesCoordinates() ? "hidden" : "", null, false);
        kit.onKey(id, (key, mods) -> axisKey(m, i, key, mods));
        glyphButton(id + "+", fx + AXIS_FIELD_W + 2, by, STEP, "plus", AXES[i] + " + 1 (Shift: + 10)", true, false, b -> step(m, i, 1));
    }

    private boolean shiftDown() { return minecraft != null && minecraft.hasShiftDown(); }

    private void step(Schematics m, int axis, int dir) {
        int d = dir * (shiftDown() ? 10 : 1);
        m.nudge(axis == 0 ? d : 0, axis == 1 ? d : 0, axis == 2 ? d : 0);
        SearchField.set(kit, "pos:" + axis, shownCoord(m, axis));
        kit.text("pos:" + axis).all = kit.isFocused("pos:" + axis);
    }

    /** The number a position box shows: nothing while Streamer Mode hides coordinates. */
    private static String shownCoord(Schematics m, int axis) {
        return StreamerMode.hidesCoordinates() ? "" : String.valueOf(coord(m, axis));
    }

    private static int coord(Schematics m, int axis) {
        BlockPos o = m.placement().origin();
        return axis == 0 ? o.getX() : axis == 1 ? o.getY() : o.getZ();
    }

    private boolean axisKey(Schematics m, int i, int key, int mods) {
        String id = "pos:" + i;
        boolean shift = (mods & InputConstants.MOD_SHIFT) != 0;
        switch (key) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (apply(m, i, true)) kit.text(id).all = true; // moved: select it, ready for the next number
                if (m.placement() != null) axisRev[i] = m.placement().revision();
                return true;
            }
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                if (m.placement() == null) return true;
                apply(m, i, false);
                int d = (key == InputConstants.KEY_UP ? 1 : -1) * (shift ? 10 : 1);
                m.nudge(i == 0 ? d : 0, i == 1 ? d : 0, i == 2 ? d : 0);
                SearchField.set(kit, id, shownCoord(m, i));
                axisTyped[i] = SearchField.text(kit, id);
                axisRev[i] = m.placement().revision();
                return true;
            }
            case InputConstants.KEY_ESCAPE -> { // put the number back and leave the box
                axisFocused[i] = false;
                kit.focus(null, false);
                return true;
            }
            default -> { return SearchField.editKey(kit, id, key, mods); }
        }
    }

    /**
     * Moves the schematic to what's typed in box {@code axis}: one coordinate, or a pasted "x y z" for all three.
     * {@code loud}: say why when it can't (Enter); leaving the box quietly puts the number back.
     */
    private boolean apply(Schematics m, int axis, boolean loud) {
        Placement p = m.placement();
        if (p == null) return false;
        String id = "pos:" + axis, t = SearchField.text(kit, id).strip();
        BlockPos you = minecraft != null && minecraft.player != null ? minecraft.player.blockPosition() : p.origin();
        BlockPos o = p.origin();
        if (t.isEmpty() || t.equals(String.valueOf(coord(m, axis)))) return true;
        BlockPos triple = Schematics.parseTriple(t, you);
        if (triple != null) {
            m.moveTo(triple);
            for (int i = 0; i < 3; i++) SearchField.set(kit, "pos:" + i, shownCoord(m, i));
            return true;
        }
        int yours = axis == 0 ? you.getX() : axis == 1 ? you.getY() : you.getZ();
        Integer v = Schematics.parseCoord(t.replace(",", ""), yours, axis == 1 ? Schematics.MAX_Y : Schematics.MAX_XZ);
        if (v == null) {
            if (loud) {
                SearchField.invalid(kit, id, true);
                Notifications.push("Schematics", "Type a whole number, ~ for where you stand, or ~5 / ~-5 from there", false);
            }
            return false;
        }
        m.moveTo(new BlockPos(axis == 0 ? v : o.getX(), axis == 1 ? v : o.getY(), axis == 2 ? v : o.getZ()));
        SearchField.set(kit, id, shownCoord(m, axis));
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent input) {
        Schematics m = mod();
        boolean ctrl = (input.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
        if (m != null && m.placement() != null && ctrl) {
            boolean shift = (input.modifiers() & InputConstants.MOD_SHIFT) != 0;
            if (input.key() == InputConstants.KEY_Z && !shift) { m.undoPlacement(); return true; }
            if (input.key() == InputConstants.KEY_Y || (input.key() == InputConstants.KEY_Z && shift)) { m.redoPlacement(); return true; }
        }
        return super.keyPressed(input);
    }

    /** Tests: types {@code text} into position box {@code axis} (0 X, 1 Y, 2 Z), as if clicked into and typed. */
    public void typeInto(int axis, String text) {
        kit.focus("pos:" + axis, true);
        SearchField.set(kit, "pos:" + axis, text);
    }

    /** Tests: the text in position box {@code axis}. */
    public String axisText(int axis) { return SearchField.text(kit, "pos:" + axis); }

    /** A stat tile (CAPS label over a value) at (x, y) if it fits before {@code right}; returns the next x. */
    private int tile(GuiGraphics ctx, int x, int y, int right, String label, String value, int valueColor) {
        int lw = UiFont.capsWidth(font, label, Role.CAPS_SM, 0.9f, smooth), vw = width(value, Role.STRONG);
        int w = Math.max(lw, vw) + 20;
        if (x + w > right) return x;
        Paint.rect(ctx, x, y, x + w, y + 30, Tokens.R_SM, Theme.alpha(Tokens.N200, 0.85f));
        Paint.ring(ctx, x, y, x + w, y + 30, Tokens.R_SM, Theme.alpha(Tokens.LINE, 0.05f), 1);
        UiFont.caps(ctx, font, label, x + 10, y + 5, Tokens.N600, Role.CAPS_SM, 0.9f, smooth);
        kit.textCentredY(value, x + 10, y + 20, valueColor, Role.STRONG);
        return x + w + Tokens.S2;
    }

    private SchematicThumb thumb;
    private Placement thumbFor;
    private long thumbSolidFor = -1;
    private int thumbSolid;

    private int solidBlocks(Placement p) {
        if (thumbFor != p || thumbSolidFor != System.identityHashCode(p.schematic)) {
            thumbSolid = p.schematic.solidBlocks();
            thumbSolidFor = System.identityHashCode(p.schematic);
        }
        return thumbSolid;
    }

    /** The build ring: a deep track, the accent arc from 12 o'clock with a soft glow, a dot at its head. */
    private void ring(GuiGraphics ctx, float cx, float cy, float r, float v) {
        v = Math.max(0f, Math.min(1f, v));
        if (!Paint.gpu()) { Progress.circle(kit, cx, cy, r, v); return; }
        float th = 4f;
        Paint.circle(ctx, cx, cy, 2 * r + th + 6, Theme.alpha(Tokens.A500, 0.06f + 0.10f * v));
        net.evadeclient.render.ui.UiShape.arc(ctx, cx, cy, r, th, 0, 360, Theme.alpha(0xFF000000, 0.35f));
        net.evadeclient.render.ui.UiShape.arc(ctx, cx, cy, r, th, 0, 360, Theme.alpha(Tokens.N400, 0.35f));
        if (v > 0.002f) {
            net.evadeclient.render.ui.UiShape.arc(ctx, cx, cy, r, th, 0, 360 * v, Tokens.A500);
            double a = Math.toRadians(360 * v - 90);
            Paint.circle(ctx, (float) (cx + Math.cos(a) * r), (float) (cy + Math.sin(a) * r), th + 2, Tokens.A400);
        }
    }

    private static float built(Schematics m) {
        int need = 0, placed = 0;
        for (Materials.Entry e : m.materials()) { need += e.needed(); placed += e.placed(); }
        return need == 0 ? 0f : placed / (float) need;
    }

    /**
     * The schematic from above as a little map (turned and mirrored with it), north up, with you as an accent dot
     * (and an arrow at the edge pointing your way when you stand outside it).
     */
    private void drawMap(GuiGraphics ctx, Schematics m, Placement p, int x, int y, int size, int mx, int my) {
        if (thumb == null || thumbFor != p || !thumb.matches(p)) {
            thumb = SchematicThumb.of(p, 64);
            thumbFor = p;
        }
        Paint.sunken(ctx, x, y, x + size, y + size, Tokens.R_SM);
        float cell = (size - 8f) / Math.max(thumb.w, thumb.h);
        float ox = x + (size - cell * thumb.w) / 2f, oy = y + (size - cell * thumb.h) / 2f;
        for (int v = 0; v < thumb.h; v++) {
            // One rect per run of equal cells in a row: a 64 x 64 map is a few hundred fills, not 4096.
            int u = 0;
            while (u < thumb.w) {
                int c = thumb.argb[v * thumb.w + u], e = u + 1;
                while (e < thumb.w && thumb.argb[v * thumb.w + e] == c) e++;
                if (c != 0) Theme.fill(ctx, Math.round(ox + u * cell), Math.round(oy + v * cell), Math.round(ox + e * cell), Math.round(oy + (v + 1) * cell), c);
                u = e;
            }
        }
        Paint.ring(ctx, x, y, x + size, y + size, Tokens.R_SM, Theme.alpha(Tokens.A500, 0.35f), 1);
        kit.text("N", x + 4, y + 3, Theme.alpha(0xFFFFFFFF, 0.75f), Role.TINY);
        if (minecraft == null || minecraft.player == null || StreamerMode.hidesCoordinates()) return;
        double px = (minecraft.player.getX() - p.origin().getX()) / (thumb.step), pz = (minecraft.player.getZ() - p.origin().getZ()) / (thumb.step);
        float dx = (float) (ox + px * cell), dz = (float) (oy + pz * cell);
        float cxm = Math.max(x + 4, Math.min(x + size - 4, dx)), czm = Math.max(y + 4, Math.min(y + size - 4, dz));
        boolean inside = cxm == dx && czm == dz;
        Paint.circle(ctx, cxm, czm, inside ? 7 : 6, 0xFFFFFFFF);
        Paint.circle(ctx, cxm, czm, inside ? 5 : 4, inside ? Tokens.A500 : Tokens.N700);
        kit.tooltip("map", inside ? "You are here" : "You are outside the build, this way", "North is up", x, y, x + size, y + size);
        kit.hit("map", x, y, x + size, y + size, (b, a, c) -> {}, false);
    }

    private int capsWidth(String label) { return UiFont.capsWidth(font, label, Role.CAPS, 0.9f, smooth); }

    /** A cluster's CAPS label at (x, y); returns the x where its controls end (at least the label's width). */
    private int cluster(String label, int x, int y) {
        UiFont.caps(kit.ctx, font, label, x, y, Tokens.N600, Role.CAPS, 0.9f, smooth);
        return x + UiFont.capsWidth(font, label, Role.CAPS, 0.9f, smooth);
    }

    private void renderRow(GuiGraphics ctx, Schematics m, String f, int y, int mx, int my, boolean primaryLoad) {
        boolean loaded = m != null && m.placement() != null && f.equals(m.placement().file);
        int y2 = y + ROW_H - 2;
        String id = "row:" + f;
        boolean hv = mouseIn(mx, my, cx, y, cx + cw, y2);
        boolean focus = kit.isFocused(id) || kit.isFocused("load:" + f);
        float h = hover(id, hv);
        rowSurface(cx, y, cx + cw, y2, h, false);
        float mid = (y + y2) / 2f;
        int tx = cx + 8;
        Paint.rect(ctx, tx, mid - 11, tx + 22, mid + 11, Tokens.R_XS, Tokens.N250);
        Icons.draw(ctx, "schematic", tx + 4, Math.round(mid - 7), 14, loaded ? Tokens.N950 : Tokens.N800);
        tx += 22 + Tokens.S4;
        String base = ellipsize(SchematicIO.baseName(f), Role.STRONG, cw / 2 - 40);
        kit.textCentredY(base, tx, mid, Tokens.N950, Role.STRONG);
        int dx = tx + width(base, Role.STRONG) + Tokens.S4;
        if (loaded) dx += Badge.draw(kit, dx, Math.round(mid - Badge.H / 2f), "Loaded", Badge.Tone.NEUTRAL) + Tokens.S4;
        kit.textCentredY(ellipsize(describe(f), Role.SMALL, cx + cw - 110 - dx), dx, mid, Tokens.N700, Role.SMALL);
        contentHit(id, cx, y, cx + cw, y2, b -> load(f));
        // Load shows on hover or keyboard focus only (the row click loads too).
        if (h > 0.02f || focus) {
            float fd = Theme.fade;
            Theme.fade = fd * Math.max(h, focus ? 1f : 0f);
            try {
                button("load:" + f, loaded ? "Reload" : "Load", null, cx + cw - 8, Math.round(mid - 10),
                        loaded ? GHOST : primaryLoad ? PRIMARY : SECONDARY, b -> load(f));
            } finally {
                Theme.fade = fd;
            }
        }
    }

    private record ModeSettingRef(List<String> modes, String value, java.util.function.Consumer<String> set) {}

    private static ModeSettingRef modeSetting(Schematics m, String name) {
        for (var s : m.getSettings())
            if (s.getName().equals(name) && s instanceof net.evadeclient.setting.ModeSetting md)
                return new ModeSettingRef(md.getModes(), md.get(), v -> { md.set(v); });
        return null;
    }

    private static String describe(String f) {
        String n = f.toLowerCase(Locale.ROOT);
        String kind = n.endsWith(".litematic") ? "Litematic" : n.endsWith(".nbt") ? "Structure" : "Sponge schematic";
        Path p = Schematics.folder().resolve(f);
        try {
            long kb = Math.max(1, Files.size(p) / 1024);
            return kind + "  ·  " + (kb >= 1024 ? String.format(Locale.ROOT, "%.1f MB", kb / 1024.0) : kb + " KB") + (f.contains("/") ? "  ·  " + f : "");
        } catch (Exception e) {
            return kind;
        }
    }

    private void load(String f) {
        Schematics m = mod();
        if (m == null) return;
        if (m.blockedByServer()) { Notifications.push("Schematics", "Disabled by this server", false); return; }
        if (minecraft == null || minecraft.level == null) { Notifications.push("Schematics", "Join a world to place a schematic", false); return; }
        if (!m.isEnabled()) m.setEnabled(true);
        if (m.isEnabled()) m.load(f);
    }

    private static boolean setting(Schematics m, String name) {
        for (var s : m.getSettings()) if (s.getName().equals(name) && s.get() instanceof Boolean b) return b;
        return false;
    }

    private static void toggle(Schematics m, String name) {
        for (var s : m.getSettings()) if (s.getName().equals(name) && s instanceof net.evadeclient.setting.BooleanSetting b) b.toggle();
    }

    private static String mode(Schematics m, String name) {
        for (var s : m.getSettings()) if (s.getName().equals(name)) return String.valueOf(s.get());
        return "";
    }

    private static void cycle(Schematics m, String name, boolean back) {
        for (var s : m.getSettings()) if (s.getName().equals(name) && s instanceof net.evadeclient.setting.ModeSetting md) md.cycle(!back);
    }
}
