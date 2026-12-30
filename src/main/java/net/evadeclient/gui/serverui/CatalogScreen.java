package net.evadeclient.gui.serverui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.EmptyState;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Segmented;
import net.evadeclient.serverui.UiData;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Kits, classes and shops: things to pick from on the left, the picked one in full on the right, with your player
 * wearing it, what is in it, and the one button that matters. Arrows move, Enter takes it, typing searches.
 */
public final class CatalogScreen extends ServerScreen {
    private static final int GAP = 8, CARD_H = 52, TALL_H = 80;
    /** Card height this frame: with room to spare, cards also say what each entry is. */
    private int cardH = CARD_H;
    private String selected = "", tab = "";
    private int qty = 0;
    private float turn = -28, spin = 1;
    private double dragX = Double.NaN;
    private int cols = 1;
    private long armed;

    public CatalogScreen(long token, long skew, JsonObject data) {
        super(token, skew, data);
        selected = UiData.id(data, "selected");
        List<JsonObject> es = UiData.list(data, "entries"), tabs = UiData.list(data, "tabs");
        if (!tabs.isEmpty()) tab = UiData.id(tabs.get(0), "id");
        JsonObject s = find(selected);
        if (s != null && !tabs.isEmpty() && !tab.equals("all")) tab = UiData.id(s, "tab");
        if (s == null && !es.isEmpty()) selected = UiData.id(es.get(0), "id");
    }

    @Override protected int prefWidth() { return 780; }
    @Override protected int prefHeight() { return 470; }
    @Override protected boolean hasSearch() { return true; }

    private JsonObject find(String id) {
        for (JsonObject e : UiData.list(data, "entries")) if (UiData.id(e, "id").equals(id)) return e;
        return null;
    }

    private List<JsonObject> shown() {
        List<JsonObject> all = UiData.list(data, "entries");
        if (!search.isBlank()) { // a search looks through every tab
            record Hit(JsonObject e, int s) {}
            List<Hit> hits = new ArrayList<>();
            for (JsonObject e : all) {
                int s = match(search, UiData.str(e, "name", 60), UiData.str(e, "about", 300));
                if (s > 0) hits.add(new Hit(e, s));
            }
            hits.sort(Comparator.comparingInt((Hit h) -> -h.s));
            return hits.stream().map(Hit::e).toList();
        }
        if (tab.isEmpty() || tab.equals("all")) return all;
        return all.stream().filter(e -> UiData.id(e, "tab").equals(tab)).toList();
    }

    @Override
    protected void searchChanged() {
        super.searchChanged();
        List<JsonObject> l = shown();
        if (!search.isBlank() && !l.isEmpty()) pick(UiData.id(l.get(0), "id"));
    }

    private void pick(String id) {
        if (id.equals(selected)) return;
        selected = id;
        qty = 0;
        armed = 0;
        kit.snapAnim("doll", 0);
    }

    @Override
    protected void renderToolbar(GuiGraphics ctx, int x, int y, int right, int mx, int my) {
        List<JsonObject> tabs = UiData.list(data, "tabs");
        if (tabs.size() < 2) return;
        List<String> names = tabs.stream().map(t -> UiData.str(t, "name", 24)).toList();
        String cur = names.get(0);
        for (JsonObject t : tabs) if (UiData.id(t, "id").equals(tab)) cur = UiData.str(t, "name", 24);
        int w = Segmented.width(kit, names);
        if (w > right - x) return;
        Segmented.draw(kit, "tabs", right - w, y + 1, names, cur, true, n -> {
            tab = UiData.id(tabs.get(names.indexOf(n)), "id");
            setSearch("");
            scrollTarget = 0;
            restartEntrance();
            List<JsonObject> l = shown();
            if (!l.isEmpty() && l.stream().noneMatch(e -> UiData.id(e, "id").equals(selected))) pick(UiData.id(l.get(0), "id"));
        });
    }

    private int inspectorW() { return compactLayout() ? 190 : 236; }

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        int listW = cw - inspectorW() - Tokens.S6;
        List<JsonObject> l = shown();
        cols = Math.max(1, (listW + GAP) / (150 + GAP));
        int w = (listW - (cols - 1) * GAP) / cols, y = top + 2, rows = (l.size() + cols - 1) / cols;
        // by the whole menu, not the search result, so cards don't change size while you type
        int most = (UiData.list(data, "entries").size() + cols - 1) / cols;
        cardH = most * (TALL_H + GAP) <= ch && UiData.list(data, "entries").stream().anyMatch(e -> e.has("about")) ? TALL_H : CARD_H;
        if (l.isEmpty()) EmptyState.draw(kit, "none", cx + listW / 2, cy + 40, "search", "Nothing matches", "Try another word.", "Clear search", () -> setSearch(""));
        for (int i = 0; i < l.size(); i++) {
            int x = cx + i % cols * (w + GAP), cyy = y + i / cols * (cardH + GAP);
            if (inView(cyy, cardH)) card(l.get(i), i, x, cyy, w);
        }
        inspector(ctx, cx + cw - inspectorW(), cy, inspectorW(), ch);
        return l.isEmpty() ? 0 : 4 + rows * (cardH + GAP) - GAP;
    }

    private void card(JsonObject e, int i, int x, int y, int w) {
        String id = UiData.id(e, "id"), key = "e#" + id;
        boolean on = id.equals(selected);
        int st = kit.state(key, x, y, x + w, y + cardH, true);
        float h = kit.anim(key + "#h", (st & Kit.HOVER) != 0 ? 1 : 0), in = enter(i), f = Theme.fade;
        Theme.fade = f * in;
        int dy = Math.round((1 - in) * 6);
        y += dy;
        rowSurface(x, y, x + w, y + cardH, h, on);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, y, x + w, y + cardH, Tokens.R_SM, Tokens.FOCUS_RING);
        Paint.rect(kit.ctx, x + 9, y + 10, x + 41, y + 42, Tokens.R_SM, Tokens.N150);
        icon(UiData.item(UiData.obj(e, "icon")), x + 13, y + 14, 24);
        int tx = x + 50, tw = w - 58;
        kit.textCentredY(kit.ellipsize(UiData.str(e, "name", 60), Role.STRONG, tw), tx, y + 17, Tokens.N950, Role.STRONG);
        second(e, tx, y + 34, tw);
        if (cardH == TALL_H) {
            int ly = y + 51;
            for (String line : kit.wrap(UiData.str(e, "about", 300), Role.SMALL, w - 18, 2)) {
                kit.textCentredY(line, x + 9, ly, Tokens.N700, Role.SMALL);
                ly += 11;
            }
        }
        JsonObject p = UiData.obj(e, "progress");
        if (p != null) bar(x + 9, y + cardH - 6, w - 18, (float) (UiData.num(p, "value", 0) / Math.max(1, UiData.num(p, "max", 1))), Tokens.N700);
        Theme.fade = f;
        contentHit(key, x, y, x + w, y + cardH, b -> {
            pick(id);
            if (kit.mem("dbl", "").equals(id) && System.currentTimeMillis() - kit.mem("dblAt", 0L) < 300 && !hold(primary(e))) run(e);
            kit.remember("dbl", id);
            kit.remember("dblAt", System.currentTimeMillis());
        });
    }

    /** The card's second line: a countdown, a price or the state, whichever says most. */
    private void second(JsonObject e, int x, float y, int w) {
        JsonObject cd = UiData.obj(e, "cooldown"), st = UiData.obj(e, "state");
        double ends = UiData.num(cd, "ends", 0);
        if (cd != null && secsTo(ends) > 0) {
            mono(clock(secsTo(ends)), x, y, Tokens.WARN, Role.LABEL);
            return;
        }
        if (e.has("cost")) {
            String c = String.valueOf((int) UiData.num(e, "cost", 0)), u = UiData.str(e, "unit", 16);
            boolean poor = UiData.num(data, "funds", Double.MAX_VALUE) < UiData.num(e, "cost", 0);
            mono(c, x, y, poor ? Tokens.N600 : Tokens.N900, Role.LABEL);
            int cwid = monoWidth(c, Role.LABEL) + 4;
            kit.textCentredY(u, x + cwid, y, Tokens.N700, Role.SMALL);
            if (e.has("badge")) kit.textCentredY(kit.ellipsize(UiData.str(e, "badge", 30), Role.SMALL, w - cwid - kit.width(u, Role.SMALL) - 6), x + cwid + kit.width(u, Role.SMALL) + 6, y, Tokens.A400, Role.SMALL);
            return;
        }
        if (st != null) kit.textCentredY(kit.ellipsize(UiData.str(st, "text", 40), Role.SMALL, w), x, y, toneColor(UiData.id(st, "tone"), Tokens.N700), Role.SMALL);
    }

    // ------------------------------------------------------------------ the picked one

    private void inspector(GuiGraphics ctx, int x, int y, int w, int h) {
        JsonObject e = find(selected);
        Paint.surface(ctx, x, y, x + w, y + h - 2, Tokens.R_MD, Tokens.E2.noAmbient(), 0, Float.NaN);
        if (e == null) return;
        int pad = 12, ix = x + pad, iw = w - 2 * pad, ty = y + pad;
        String name = UiData.str(e, "name", 60);
        JsonObject st = UiData.obj(e, "state");
        String badge = st == null ? "" : UiData.str(st, "text", 26);
        int bw = badge.isEmpty() ? 0 : Badge.width(kit, badge);
        boolean fits = kit.width(name, Role.TITLE) + bw + 8 <= iw;
        for (String line : kit.wrap(name, Role.TITLE, iw, 2)) {
            kit.textCentredY(line, ix, ty + 7, Tokens.N950, Role.TITLE);
            ty += 16;
        }
        ty -= 16;
        if (bw > 0 && fits) Badge.draw(kit, ix + iw - bw, ty, badge, tone(UiData.id(st, "tone")));
        ty += 20;
        if (bw > 0 && !fits) { Badge.draw(kit, ix, ty, badge, tone(UiData.id(st, "tone"))); ty += 19; }

        // From the bottom up: the button, the price, then what is left goes to the picture.
        int by = y + h - 2 - pad;
        JsonObject act = primary(e);
        if (act != null) by = action(e, act, ix, by, iw);
        List<JsonObject> items = UiData.list(e, "items");
        int well = 20, per = Math.max(1, (iw + 3) / (well + 3)), rows = Math.min(2, (items.size() + per - 1) / per);
        if (h < 260) rows = Math.min(rows, 1);
        if (rows > 0) {
            by -= rows * (well + 3) + 5;
            for (int i = 0; i < Math.min(items.size(), rows * per); i++) {
                int px = ix + i % per * (well + 3), py = by + i / per * (well + 3);
                if (i == rows * per - 1 && items.size() > rows * per) {
                    Paint.rect(ctx, px, py, px + well, py + well, Tokens.R_XS, Tokens.N150);
                    String more = "+" + (items.size() - i);
                    mono(more, px + (well - monoWidth(more, Role.TINY)) / 2, py + well / 2f, Tokens.N800, Role.TINY);
                } else itemWell("i#" + i, items.get(i), px, py, well);
            }
            by -= 6;
        }
        List<JsonObject> stats = UiData.list(e, "stats");
        if (!stats.isEmpty()) {
            by -= 26;
            int n = Math.min(3, stats.size());
            for (int i = 0; i < n; i++) {
                int sx = ix + iw * i / n;
                kit.textCentredY(kit.ellipsize(UiData.str(stats.get(i), "label", 20), Role.TINY, iw / n - 4), sx, by + 4, Tokens.N700, Role.TINY);
                mono(kit.ellipsize(UiData.str(stats.get(i), "value", 14), Role.STRONG, iw / n - 4), sx, by + 16, Tokens.N950, Role.STRONG);
            }
            by -= 8;
        }
        JsonObject pr = UiData.obj(e, "progress");
        if (pr != null) {
            by -= 18;
            kit.textCentredY(UiData.str(pr, "label", 40), ix, by + 4, Tokens.N800, Role.SMALL);
            String t = UiData.str(pr, "text", 24);
            mono(t, ix + iw - monoWidth(t, Role.SMALL), by + 4, Tokens.N700, Role.SMALL);
            bar(ix, by + 11, iw, (float) (UiData.num(pr, "value", 0) / Math.max(1, UiData.num(pr, "max", 1))), Tokens.N800);
            by -= 6;
        }
        String about = UiData.str(e, "about", 400);
        if (!about.isEmpty()) {
            int room = by - ty, max = room > 200 ? 5 : room > 150 ? 3 : 2;
            for (String line : kit.wrap(about, Role.SMALL, iw, max)) {
                kit.textCentredY(line, ix, ty + 5, Tokens.N800, Role.SMALL);
                ty += 11;
            }
            ty += 4;
        }
        if (by - ty >= 46) picture(ctx, e, ix, ty, ix + iw, by);
    }

    private void picture(GuiGraphics ctx, JsonObject e, int x1, int y1, int x2, int y2) {
        JsonObject pv = UiData.obj(e, "preview");
        float midX = (x1 + x2) / 2f;
        if (pv == null || minecraft == null || minecraft.player == null) {
            float s = Math.min(72, Math.min(y2 - y1 - 8, 72));
            Paint.rect(ctx, x1, y1, x2, y2, Tokens.R_SM, Tokens.N150);
            icon(UiData.item(UiData.obj(e, "icon")), midX - s / 2, (y1 + y2) / 2f - s / 2, s);
            return;
        }
        Paint.rect(ctx, x1, y1, x2, y2, Tokens.R_SM, Tokens.N150);
        ItemStack[] armour = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
        if (pv.get("armor") instanceof JsonArray a) for (int i = 0; i < 4 && i < a.size(); i++) if (a.get(i) instanceof JsonObject o) armour[i] = UiData.item(o);
        ItemStack hand = pv.get("hand") instanceof JsonObject o ? UiData.item(o) : ItemStack.EMPTY;
        boolean dragging = "doll".equals(kit.draggingId());
        if (!dragging) dragX = Double.NaN;
        // Turns slowly by itself; a drag takes over, and it eases back into its turn afterwards.
        spin = dragging ? 0 : Math.min(1, spin + dt * 0.5f);
        if (Motion.decorative()) turn += dt * 24 * spin;
        float size = Math.min((y2 - y1) * 0.43f, (x2 - x1) * 0.62f);
        Doll.draw(ctx, x1, y1, x2, y2, size, turn, armour, hand);
        kit.hit("doll", x1, y1, x2, y2, (b, px, py) -> { }, false);
        kit.onDrag("doll", (px, py) -> {
            if (!Double.isNaN(dragX)) turn += (float) (px - dragX) * 1.6f;
            dragX = px;
        });
    }

    // ------------------------------------------------------------------ taking it

    private static JsonObject primary(JsonObject e) {
        if (e == null) return null;
        List<JsonObject> a = UiData.list(e, "actions");
        for (JsonObject x : a) if (UiData.bool(x, "primary", false)) return x;
        return a.isEmpty() ? null : a.get(0);
    }

    private static boolean hold(JsonObject a) { return a != null && UiData.bool(a, "hold", false); }

    /** The amounts a shop offers: numbers, and "fill" for as many as fit. */
    private static List<String> amounts(JsonObject a) {
        List<String> out = new ArrayList<>();
        if (a.get("qty") instanceof JsonArray q) for (JsonElement x : q) if (x instanceof JsonPrimitive p && out.size() < 5) out.add(p.getAsString());
        return out;
    }

    private boolean ready(JsonObject e, JsonObject a) {
        JsonObject cd = UiData.obj(e, "cooldown");
        return UiData.bool(a, "enabled", true) && (cd == null || secsTo(UiData.num(cd, "ends", 0)) == 0) && !waiting();
    }

    /** Draws the button (and amounts and total) ending at {@code bottom}; returns the top of what it used. */
    private int action(JsonObject e, JsonObject a, int x, int bottom, int w) {
        List<String> amounts = amounts(a);
        if (qty >= amounts.size()) qty = 0;
        int y = bottom - Button.Size.LG.h;
        String label = UiData.str(a, "label", 40);
        JsonObject cd = UiData.obj(e, "cooldown");
        long left = cd == null ? 0 : secsTo(UiData.num(cd, "ends", 0));
        if (left > 0) label = net.evadeclient.util.Lang.fmt("Ready in {0}", clock(left));
        else if (hold(a)) label = net.evadeclient.util.Lang.fmt("Hold to {0}", label.toLowerCase(java.util.Locale.ROOT));
        if (armed != 0 && System.currentTimeMillis() - armed > 3000) armed = 0;
        if (armed != 0) label = "Press Enter again";
        boolean ok = ready(e, a);
        if (hold(a) && armed == 0) holdButton("go", x, y, w, Button.Size.LG, label, ok, () -> run(e));
        else Button.draw(kit, "go", x, y, w, Button.Size.LG, Button.Variant.PRIMARY, label, null, ok, () -> run(e));
        y -= 6;
        String why = UiData.str(e, "why", 80);
        if (!why.isEmpty() && left == 0) {
            y -= 12;
            kit.textCentredY(kit.ellipsize(why, Role.SMALL, w), x, y + 5, Tokens.N700, Role.SMALL);
        } else if (ok && armed == 0 && !compactLayout()) {
            y -= 12;
            String hint = hold(a) ? "Or press Enter twice" : "Or press Enter";
            kit.textCentredY(hint, x + (w - kit.width(hint, Role.TINY)) / 2, y + 6, Tokens.N600, Role.TINY);
        }
        if (e.has("cost")) {
            if (amounts.size() > 1) {
                List<String> names = amounts.stream().map(q -> q.equals("fill") ? "Fill" : q + "x").toList();
                y -= Segmented.H + 4;
                Segmented.draw(kit, "qty", x, y, names, names.get(qty), true, n -> { qty = names.indexOf(n); armed = 0; });
            }
            y -= 16;
            double cost = UiData.num(e, "cost", 0), funds = UiData.num(data, "funds", 0);
            String q = amounts.isEmpty() ? "1" : amounts.get(qty);
            long n = q.equals("fill") ? Math.min(64, cost <= 0 ? 64 : (long) (funds / cost)) : Math.round(Double.parseDouble(q.matches("\\d{1,4}") ? q : "1"));
            String total = q.equals("fill") ? "up to " + Math.round(cost * n) : String.valueOf(Math.round(cost * n)), unit = " " + UiData.str(e, "unit", 16);
            kit.textCentredY("Total", x, y + 7, Tokens.N700, Role.SMALL);
            int uw = kit.width(unit, Role.SMALL), tw = monoWidth(total, Role.STRONG);
            mono(total, x + w - uw - tw - 2, y + 7, cost * n > funds ? Tokens.WARN : Tokens.N950, Role.STRONG);
            kit.textCentredY(unit, x + w - uw, y + 7, Tokens.N700, Role.SMALL);
            if (e.has("was")) {
                String was = "was " + (int) UiData.num(e, "was", 0) + " each";
                kit.textCentredY(was, x + kit.width("Total", Role.SMALL) + 8, y + 7, Tokens.N600, Role.SMALL);
            }
            y -= 4;
        }
        return y;
    }

    private void run(JsonObject e) {
        JsonObject a = primary(e);
        if (a == null || !ready(e, a)) return;
        armed = 0;
        JsonObject args = null;
        List<String> amounts = amounts(a);
        if (!amounts.isEmpty()) {
            args = new JsonObject();
            String q = amounts.get(Math.min(qty, amounts.size() - 1));
            if (q.matches("\\d{1,4}")) args.addProperty("qty", Integer.parseInt(q));
            else args.addProperty("qty", q);
        }
        act(UiData.id(a, "id"), args);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (isEnter(key) && !tabbed()) {
            JsonObject e = find(selected), a = primary(e);
            if (a != null && ready(e, a)) {
                if (hold(a) && armed == 0) armed = System.currentTimeMillis();
                else run(e);
            }
            return true;
        }
        int step = key == InputConstants.KEY_DOWN ? cols : key == InputConstants.KEY_UP ? -cols : searchFocused() ? 0
                : key == InputConstants.KEY_RIGHT ? 1 : key == InputConstants.KEY_LEFT ? -1 : 0;
        if (step != 0) {
            List<JsonObject> l = shown();
            int at = 0;
            for (int i = 0; i < l.size(); i++) if (UiData.id(l.get(i), "id").equals(selected)) at = i;
            int to = at + step;
            if (to >= 0 && to < l.size()) {
                pick(UiData.id(l.get(to), "id"));
                int y = to / cols * (cardH + GAP);
                if (y < scrollTarget) scrollTarget = y;
                else if (y + cardH + GAP > scrollTarget + ch) scrollTarget = y + cardH + GAP - ch;
            }
            return true;
        }
        return super.keyPressed(input);
    }

    public String selectedForTest() { return selected; }
}
