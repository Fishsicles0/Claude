package net.evadeclient.gui.serverui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.serverui.UiData;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.List;

/**
 * Opening a crate: a reel that runs past the prizes and slows to a stop, with the exact chance of everything the
 * crate can give under it. The server picks the prize before the reel starts and pays it whatever happens here, so
 * skipping, closing or losing connection changes nothing.
 */
public final class CrateScreen extends ServerScreen {
    /** How fast the reel dies down: x(t) = 1 - (1 + kt) e^-kt, a critically damped spring with no overshoot. */
    private static final double K = 7.2;
    private static final int CELL = 76, GAP = 6;

    private int spin;
    private long started;
    private boolean told;
    private final int[] lastCell = new int[8];

    public CrateScreen(long token, long skew, JsonObject data) {
        super(token, skew, data);
        changed();
    }

    @Override protected int prefWidth() { return 640; }
    @Override protected int prefHeight() { return 440; }
    @Override protected int footerHeight() { return 48; }

    @Override
    protected void changed() {
        JsonObject s = UiData.obj(data, "spin");
        int n = (int) UiData.num(s, "n", 0);
        if (s == null || n == spin) return;
        spin = n;
        told = false;
        java.util.Arrays.fill(lastCell, -1);
        // Paid already (the server's own timer was first), or motion is off: show the result at once.
        started = UiData.bool(s, "paid", false) || Motion.level() != Motion.Level.FULL ? 1 : System.currentTimeMillis();
        scrollTarget = 0;
    }

    private List<JsonObject> rails() { return UiData.list(UiData.obj(data, "spin"), "rails"); }

    private double length(int rail) {
        JsonObject s = UiData.obj(data, "spin");
        return Math.max(300, Math.min(15000, UiData.num(s, "ms", 5000))) + rail * Math.max(0, Math.min(2000, UiData.num(s, "gap", 400)));
    }

    /** 0..1 along the way for a reel. */
    private double along(int rail) { return started == 0 ? 0 : Math.min(1, (System.currentTimeMillis() - started) / length(rail)); }

    /** Seconds since a reel stopped, negative while it runs. */
    private double since(int rail) { return started == 0 ? -1 : (System.currentTimeMillis() - started - length(rail)) / 1000.0; }

    private static double ease(double t) { return (1 - (1 + K * t) * Math.exp(-K * t)) / (1 - (1 + K) * Math.exp(-K)); }

    public boolean running() { return !rails().isEmpty() && since(rails().size() - 1) < 0; }

    private void skip() {
        if (running()) started = System.currentTimeMillis() - (long) length(rails().size() - 1) - 1;
    }

    private static int tier(JsonObject p) {
        return switch (UiData.id(p, "tier")) {
            case "rare" -> Tokens.RARITY_RARE;
            case "epic" -> Tokens.RARITY_EPIC;
            case "legendary" -> Tokens.RARITY_LEGENDARY;
            case "mythic" -> Tokens.A400;
            default -> Tokens.RARITY_COMMON;
        };
    }

    private static String tierName(JsonObject p) {
        String t = UiData.id(p, "tier");
        return t.isEmpty() ? "Common" : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        List<JsonObject> prizes = UiData.list(data, "prizes"), rails = rails();
        int n = Math.max(1, Math.min(4, rails.size())), h = n == 1 ? 104 : n == 2 ? 70 : n == 3 ? 54 : 48, y = top + 2;
        if (!told && !rails.isEmpty() && !running()) {
            told = true;
            act("done", null);
        }
        for (int r = 0; r < n; r++) {
            rail(ctx, prizes, r < rails.size() ? rails.get(r) : null, r, cx, y, cw, h, n > 1);
            y += h + 6;
        }
        y += 4;
        int c = Math.max(1, (cw + GAP) / (190 + GAP)), w = (cw - (c - 1) * GAP) / c;
        List<JsonObject> won = running() || rails.size() < 2 ? List.of() : won();
        if (!won.isEmpty()) { // several reels are too small for whole names
            y = section("You won", String.valueOf(won.size()), cx, y) + 4;
            int k = won.size() == 4 ? 2 : c, kw = (cw - (k - 1) * GAP) / k;
            for (int i = 0; i < won.size(); i++) odds("w", won.get(i), cx + i % k * (kw + GAP), y + i / k * 34, kw);
            y += (won.size() + k - 1) / k * 34 + 4;
        }
        // What can come out, with the real chances. Sorted so the rare ones are easy to find.
        y = section("What's inside", String.valueOf(prizes.size()), cx, y) + 4;
        List<JsonObject> l = new java.util.ArrayList<>(prizes);
        l.sort(java.util.Comparator.comparingDouble(CrateScreen::chance));
        for (int i = 0; i < l.size(); i++) {
            int x = cx + i % c * (w + GAP), py = y + i / c * 34;
            if (inView(py, 30)) odds("p", l.get(i), x, py, w);
        }
        y += (l.size() + c - 1) / c * 34 + 4;
        String ways = UiData.str(data, "ways", 160), pity = UiData.str(data, "pity", 160);
        for (String s : new String[]{ways.isEmpty() ? "" : net.evadeclient.util.Lang.fmt("How to get keys: {0}", Character.toLowerCase(ways.charAt(0)) + ways.substring(1)), pity}) {
            if (s.isEmpty()) continue;
            kit.textCentredY(kit.ellipsize(s, Role.SMALL, cw), cx, y + 6, Tokens.N700, Role.SMALL);
            y += 13;
        }
        return y - top + 4;
    }

    /** Which prize a cell shows, or -1 for anything that isn't a number. */
    private static int index(com.google.gson.JsonElement e) {
        return e instanceof com.google.gson.JsonPrimitive p && p.isNumber() ? (int) p.getAsDouble() : -1;
    }

    private static double chance(JsonObject p) {
        try {
            return Double.parseDouble(UiData.str(p, "chance", 12).replace("%", "").strip());
        } catch (NumberFormatException e) {
            return 100;
        }
    }

    private void odds(String key, JsonObject p, int x, int y, int w) {
        String id = key + "#" + UiData.id(p, "id") + (key.equals("w") ? x + "," + y : "");
        JsonObject it = UiData.obj(p, "item");
        rowSurface(x, y, x + w, y + 30, hover(id, kit.hovered(id)), false);
        Paint.rect(kit.ctx, x + 1, y + 7, x + 3, y + 23, 1, tier(p));
        icon(kit.ctx, UiData.item(it), x + 9, y + 6, 18, false);
        String c = UiData.str(p, "chance", 12);
        int cwid = monoWidth(c, Role.LABEL);
        kit.textCentredY(kit.ellipsize(UiData.str(p, "name", 60), Role.LABEL, w - 34 - cwid - 16), x + 34, y + 15, Tokens.N950, Role.LABEL);
        mono(c, x + w - 8 - cwid, y + 15, Tokens.N800, Role.LABEL);
        contentHit(id, x, y, x + w, y + 30, b -> { });
        if (it != null) kit.tooltip(id, UiData.str(p, "name", 60), tierName(p) + "\n" + String.join("\n", UiData.itemLines(it)), x, Math.max(y, cy), x + w, Math.min(y + 30, cy + ch));
    }

    /** One reel. Before a key is used it drifts slowly past the prizes, so the crate is never a blank box. */
    private void rail(GuiGraphics ctx, List<JsonObject> prizes, JsonObject rail, int index, int x, int y, int w, int h, boolean small) {
        Paint.sunken(ctx, x, y, x + w, y + h, Tokens.R_MD);
        if (prizes.isEmpty()) return;
        int cell = small ? 60 : CELL, step = cell + GAP, mid = x + w / 2;
        JsonArray cells = rail != null && rail.get("cells") instanceof JsonArray a ? a : null;
        int stop = (int) UiData.num(rail, "stop", 0);
        double nudge = Math.max(-0.45, Math.min(0.45, UiData.num(rail, "nudge", 0))), since = since(index);
        double at; // which cell is under the marker
        if (cells == null) at = Motion.decorative() ? System.currentTimeMillis() % 600000 / 2600.0 : 0;
        else {
            at = ease(along(index)) * (stop + nudge);
            // it stops wherever it stops, then settles on the middle of the prize
            if (since >= 0) at = stop + nudge * Math.exp(-since * 9);
        }
        ctx.enableScissor(x + 2, y + 1, x + w - 2, y + h - 1);
        int from = (int) Math.floor(at) - w / 2 / step - 1, to = (int) Math.ceil(at) + w / 2 / step + 1;
        boolean done = cells != null && since >= 0;
        float win = done ? Motion.standard(Motion.clamp01((float) (since / 0.35))) : 0;
        for (int i = from; i <= to; i++) {
            JsonObject p;
            if (cells == null) p = prizes.get(Math.floorMod(i, prizes.size()));
            else {
                if (i < 0 || i >= cells.size()) continue;
                int k = index(cells.get(i));
                if (k < 0 || k >= prizes.size()) continue;
                p = prizes.get(k);
            }
            float px = (float) (mid + (i - at) * step - cell / 2.0);
            cell(ctx, p, px, y + 6, cell, h - 12, done && i == stop ? win : 0, done && i != stop ? 1 - 0.65f * win : cells == null ? 0.6f : 1);
        }
        ctx.disableScissor();
        int bg = Tokens.N150;
        Paint.hgradient(ctx, x + 1, y + 1, x + 60, y + h - 1, Tokens.R_MD, bg, Theme.alpha(bg, 0f));
        Paint.hgradient(ctx, x + w - 60, y + 1, x + w - 1, y + h - 1, Tokens.R_MD, Theme.alpha(bg, 0f), bg);
        if (cells != null && !done) {
            Paint.rect(ctx, mid - 0.5f, y + 2, mid + 0.5f, y + h - 2, 0, Theme.alpha(Tokens.LINE, 0.55f));
            int now = (int) Math.round(at);
            if (index < lastCell.length && now != lastCell[index]) {
                if (lastCell[index] >= 0) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.5f + index * 0.12f, 0.12f));
                lastCell[index] = now;
            }
        } else if (done && index < lastCell.length && lastCell[index] != -2) {
            lastCell[index] = -2;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f + index * 0.12f, 0.35f));
        }
    }

    private void cell(GuiGraphics ctx, JsonObject p, float x, float y, int w, int h, float win, float fade) {
        float f = Theme.fade;
        Theme.fade = f * fade;
        int c = tier(p);
        if (win > 0.01f) Paint.glow(kit, x + 4, y + 4, x + w - 4, y + h - 4, Tokens.R_SM, 9, Theme.alpha(c, 0.45f * win));
        Paint.surface(ctx, x, y, x + w, y + h, Tokens.R_SM, Tokens.E3.noAmbient(), 0, Float.NaN);
        if (win > 0.01f) Paint.ring(ctx, x, y, x + w, y + h, Tokens.R_SM, Theme.alpha(c, win), 1);
        Paint.rect(ctx, x + 8, y + h - 3, x + w - 8, y + h - 1, 1, c);
        boolean tall = h > 70;
        float s = tall ? 36 : 24;
        boolean named = tall || h > 44; // on the short reels the name would sit on the item; "You won" lists it below
        icon(ctx, UiData.item(UiData.obj(p, "item")), x + (w - s) / 2, y + (tall ? 10 : named ? 4 : (h - 4 - s) / 2), s, false);
        if (named) {
            List<String> lines = kit.wrap(UiData.str(p, "name", 60), Role.TINY, w - 8, tall ? 2 : 1);
            float ty = y + (tall ? 58 : h - 9);
            for (String l : lines) {
                kit.textCentredY(l, Math.round(x + (w - kit.width(l, Role.TINY)) / 2f), ty, Tokens.N900, Role.TINY);
                ty += 9;
            }
        }
        Theme.fade = f;
    }

    /** What the reels stopped on. */
    private List<JsonObject> won() {
        List<JsonObject> prizes = UiData.list(data, "prizes"), out = new java.util.ArrayList<>();
        for (JsonObject r : rails()) {
            int stop = (int) UiData.num(r, "stop", -1);
            if (!(r.get("cells") instanceof JsonArray a) || stop < 0 || stop >= a.size()) continue;
            int k = index(a.get(stop));
            if (k >= 0 && k < prizes.size()) out.add(prizes.get(k));
        }
        return out;
    }

    @Override
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {
        JsonObject o = UiData.obj(data, "open");
        int mid = y + footerHeight() / 2, right = x2;
        if (running()) {
            right = button("skip", "Skip (Space)", null, x2, mid - 10, SECONDARY, b -> skip());
        } else if (o != null) {
            boolean again = !rails().isEmpty();
            String label = again ? "Open another" : UiData.str(o, "label", 40);
            int w = Button.width(kit, label, Button.Size.MD, null, false) + 12;
            right = x2 - w;
            Button.draw(kit, "open", right, mid - Button.Size.MD.h / 2, w, Button.Size.MD, Button.Variant.PRIMARY, label, null, UiData.bool(o, "enabled", true) && !waiting(), this::open);
        }
        String s = running() ? "Good luck" : !rails().isEmpty() ? wonText() : UiData.str(o, "why", 100);
        if (s.isEmpty()) s = net.evadeclient.serverui.ServerUi.from();
        boolean won = !running() && !rails().isEmpty();
        kit.textCentredY(kit.ellipsize(s, won ? Role.STRONG : Role.SMALL, right - x1 - 12), x1, mid, won ? Tokens.N950 : Tokens.N700, won ? Role.STRONG : Role.SMALL);
    }

    private String wonText() {
        List<JsonObject> w = won();
        return w.size() == 1 ? net.evadeclient.util.Lang.fmt("You won {0}", UiData.str(w.get(0), "name", 60))
                : net.evadeclient.util.Lang.fmt("You won {0} prizes", w.size());
    }

    private void open() {
        JsonObject o = UiData.obj(data, "open");
        if (o != null && !running() && !waiting() && UiData.bool(o, "enabled", true)) act(UiData.id(o, "id"), null);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.key() == InputConstants.KEY_SPACE || isEnter(input.key()) && !tabbed()) {
            if (running()) skip();
            else if (isEnter(input.key())) open();
            return true;
        }
        return super.keyPressed(input);
    }

    /** Puts every reel {@code t} (0..1) of the way through its run, for screenshots. */
    public void seekForTest(double t) { started = System.currentTimeMillis() - (long) (length(0) * t); }
}
