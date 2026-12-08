package net.evadeclient.gui;

import net.evadeclient.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.util.Keybinds;
import net.evadeclient.util.Keybinds.Binding;
import net.evadeclient.util.Notifications;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.EmptyState;
import net.evadeclient.gui.kit.KeyChip;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Segmented;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Every key binding in one place: Evade's mod keys (with Toggle / Hold and modifiers), Evade's key settings and the
 * game's own controls, grouped, searchable, with clashes in red. Click a key to rebind it (hold Ctrl, Shift or Alt
 * with the key to make a mod bind need them), right-click to clear, and Reset puts one back to its default.
 */
public final class KeybindsScreen extends EvadePanelScreen {
    private static final int ROW_H = 28, HEAD_H = 24;

    /** The binding waiting for a key, and a modifier pressed on its own (bound if released with nothing else). */
    private Binding listening;
    private int pendingModifier = -1;
    /** 0 bound and clashing (the default: what matters), 1 every key, 2 clashes only, 3 the keyboard map. */
    private int filter;
    /** On the keyboard map: the key picked to list what it does ({@link Keys#NONE}: list the clashes). */
    private int pickedKey = Keys.NONE;
    private int nameCol = 160;
    private List<Binding> all = List.of();
    private long allAt;

    public KeybindsScreen(Screen parent) {
        super("Keybinds", parent);
    }

    /** From the menu's sidebar: comes back to whatever screen was open. */
    public static void openFromCurrent() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new KeybindsScreen(mc.screen));
    }

    @Override protected int prefWidth() { return 620; }
    @Override protected int prefHeight() { return 460; }
    @Override protected boolean hasSearch() { return true; }
    @Override protected String searchHint() { return "Search keys and mods"; }
    @Override protected String headerIcon() { return "keyboard"; }

    @Override
    protected String subtitle() {
        List<Binding> b = bindings();
        int n = 0, own = 0;
        for (Binding x : b) if (!Keybinds.conflicts(x, b).isEmpty()) { n++; if (!x.game()) own++; }
        String head = net.evadeclient.util.Lang.tr("Click a key to change it · right-click clears") + " · ";
        if (n == 0) return head + net.evadeclient.util.Lang.tr("no conflicts");
        // Lead with what Evade's own keys clash with: clashes between other mods' controls are real but aren't
        // Evade's doing, and a big number there shouldn't read as "Evade is broken".
        if (own == 0) return head + net.evadeclient.util.Lang.tr("Evade’s keys are clear") + " · " + net.evadeclient.util.Lang.fmt(n == 1 ? "{0} other control shares a key" : "{0} other controls share a key", n);
        return head + net.evadeclient.util.Lang.fmt(own == 1 ? "{0} Evade key shares a key" : "{0} Evade keys share a key", own)
                + (n > own ? " · " + net.evadeclient.util.Lang.fmt(n - own == 1 ? "{0} other" : "{0} others", n - own) : "");
    }

    /** Bindings, refreshed a few times a second (another mod can change keys while this is open). */
    private List<Binding> bindings() {
        long now = System.currentTimeMillis();
        if (now - allAt > 250) { all = Keybinds.all(); allAt = now; }
        return all;
    }

    private void refresh() { allAt = 0; }

    private int conflictCount() {
        List<Binding> b = bindings();
        int n = 0;
        for (Binding x : b) if (!Keybinds.conflicts(x, b).isEmpty()) n++;
        return n;
    }

    @Override
    protected void renderToolbar(GuiGraphics ctx, int x, int y, int right, int mx, int my) {
        int n = conflictCount();
        List<String> opts = List.of("Bound", net.evadeclient.util.Lang.tr("All") + "  " + bindings().size(), n == 0 ? "Conflicts" : net.evadeclient.util.Lang.tr("Conflicts") + "  " + n, "Keyboard");
        int w = Segmented.width(kit, opts);
        Segmented.draw(kit, "filter", right - w, y + 1, opts, opts.get(filter), true, o -> {
            int f = opts.indexOf(o);
            if (f >= 0 && f != filter) { filter = f; scrollTarget = 0; restartEntrance(); }
        });
    }

    /** Rows to show: groups in order, each a header then its bindings (clashes first), after the search and filter. */
    private List<Object> rows() {
        List<Binding> list = bindings();
        String q = search.strip().toLowerCase(Locale.ROOT);
        List<Object> out = new ArrayList<>();
        String group = null;
        List<Binding> clashing = new ArrayList<>(), rest = new ArrayList<>();
        for (Binding b : list) {
            boolean clash = !Keybinds.conflicts(b, list).isEmpty();
            if (filter == 2 && !clash) continue;
            if (filter == 3 && (pickedKey == Keys.NONE ? !clash : !b.bound() || b.code() != pickedKey)) continue;
            if (filter == 0 && !clash && !b.bound()) continue;
            if (!q.isEmpty() && !(b.name().toLowerCase(Locale.ROOT).contains(q) || b.keyText().toLowerCase(Locale.ROOT).contains(q)
                    || b.group().toLowerCase(Locale.ROOT).contains(q))) continue;
            if (!b.group().equals(group)) {
                flush(out, clashing, rest);
                group = b.group();
                out.add(group);
            }
            (clash ? clashing : rest).add(b);
        }
        flush(out, clashing, rest);
        return out;
    }

    private static void flush(List<Object> out, List<Binding> clashing, List<Binding> rest) {
        out.addAll(clashing);
        out.addAll(rest);
        clashing.clear();
        rest.clear();
    }

    /** How many rows each group header heads (for its count). */
    private static int groupSize(List<Object> rows, int from) {
        int n = 0;
        for (int i = from + 1; i < rows.size() && !(rows.get(i) instanceof String); i++) n++;
        return n;
    }

    private static String groupIcon(String g) {
        return switch (g) {
            case "Evade mods" -> "mods";
            case "Evade keys" -> "keyboard";
            case "Text hotkeys", "Text Hotkeys" -> "edit";
            default -> "controls";
        };
    }

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        List<Object> rows = rows();
        List<Binding> list = bindings();
        int y = top;
        if (filter == 3) {
            y = renderKeyboard(ctx, list, y, mx, my);
            if (rows.isEmpty()) {
                String none = pickedKey == Keys.NONE ? "No key does two things." : net.evadeclient.util.Lang.fmt("{0} is free.", Keybinds.comboName(pickedKey, 0));
                kit.textCentredY(none, cx + 2, y + 10, Tokens.N700, Role.SMALL);
                return y - top + 26;
            }
        } else if (rows.isEmpty()) {
            boolean blank = search.isBlank();
            if (blank && filter == 0) {
                int h = EmptyState.draw(kit, "empty", cx + cw / 2, top + 24, "keyboard", "No keys bound yet",
                        "Every mod can have a key. Pick one from all the keys.", "Show all keys", () -> { filter = 1; restartEntrance(); });
                return h + 48;
            }
            boolean none = filter == 2 && blank;
            int h = EmptyState.draw(kit, "empty", cx + cw / 2, top + 24, none ? "check" : "search",
                    none ? "No conflicts" : "Nothing matches", none ? "Every key does one thing." : "Try a mod’s name or a key, like \"R\".",
                    null, null);
            return h + 48;
        }
        // The key column sits 16 after the widest name, not at the far edge.
        int widest = 0;
        for (Object o : rows) if (o instanceof Binding b) widest = Math.max(widest, width(b.name(), Role.BODY) + (b.hold() && b.bound() ? 40 : 0));
        nameCol = Math.min(Math.max(140, widest + 16), cw - 230);
        int i = 0;
        for (int r = 0; r < rows.size(); r++) {
            Object o = rows.get(r);
            if (o instanceof String g) {
                if (r > 0) y += Tokens.S4;
                if (inView(y, HEAD_H)) {
                    PanelGlyphs.draw(ctx, groupIcon(g), cx, y + 3, 16, Tokens.N700);
                    section(g.toUpperCase(Locale.ROOT), String.valueOf(groupSize(rows, r)), cx + 22, y - 1);
                }
                y += HEAD_H;
                continue;
            }
            Binding b = (Binding) o;
            if (inView(y, ROW_H)) {
                float a = enter(i);
                float f = Theme.fade;
                Theme.fade = f * a;
                int dy = Math.round((1 - a) * 6);
                try { renderRow(ctx, b, list, y + dy, mx, my); } finally { Theme.fade = f; }
            }
            i++;
            y += ROW_H;
        }
        return y - top + 6;
    }

    // ------------------------------------------------------------------ keyboard map

    /** One key on the map: what it says, its key code (as Evade stores codes) and its width in key units. */
    private record Cap(String label, int code, float w) {}
    private static final int GAP_CODE = Integer.MIN_VALUE;
    private static Cap k(String l, int code) { return new Cap(l, code, 1); }
    private static Cap k(String l, int code, float w) { return new Cap(l, code, w); }
    private static Cap gap(float w) { return new Cap("", GAP_CODE, w); }

    /**
     * A US layout by position (GLFW codes name keys by position, so the positions are right on any keyboard); the
     * printed labels come from the player's own layout (see {@link #capLabel}).
     */
    private static final Cap[][] LAYOUT = {
            { k("Esc", 256), gap(.5f), k("F1", 290), k("F2", 291), k("F3", 292), k("F4", 293), gap(.5f),
              k("F5", 294), k("F6", 295), k("F7", 296), k("F8", 297), gap(.5f),
              k("F9", 298), k("F10", 299), k("F11", 300), k("F12", 301) },
            { k("`", 96), k("1", 49), k("2", 50), k("3", 51), k("4", 52), k("5", 53), k("6", 54), k("7", 55), k("8", 56),
              k("9", 57), k("0", 48), k("-", 45), k("=", 61), k("Bksp", 259, 2) },
            { k("Tab", 258, 1.5f), k("Q", 81), k("W", 87), k("E", 69), k("R", 82), k("T", 84), k("Y", 89), k("U", 85),
              k("I", 73), k("O", 79), k("P", 80), k("[", 91), k("]", 93), k("\\", 92, 1.5f) },
            { k("Caps", 280, 1.75f), k("A", 65), k("S", 83), k("D", 68), k("F", 70), k("G", 71), k("H", 72), k("J", 74),
              k("K", 75), k("L", 76), k(";", 59), k("'", 39), k("Enter", 257, 2.25f) },
            { k("Shift", 340, 2.25f), k("Z", 90), k("X", 88), k("C", 67), k("V", 86), k("B", 66), k("N", 78), k("M", 77),
              k(",", 44), k(".", 46), k("/", 47), k("Shift", 344, 2.75f) },
            { k("Ctrl", 341, 1.25f), k("Alt", 342, 1.25f), k("Space", 32, 6.25f), k("Alt", 346, 1.25f), k("Ctrl", 345, 1.25f), gap(.5f),
              k("LMB", KeySetting.mouseCode(0), .65f), k("RMB", KeySetting.mouseCode(1), .65f), k("MMB", KeySetting.mouseCode(2), .65f),
              k("M4", KeySetting.mouseCode(3), .65f), k("M5", KeySetting.mouseCode(4), .65f) },
    };
    /** What each printable key says on this player's keyboard (AZERTY shows A where US has Q), read once a session. */
    private static final java.util.Map<Integer, String> PRINTED = new java.util.HashMap<>();

    /**
     * The cap's label: for letters, digits and punctuation, the character the player's own keyboard layout puts on
     * that key (the game's name for it, which follows the keyboard layout), so the map reads right on AZERTY, QWERTZ and the rest; the US label otherwise.
     */
    private static String capLabel(Cap c) {
        if (!net.evadeclient.util.Keys.isPrintable(c.code) || c.code == com.mojang.blaze3d.platform.InputConstants.KEY_SPACE) return c.label;
        return PRINTED.computeIfAbsent(c.code, code -> {
            try {
                String n = net.evadeclient.util.Keys.KEYBOARD.getOrCreate(code).getDisplayName().getString();
                return n == null || n.isBlank() || n.length() > 2 ? c.label : n.toUpperCase(java.util.Locale.ROOT);
            } catch (Throwable t) {
                return c.label;
            }
        });
    }

    private static final java.util.Set<Integer> ON_MAP = new java.util.HashSet<>();
    static { for (Cap[] row : LAYOUT) for (Cap c : row) if (c.code != GAP_CODE) ON_MAP.add(c.code); }

    /**
     * The keyboard map: every key shaded by what it does (free, in use, shared), with the number of bindings on a
     * shared key so the warning doesn't rest on colour alone. Bound keys that aren't on the map (arrows, numpad and
     * so on) follow as chips. Click a key to list what it does below; click it again to go back to the clashes.
     */
    private int renderKeyboard(GuiGraphics ctx, List<Binding> list, int top, int mx, int my) {
        java.util.Map<Integer, List<Binding>> on = new java.util.HashMap<>();
        java.util.Set<Integer> shared = new java.util.HashSet<>();
        for (Binding b : list) {
            if (!b.bound()) continue;
            on.computeIfAbsent(b.code(), c -> new ArrayList<>()).add(b);
            if (!Keybinds.conflicts(b, list).isEmpty()) shared.add(b.code());
        }
        int gapPx = 3;
        float u = (cw - 2) / 15f;
        int keyH = Math.max(18, Math.min(28, Math.round(u * 0.78f)));
        int y = top;
        for (Cap[] row : LAYOUT) {
            float x = cx;
            for (Cap c : row) {
                float w = c.w * u;
                if (c.code != GAP_CODE) drawCap(ctx, capLabel(c), c.code, on.get(c.code), shared.contains(c.code), Math.round(x),
                        y, Math.round(x + w) - gapPx, y + keyH, mx, my);
                x += w;
            }
            y += keyH + gapPx;
        }
        // Bound keys the map has no place for.
        List<Integer> other = new ArrayList<>();
        for (Integer code : on.keySet()) if (!ON_MAP.contains(code)) other.add(code);
        other.sort(Integer::compare);
        if (!other.isEmpty()) {
            y += Tokens.S2;
            int x = cx;
            for (int code : other) {
                String label = KeyChip.label(Keybinds.comboName(code, 0));
                int w = Math.max(Math.round(u), width(label, Role.TINY) + 14);
                if (x + w > cx + cw) { x = cx; y += keyH + gapPx; }
                drawCap(ctx, label, code, on.get(code), shared.contains(code), x, y, x + w, y + keyH, mx, my);
                x += w + gapPx;
            }
            y += keyH + gapPx;
        }
        // Legend: shape and number say it as well as colour.
        y += Tokens.S2;
        int lx = cx;
        lx = legend(ctx, lx, y, Tokens.N100, Tokens.N250, "Free");
        lx = legend(ctx, lx, y, Tokens.N250, 0, "In use");
        lx = legend(ctx, lx, y, Theme.alpha(Tokens.WARN, 0.25f), Tokens.WARN, "2  Shared (how many)");
        String help = pickedKey == Keys.NONE ? "Click a key to see what it does" : net.evadeclient.util.Lang.fmt("Showing {0} · click it again for clashes", Keybinds.comboName(pickedKey, 0));
        kit.textCentredY(ellipsize(help, Role.SMALL, cx + cw - lx - 8), Math.max(lx + 8, cx + cw - width(help, Role.SMALL)), y + 7, Tokens.N600, Role.SMALL);
        return y + 14 + Tokens.S4;
    }

    private int legend(GuiGraphics ctx, int x, int y, int fill, int ring, String label) {
        Paint.rect(ctx, x, y + 1, x + 12, y + 13, Tokens.R_XS, fill);
        if (ring != 0) Paint.ring(ctx, x, y + 1, x + 12, y + 13, Tokens.R_XS, ring, 1);
        kit.textCentredY(label, x + 17, y + 7, Tokens.N700, Role.SMALL);
        return x + 17 + width(label, Role.SMALL) + Tokens.S4;
    }

    private void drawCap(GuiGraphics ctx, String label, int code, List<Binding> on, boolean shared, int x1, int y1, int x2, int y2, int mx, int my) {
        int n = on == null ? 0 : on.size();
        String id = "cap:" + code;
        boolean hv = mouseIn(mx, my, x1, y1, x2, y2);
        float h = hover(id, hv);
        boolean picked = pickedKey == code;
        int fill = shared ? Theme.alpha(Tokens.WARN, 0.22f + 0.1f * h) : n > 0 ? Tokens.N250 : Tokens.N100;
        if (!shared && h > 0) fill = Theme.lerpColor(fill, Tokens.N300, h * 0.6f);
        Paint.rect(ctx, x1, y1, x2, y2, Tokens.R_XS, fill);
        if (shared) Paint.ring(ctx, x1, y1, x2, y2, Tokens.R_XS, Tokens.WARN, 1);
        else if (n == 0) Paint.ring(ctx, x1, y1, x2, y2, Tokens.R_XS, Tokens.N250, 1);
        if (picked) Paint.ring(ctx, x1 - 1, y1 - 1, x2 + 1, y2 + 1, Tokens.R_XS + 1, Tokens.A400, 2);
        int col = n == 0 ? Tokens.N600 : Tokens.N950;
        String shown = ellipsize(label, Role.TINY, x2 - x1 - 4);
        kit.textCentredY(shown, x1 + (x2 - x1 - width(shown, Role.TINY)) / 2, (y1 + y2) / 2f, col, Role.TINY);
        if (shared && n > 1 && x2 - x1 >= 22) {
            String c = String.valueOf(n);
            kit.textCentredY(c, x2 - 3 - width(c, Role.TINY), y1 + 6, Tokens.WARN, Role.TINY);
        }
        List<String> names = new ArrayList<>();
        if (on != null) for (Binding b : on) names.add(b.name() + (b.mods() != 0 ? " (" + b.keyText() + ")" : ""));
        String tip = names.isEmpty() ? label + ": free"
                : names.size() <= 4 ? String.join(", ", names) : net.evadeclient.util.Lang.fmt("{0} and {1} more", String.join(", ", names.subList(0, 3)), names.size() - 3);
        if (listening != null) kit.tooltip(id, net.evadeclient.util.Lang.fmt("Bind {0} to {1}", listening.name(), label), n == 0 ? "This key is free" : net.evadeclient.util.Lang.tr("Also on it") + ": " + tip, x1, y1, x2, y2);
        else kit.tooltip(id, tip, n == 0 ? null : shared ? "Shared: these can fire together. Click to list them." : "Click to list it below.", x1, y1, x2, y2);
        contentHit(id, x1, y1, x2, y2, btn -> {
            // Waiting for a key: clicking a key on the map binds it, the same as pressing it.
            if (listening != null) { bind(listening, code, 0); return; }
            pickedKey = picked || n == 0 ? Keys.NONE : code;
            scrollTarget = 0;
        });
    }

    /** Test hook: what the keyboard map would list for {@code code}. */
    public int pickKeyForTest(int code) {
        filter = 3;
        pickedKey = code;
        int n = 0;
        for (Object o : rows()) if (o instanceof Binding) n++;
        return n;
    }

    private void renderRow(GuiGraphics ctx, Binding b, List<Binding> list, int y, int mx, int my) {
        String key = b.kind() + ":" + b.name();
        int y2 = y + ROW_H - 2;
        boolean hv = mouseIn(mx, my, cx, y, cx + cw, y2);
        float h = hover("row:" + key, hv);
        rowSurface(cx, y, cx + cw, y2, h, false);
        List<Binding> clash = Keybinds.conflicts(b, list);
        boolean conflict = !clash.isEmpty();
        float mid = y + (ROW_H - 2) / 2f;
        int nameColor = b.game() ? Tokens.N800 : Tokens.N950;
        String name = ellipsize(b.name(), Role.BODY, nameCol - 12);
        kit.textCentredY(name, cx + 10, mid, nameColor, Role.BODY);
        int nx = cx + 10 + width(name, Role.BODY) + Tokens.S3;
        if (b.hold() && b.bound()) nx += Badge.draw(kit, nx, Math.round(mid - Badge.H / 2f), "Hold", Badge.Tone.NEUTRAL) + Tokens.S2;

        // Key chip in a fixed 96 slot after the name column, then reset, then who else is on the key.
        int slot = 96;
        int right = cx + 10 + nameCol + slot;
        // Key chip
        boolean l = listening != null && listening.owner() == b.owner();
        KeyChip.Mode mode = l ? KeyChip.Mode.LISTENING : conflict ? KeyChip.Mode.CONFLICT : b.bound() ? KeyChip.Mode.BOUND : KeyChip.Mode.NONE;
        String label = l && pendingModifier >= 0 ? Keybinds.modsPrefix(Keybinds.modifierOf(pendingModifier)) + "…" : KeyChip.label(b.keyText());
        String tip = null;
        if (conflict) {
            List<String> names = new ArrayList<>();
            for (Binding c : clash) names.add(c.name());
            tip = "Also bound to: " + String.join(", ", names);
        }
        int kw = Math.max(slot, KeyChip.width(kit, mode, label));
        right = cx + 10 + nameCol + kw;
        int x1 = right - kw;
        String id = "key:" + key;
        if (l && pendingModifier >= 0) {
            Paint.sunken(ctx, x1, mid - KeyChip.H / 2f, right, mid + KeyChip.H / 2f, Tokens.R_XS);
            Paint.ring(ctx, x1, mid - KeyChip.H / 2f, right, mid + KeyChip.H / 2f, Tokens.R_XS, Tokens.A400, 2);
            kit.textCentredY(label, x1 + (kw - width(label, Role.TINY)) / 2, mid, Tokens.N950, Role.TINY);
        } else {
            // Chips start at one x, so the key column lines up.
            int cwid = KeyChip.width(kit, mode, label);
            KeyChip.draw(kit, id, x1, Math.round(mid - KeyChip.H / 2f), mode, label, tip, () -> {});
            right = x1 + Math.max(cwid, 0);
        }
        contentHit(id, x1, Math.round(mid - KeyChip.H / 2f), right, Math.round(mid + KeyChip.H / 2f), btn -> clickKey(b, btn));
        int ax = x1 + kw + Tokens.S3;
        // Reset (only when it isn't at its default)
        if (!Keybinds.isDefault(b)) {
            Button.icon(kit, "reset:" + key, ax, Math.round(mid - 10), 20, "reset", "Reset to default", true, () -> {
                Keybinds.reset(b);
                refresh();
            });
            ax += 20 + Tokens.S3;
        }
        // Who else is on this key, in words (the warn chip carries the colour)
        if (conflict) {
            // The same sentence as the menu's conflict chip.
            String also = clash.size() > 1 ? net.evadeclient.util.Lang.fmt("Also bound to {0} and {1} more", clash.get(0).name(), clash.size() - 1) : net.evadeclient.util.Lang.fmt("Also bound to {0}", clash.get(0).name());
            int maxW = cx + cw - 10 - ax;
            if (maxW > 30) kit.textCentredY(ellipsize(also, Role.SMALL, maxW), ax, mid, Tokens.N700, Role.SMALL);
        }
    }

    private void clickKey(Binding b, int button) {
        if (listening != null && listening.owner() == b.owner()) {
            // A click while waiting: middle/side buttons bind where allowed, anything else cancels.
            if (button >= InputConstants.MOUSE_BUTTON_MIDDLE) bind(b, KeySetting.mouseCode(button), 0);
            else listening = null;
            return;
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (b.owner() == menuKey()) Keybinds.reset(b);
            else Keybinds.rebind(b, Keys.NONE);
            refresh();
            return;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            listening = b;
            pendingModifier = -1;
        }
    }

    private static Object menuKey() {
        ClientSettings cs = settings();
        return cs == null ? null : cs.menuKey;
    }

    /** Bind the listening entry to {@code code} with {@code mods} (mods only stick on mod binds). */
    private void bind(Binding b, int code, int mods) {
        listening = null;
        pendingModifier = -1;
        ClientSettings cs = settings();
        if (cs != null && b.owner() != cs.menuKey && !b.game() && code == cs.menuKey.get() && mods == 0) {
            Notifications.push("Keybinds", "That’s the Menu Key", false);
            return;
        }
        if (!Keybinds.rebind(b, code)) {
            Notifications.push("Keybinds", "Can’t bind that here", false);
            return;
        }
        if (b.owner() instanceof Module m) {
            m.setBindMods(mods);
            EvadeClient.config.save();
        }
        refresh();
        List<String> clash = new ArrayList<>();
        for (Binding o : bindings()) if (o.owner() == b.owner()) for (Binding c : Keybinds.conflicts(o, bindings())) clash.add(c.name());
        if (!clash.isEmpty()) Notifications.push(b.name(), net.evadeclient.util.Lang.fmt("Shares a key with {0}", String.join(", ", clash)), false);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (listening != null) {
            int key = input.key();
            if (key == InputConstants.KEY_ESCAPE) { listening = null; pendingModifier = -1; return true; }
            if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
                Binding b = listening;
                listening = null;
                if (b.owner() == menuKey()) Keybinds.reset(b); else Keybinds.rebind(b, Keys.NONE);
                refresh();
                return true;
            }
            if (Keybinds.modifierOf(key) != 0) {
                // Wait: either another key follows (a combo) or this modifier is released alone (bind to it).
                pendingModifier = key;
                return true;
            }
            int mods = 0;
            if (listening.kind() == Keybinds.Kind.MOD) {
                int m = input.modifiers();
                if ((m & InputConstants.MOD_CONTROL) != 0) mods |= Keybinds.CTRL;
                if ((m & InputConstants.MOD_SHIFT) != 0) mods |= Keybinds.SHIFT;
                if ((m & InputConstants.MOD_ALT) != 0) mods |= Keybinds.ALT;
            }
            bind(listening, key, mods);
            return true;
        }
        if (input.key() == InputConstants.KEY_ESCAPE && !searchFocused()) { onClose(); return true; }
        return super.keyPressed(input);
    }

    @Override
    public boolean keyReleased(KeyEvent input) {
        if (listening != null && pendingModifier >= 0 && input.key() == pendingModifier) {
            bind(listening, pendingModifier, 0);
            return true;
        }
        return super.keyReleased(input);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        boolean wasListening = listening != null;
        Binding before = listening;
        boolean handled = super.mouseClicked(click, doubled);
        // A click anywhere else cancels waiting for a key.
        if (wasListening && listening == before && before != null && !handled) listening = null;
        return handled;
    }

    /** Keys worth suggesting for a new bind, easiest to reach from WASD first. */
    private static final int[] NEAR_HAND = { KeySetting.mouseCode(3), KeySetting.mouseCode(4), // thumb buttons
            70 /*F*/, 67 /*C*/, 86 /*V*/, 71 /*G*/, 90 /*Z*/, 88 /*X*/, 66 /*B*/, 69 /*E*/, 82 /*R*/,
            81 /*Q*/, 84 /*T*/, 52 /*4*/, 53 /*5*/, 54 /*6*/, 72 /*H*/, 89 /*Y*/, 290, 291, 292, 293,
            // then the rest, nearest first, so there is always something to suggest
            85 /*U*/, 74 /*J*/, 78 /*N*/, 77 /*M*/, 55 /*7*/, 56 /*8*/, 73 /*I*/, 75 /*K*/, 79 /*O*/, 294, 295, 296, 297 };

    /** Up to {@code max} free keys from {@link #NEAR_HAND}, as names ("F, V, G"); empty when none is free. */
    String freeNearHand(int max) {
        java.util.Set<Integer> used = new java.util.HashSet<>();
        for (Binding b : bindings()) if (b.bound()) used.add(b.code());
        List<String> out = new ArrayList<>();
        for (int code : NEAR_HAND) {
            if (out.size() >= max) break;
            if (!used.contains(code)) out.add(Keybinds.comboName(code, 0));
        }
        return String.join(", ", out);
    }

    /** Test hook: the free-key suggestion shown while binding. */
    public String freeNearHandForTest() { return freeNearHand(3); }

    @Override protected int footerHeight() { return 30; }

    @Override
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {
        float mid = y + 15;
        String free = listening != null ? freeNearHand(3) : "";
        String hint = listening != null ? (free.isEmpty() ? "" : "Free and easy to reach: " + free + " · ")
                + (filter == 3 ? "Press a key or click one on the map" : "Press a key") + " · Ctrl, Shift or Alt with it for a combo · Esc cancels · Delete clears"
                : "Each mod’s page has its key too, set to toggle or hold.";
        Icons.draw(ctx, listening != null ? "keyboard" : "info", x1, Math.round(mid - 6), 12, listening != null ? Tokens.A400 : Tokens.N600);
        kit.textCentredY(ellipsize(hint, Role.SMALL, x2 - x1 - 18), x1 + 18, mid, Tokens.N700, Role.SMALL);
    }
}
