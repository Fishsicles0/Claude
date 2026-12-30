package net.evadeclient.gui.serverui;

import com.google.gson.JsonObject;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Tabs;
import net.evadeclient.serverui.UiData;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.List;

/**
 * A menu the server composes from blocks: Container, Grid, Card, ItemDisplay, ProgressBar, Text, Badge, Stat, Row,
 * Button and TabBar. Events, warps, the realm picker, stats and every menu written as a file on the server use it, so
 * a new menu never needs a new client. Colours and type come from the theme; a server can only choose a tone.
 */
public final class TreeScreen extends ServerScreen {
    private static final int MAX_DEPTH = 12, PAD = 12;
    private int cards;

    public TreeScreen(long token, long skew, JsonObject data) { super(token, skew, data); }

    @Override protected int prefWidth() { return 700; }
    @Override protected int prefHeight() { return 440; }
    @Override protected boolean shrinkToContent() { return true; }

    private JsonObject root() {
        JsonObject r = UiData.obj(data, "root");
        return r == null ? new JsonObject() : r;
    }

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        cards = 0;
        JsonObject r = root();
        int h = height(r, cw, 0);
        draw(r, "r", cx, top + 2, cw, h, 0);
        return h + 6;
    }

    // ------------------------------------------------------------------ measuring

    private static String type(JsonObject n) { return UiData.id(n, "type"); }
    private static int gap(JsonObject n, int def) { return (int) Math.max(0, Math.min(40, UiData.num(n, "gap", def))); }
    private static boolean row(JsonObject n) { return UiData.id(n, "direction").equals("row"); }

    private static Role role(JsonObject n) {
        return switch (UiData.id(n, "role")) {
            case "heading" -> Role.TITLE;
            case "title" -> Role.STRONG;
            case "mono" -> Role.STRONG;
            case "muted" -> Role.SMALL;
            default -> Role.LABEL;
        };
    }

    private static int line(Role r) { return r == Role.TITLE ? 17 : r == Role.STRONG ? 13 : r == Role.LABEL ? 12 : 11; }

    private String words(JsonObject n) {
        String s = UiData.str(n, "text", 400);
        if (n.has("ends")) s = clock(secsTo(UiData.num(n, "ends", 0)));
        return s;
    }

    private static int icon(JsonObject n) { return (int) Math.max(12, Math.min(64, UiData.num(n, "size", 20))); }

    /** The width a block wants when nothing stretches it. */
    private int natural(JsonObject n, int depth) {
        if (depth > MAX_DEPTH) return 0;
        return switch (type(n)) {
            case "Text" -> mono(n) ? monoWidth(words(n), role(n)) : kit.width(words(n), role(n));
            case "Badge" -> Badge.width(kit, UiData.str(n, "text", 40));
            case "ItemDisplay" -> icon(n) + 12;
            case "Button" -> Button.width(kit, UiData.str(n, "label", 40), Button.Size.SM, null, false);
            case "Stat" -> 60;
            case "Container" -> {
                int w = 0;
                List<JsonObject> ks = UiData.list(n, "children");
                for (JsonObject k : ks) w = row(n) ? w + natural(k, depth + 1) : Math.max(w, natural(k, depth + 1));
                yield row(n) ? w + Math.max(0, ks.size() - 1) * gap(n, 8) : w;
            }
            default -> 120;
        };
    }

    private static boolean mono(JsonObject n) { return UiData.id(n, "role").equals("mono") || n.has("ends"); }

    /** The widths of a row's children: what they want, and the growing ones share what is left. */
    private int[] widths(List<JsonObject> ks, int w, int gap, int depth) {
        int[] out = new int[ks.size()];
        int used = Math.max(0, ks.size() - 1) * gap, grow = 0;
        for (int i = 0; i < out.length; i++) {
            if (UiData.bool(ks.get(i), "grow", false)) grow++;
            else used += out[i] = Math.min(w, natural(ks.get(i), depth + 1));
        }
        for (int i = 0; i < out.length; i++) if (UiData.bool(ks.get(i), "grow", false)) out[i] = Math.max(natural(ks.get(i), depth + 1) == 0 ? 0 : 20, (w - used) / grow);
        // never wider than the row: the widest gives way
        int over = Math.max(0, ks.size() - 1) * gap - w;
        for (int x : out) over += x;
        while (over > 0) {
            int big = 0;
            for (int i = 1; i < out.length; i++) if (out[i] > out[big]) big = i;
            if (out[big] <= 12) break;
            int cut = Math.min(over, Math.max(1, out[big] / 4));
            out[big] -= cut;
            over -= cut;
        }
        return out;
    }

    private int columns(JsonObject n, int w) {
        int min = (int) Math.max(40, Math.min(400, UiData.num(n, "min", 160))), gap = gap(n, 8), c = Math.max(1, (w + gap) / (min + gap));
        return Math.max(1, Math.min(c, Math.max(1, UiData.list(n, "children").size())));
    }

    private int height(JsonObject n, int w, int depth) {
        if (depth > MAX_DEPTH) return 0;
        switch (type(n)) {
            case "Text": {
                Role r = role(n);
                if (mono(n) || r != Role.LABEL) return line(r);
                return Math.max(1, kit.wrap(words(n), r, w, 4).size()) * line(r);
            }
            case "Badge": return Badge.H;
            case "ItemDisplay": return icon(n) + 12;
            case "Button": return UiData.bool(n, "wide", false) ? Button.Size.MD.h : Button.Size.SM.h;
            case "Stat": return 28;
            case "Row": return 16;
            case "ProgressBar": return 18;
            case "TabBar": {
                JsonObject t = tab(n);
                return Tabs.H + 10 + (t == null ? 0 : height(UiData.obj(t, "child"), w, depth + 1));
            }
            case "Grid": {
                List<JsonObject> ks = UiData.list(n, "children");
                int c = columns(n, w), gap = gap(n, 8), kw = (w - (c - 1) * gap) / c, h = 0;
                for (int i = 0; i < ks.size(); i += c) h += rowHeight(ks, i, c, kw, depth) + gap;
                return Math.max(0, h - gap);
            }
            case "Card":
            case "Container": {
                boolean card = type(n).equals("Card");
                List<JsonObject> ks = UiData.list(n, "children");
                int gap = gap(n, 8), h = 0;
                if (card) w -= 2 * PAD;
                if (!card && row(n)) {
                    int[] ws = widths(ks, w, gap, depth);
                    for (int i = 0; i < ws.length; i++) h = Math.max(h, height(ks.get(i), ws[i], depth + 1));
                    return h;
                }
                for (JsonObject k : ks) h += height(k, w, depth + 1) + gap;
                return Math.max(0, h - gap) + (card ? 2 * PAD : 0);
            }
            default: return 0;
        }
    }

    private int rowHeight(List<JsonObject> ks, int from, int c, int w, int depth) {
        int h = 0;
        for (int i = from; i < Math.min(ks.size(), from + c); i++) h = Math.max(h, height(ks.get(i), w, depth + 1));
        return h;
    }

    // ------------------------------------------------------------------ drawing

    private JsonObject tab(JsonObject n) {
        List<JsonObject> ts = UiData.list(n, "tabs");
        String want = kit.mem("tab#" + UiData.id(n, "id"), UiData.id(n, "selected"));
        for (JsonObject t : ts) if (UiData.id(t, "id").equals(want)) return t;
        return ts.isEmpty() ? null : ts.get(0);
    }

    private void draw(JsonObject n, String path, int x, int y, int w, int h, int depth) {
        if (n == null || depth > MAX_DEPTH) return;
        String key = path + (n.has("id") ? ":" + UiData.id(n, "id") : "");
        if (!type(n).equals("TabBar") && !type(n).equals("Grid") && !type(n).equals("Container") && !inView(y, Math.max(1, h))) { cards++; return; }
        switch (type(n)) {
            case "Text" -> text(n, x, y, w);
            case "Badge" -> Badge.draw(kit, x, y + (h - Badge.H) / 2, UiData.str(n, "text", 40), tone(UiData.id(n, "tone")));
            case "ItemDisplay" -> {
                int s = icon(n) + 12, iy = y + (h - s) / 2;
                Paint.rect(kit.ctx, x, iy, x + s, iy + s, Tokens.R_SM, Tokens.N150);
                icon(kit.ctx, UiData.item(UiData.obj(n, "item")), x + 6, iy + 6, s - 12, true);
            }
            case "Stat" -> {
                kit.textCentredY(kit.ellipsize(UiData.str(n, "label", 30), Role.TINY, w), x, y + 5, Tokens.N700, Role.TINY);
                String v = kit.ellipsize(UiData.str(n, "value", 30), Role.STRONG, w);
                mono(v, x, y + 19, Tokens.N950, Role.STRONG);
            }
            case "Row" -> {
                boolean me = UiData.bool(n, "me", false);
                if (me) Paint.rect(kit.ctx, x - 5, y, x + w + 5, y + 16, Tokens.R_XS, Tokens.N250);
                int tx = x;
                if (n.has("rank")) {
                    String r = String.valueOf((int) UiData.num(n, "rank", 0));
                    mono(r, x + 12 - monoWidth(r, Role.SMALL), y + 8, Tokens.N600, Role.SMALL);
                    tx = x + 20;
                }
                String v = UiData.str(n, "value", 24);
                int vw = monoWidth(v, Role.LABEL);
                kit.textCentredY(kit.ellipsize(UiData.str(n, "text", 60), Role.LABEL, x + w - vw - 6 - tx), tx, y + 8, me ? Tokens.N950 : Tokens.N900, Role.LABEL);
                mono(v, x + w - vw, y + 8, Tokens.N800, Role.LABEL);
            }
            case "ProgressBar" -> {
                String t = UiData.str(n, "text", 24);
                int tw = monoWidth(t, Role.SMALL);
                kit.textCentredY(kit.ellipsize(UiData.str(n, "label", 60), Role.SMALL, w - tw - 6), x, y + 5, Tokens.N800, Role.SMALL);
                mono(t, x + w - tw, y + 5, Tokens.N900, Role.SMALL);
                float v = kit.anim(key + "#v", (float) (UiData.num(n, "value", 0) / Math.max(1e-6, UiData.num(n, "max", 1))));
                bar(x, y + 13, w, v, toneColor(UiData.id(n, "tone"), Tokens.N900));
            }
            case "Button" -> {
                boolean wide = UiData.bool(n, "wide", false), on = UiData.bool(n, "enabled", true) && !waiting();
                Button.Size s = wide ? Button.Size.MD : Button.Size.SM;
                Button.Variant v = UiData.bool(n, "primary", false) ? Button.Variant.PRIMARY : Button.Variant.SECONDARY;
                int bw = wide ? w : Math.min(w, natural(n, depth)), by = y + (h - s.h) / 2;
                String label = UiData.str(n, "label", 40);
                Runnable go = () -> press(n);
                if (UiData.bool(n, "hold", false)) holdButton(key, x, by, bw, s, label, on, go);
                else Button.draw(kit, key, x, by, bw, s, v, label, null, on, go);
                tip(n, key, x, by, bw, s.h);
            }
            case "TabBar" -> {
                List<JsonObject> ts = UiData.list(n, "tabs");
                List<String> names = ts.stream().map(t -> UiData.str(t, "name", 30)).toList();
                JsonObject cur = tab(n);
                if (cur == null) return;
                String id = UiData.id(n, "id");
                Tabs.draw(kit, key + "#tabs", x, y, w, names, UiData.str(cur, "name", 30), s -> {
                    kit.remember("tab#" + id, UiData.id(ts.get(names.indexOf(s)), "id"));
                    scrollTarget = 0;
                    restartEntrance();
                });
                draw(UiData.obj(cur, "child"), key + "/" + UiData.id(cur, "id"), x, y + Tabs.H + 10, w, h - Tabs.H - 10, depth + 1);
            }
            case "Grid" -> {
                List<JsonObject> ks = UiData.list(n, "children");
                int c = columns(n, w), gap = gap(n, 8), kw = (w - (c - 1) * gap) / c;
                for (int i = 0; i < ks.size(); i += c) {
                    int rh = rowHeight(ks, i, c, kw, depth);
                    for (int j = i; j < Math.min(ks.size(), i + c); j++) draw(ks.get(j), key + "/" + j, x + (j - i) * (kw + gap), y, kw, rh, depth + 1);
                    y += rh + gap;
                }
            }
            case "Card" -> card(n, key, x, y, w, h, depth);
            case "Container" -> {
                List<JsonObject> ks = UiData.list(n, "children");
                int gap = gap(n, 8);
                if (row(n)) {
                    int[] ws = widths(ks, w, gap, depth);
                    for (int i = 0; i < ws.length; i++) {
                        int kh = height(ks.get(i), ws[i], depth + 1);
                        draw(ks.get(i), key + "/" + i, x, y + (h - kh) / 2, ws[i], kh, depth + 1);
                        x += ws[i] + gap;
                    }
                } else column(ks, key, x, y, w, y + h, gap, depth);
            }
            default -> { }
        }
    }

    /** Children under each other; a wide button at the end sits at the bottom, so cards in a row line up. */
    private void column(List<JsonObject> ks, String key, int x, int y, int w, int bottom, int gap, int depth) {
        for (int i = 0; i < ks.size(); i++) {
            JsonObject k = ks.get(i);
            int kh = height(k, w, depth + 1);
            if (i == ks.size() - 1 && UiData.bool(k, "wide", false)) y = Math.max(y, bottom - kh);
            draw(k, key + "/" + i, x, y, w, kh, depth + 1);
            y += kh + gap;
        }
    }

    private void card(JsonObject n, String key, int x, int y, int w, int h, int depth) {
        float in = enter(cards++), f = Theme.fade;
        Theme.fade = f * in;
        y += Math.round((1 - in) * 6);
        boolean link = n.has("action");
        int st = link ? kit.state(key, x, y, x + w, y + h, true) : 0;
        float hov = link ? kit.anim(key + "#h", (st & Kit.HOVER) != 0 ? 1 : 0) : 0;
        rowSurface(x, y, x + w, y + h, hov, false);
        String tone = UiData.id(n, "tone");
        if (!tone.isEmpty()) Paint.rect(kit.ctx, x, y + 9, x + 2, y + h - 9, 1, toneColor(tone, Tokens.N600));
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        if (link) contentHit(key, x, y, x + w, y + h, b -> press(n));
        column(UiData.list(n, "children"), key, x + PAD, y + PAD, w - 2 * PAD, y + h - PAD, gap(n, 8), depth);
        if (link) tip(n, key, x, y, w, h);
        Theme.fade = f;
    }

    private void text(JsonObject n, int x, int y, int w) {
        Role r = role(n);
        String role = UiData.id(n, "role"), s = words(n);
        int c = toneColor(UiData.id(n, "tone"), role.equals("muted") ? Tokens.N700 : role.equals("title") || role.equals("heading") || role.equals("mono") ? Tokens.N950 : Tokens.N800);
        if (mono(n)) {
            mono(s, x, y + line(r) / 2f, c, r);
            return;
        }
        if (r != Role.LABEL) {
            kit.textCentredY(kit.ellipsize(s, r, w), x, y + line(r) / 2f, c, r);
            return;
        }
        for (String l : kit.wrap(s, r, w, 4)) {
            kit.textCentredY(l, x, y + line(r) / 2f, c, r);
            y += line(r);
        }
    }

    private void tip(JsonObject n, String key, int x, int y, int w, int h) {
        String t = UiData.str(n, "tooltip", 160);
        if (!t.isEmpty()) kit.tooltip(key, t, null, x, Math.max(y, cy), x + w, Math.min(y + h, cy + ch));
    }

    private void press(JsonObject n) {
        Identifier s = Identifier.tryParse(UiData.id(n, "sound"));
        if (n.has("sound") && s != null) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(s), 1f, 0.5f));
        act(UiData.id(n, "action"), null);
    }
}
