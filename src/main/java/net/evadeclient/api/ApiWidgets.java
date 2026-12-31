package net.evadeclient.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.evadeclient.EvadeClient;
import net.evadeclient.hud.Hud;
import net.evadeclient.hud.HudDraw;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.visuals.Scoreboard;
import net.evadeclient.util.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Small HUD widgets a server can show: balances ({@code economy.set / clear}, e.g. "Coins 1,250") and timers
 * ({@code timer.set / clear}, counting down to an event or up from a start). Text the server chooses, drawn on the
 * right side of the screen. Bars ({@code meter.set / clear}, a class's energy) are kept here and drawn by the Energy Bar
 * widget ({@link net.evadeclient.module.hud.EnergyBarHud}). Nothing here reads the game.
 */
public final class ApiWidgets {
    /** A balance line. */
    public record Balance(String id, String label, String value, int color) {}

    /** A timer: counts down to {@code end}, or (up) from {@code start}. Times are currentTimeMillis values. */
    public record Timer(String id, String label, long start, long end, boolean up, int color) {
        public long seconds(long now) {
            return up ? Math.max(0, (now - start) / 1000) : Math.max(0, (end - now + 999) / 1000);
        }
    }

    /**
     * A bar that fills or drains by itself, such as a class's energy: {@code perSecond} on top of the value last sent.
     * {@code marks} are the amounts worth waiting for (what abilities cost), lowest first.
     */
    public record Meter(String id, String label, double value, double max, double perSecond, long at, int color, List<Double> marks) {
        public double now(long now) { return Math.max(0, Math.min(max, value + perSecond * (now - at) / 1000.0)); }
    }

    static final int MAX = 4, MAX_MARKS = 8;
    static final double MAX_SECONDS = 24 * 3600;
    private static final Map<String, Balance> balances = new LinkedHashMap<>();
    private static final Map<String, Timer> timers = new LinkedHashMap<>();
    private static final Map<String, Meter> meters = new LinkedHashMap<>();

    private ApiWidgets() {}

    static boolean handle(String type, JsonObject o) {
        String id = ApiJson.id(o);
        switch (type) {
            case "economy.set" -> {
                if (id == null) return false;
                String label = ApiJson.str(o, "label", "", 24);
                JsonElement v = o.get("value");
                String value;
                if (v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber()) {
                    double d = v.getAsDouble();
                    if (!Double.isFinite(d)) return false;
                    value = d == Math.rint(d) && Math.abs(d) < 1e15 ? String.format(Locale.ROOT, "%,d", (long) d) : String.format(Locale.ROOT, "%,.2f", d);
                } else value = ApiJson.str(o, "value", "", 32);
                if (value.isEmpty()) return balances.remove(id) != null;
                if (!balances.containsKey(id) && balances.size() >= MAX) return false;
                balances.put(id, new Balance(id, label, value, ApiJson.color(o, "color", 0xFFFFD866)));
                return true;
            }
            case "economy.clear" -> {
                if (id == null) balances.clear(); else balances.remove(id);
                return true;
            }
            case "timer.set" -> {
                if (id == null) return false;
                String label = ApiJson.str(o, "label", "", 24);
                boolean up = "up".equalsIgnoreCase(ApiJson.str(o, "mode", "down", 8));
                double secs = Math.min(MAX_SECONDS, Math.max(0, ApiJson.num(o, "seconds", 0)));
                if (!up && secs <= 0) return timers.remove(id) != null;
                if (!timers.containsKey(id) && timers.size() >= MAX) return false;
                long now = System.currentTimeMillis();
                // Counting up: "seconds" is how far it has already run.
                timers.put(id, up ? new Timer(id, label, now - Math.round(secs * 1000), 0, true, ApiJson.color(o, "color", 0xFFFFFFFF))
                        : new Timer(id, label, now, now + Math.round(secs * 1000), false, ApiJson.color(o, "color", 0xFFFFFFFF)));
                ServerLook.offer();
                return true;
            }
            case "timer.clear" -> {
                if (id == null) timers.clear(); else timers.remove(id);
                return true;
            }
            case "meter.set" -> {
                if (id == null) return false;
                double max = ApiJson.num(o, "max", 100);
                if (!(max > 0) || max > 1e9) return false;
                if (!meters.containsKey(id) && meters.size() >= MAX) return false;
                meters.put(id, new Meter(id, ApiJson.str(o, "label", "", 24), Math.max(0, Math.min(max, ApiJson.num(o, "value", 0))), max,
                        Math.max(-max, Math.min(max, ApiJson.num(o, "perSecond", 0))), System.currentTimeMillis(), ApiJson.color(o, "color", 0xFFFFD866),
                        marks(o, max)));
                ServerLook.offer();
                return true;
            }
            case "meter.clear" -> {
                if (id == null) meters.clear(); else meters.remove(id);
                return true;
            }
            default -> { return false; }
        }
    }

    /** The marks strictly inside the bar, sorted, without doubles. */
    private static List<Double> marks(JsonObject o, double max) {
        if (!(o.get("marks") instanceof JsonArray a)) return List.of();
        java.util.TreeSet<Double> out = new java.util.TreeSet<>();
        for (JsonElement e : a) {
            if (out.size() >= MAX_MARKS) break;
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) continue;
            double d = e.getAsDouble();
            if (d > 0 && d < max) out.add(d);
        }
        return List.copyOf(out);
    }

    public static List<Balance> balances() { return new ArrayList<>(balances.values()); }

    public static List<Timer> timers() { return new ArrayList<>(timers.values()); }

    public static List<Meter> meters() { return new ArrayList<>(meters.values()); }

    /** "4:05", "1:02:03". */
    public static String clock(long s) {
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Draws the widgets on the right, a little above the middle. Countdowns that reached zero stay at 0:00 for 3 s. */
    static void render(GuiGraphics ctx) {
        if (balances.isEmpty() && timers.isEmpty() || !ServerLook.timers()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        timers.values().removeIf(t -> !t.up() && now > t.end() + 3000);
        List<String[]> rows = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (Balance b : balances.values()) { rows.add(new String[]{b.label(), b.value()}); colors.add(b.color()); }
        for (Timer t : timers.values()) { rows.add(new String[]{t.label(), clock(t.seconds(now))}); colors.add(t.color()); }
        if (rows.isEmpty()) return;
        var font = HudElementModule.hudFont(ctx);
        int w = 0;
        for (String[] r : rows) w = Math.max(w, mc.font.width(label(r[0], font)) + (r[0].isEmpty() ? 0 : 10) + HudDraw.numWidth(r[1], true));
        int h = rows.size() * 12 + 6, x2 = ctx.guiWidth() - 6, x1 = x2 - w - 12;
        int y = top(ctx.guiWidth(), ctx.guiHeight(), h, x1);
        String style = Theme.hudStyle;
        try {
            Theme.hudStyle = "Obsidian"; // the look of Evade's own HUD cards
            HudDraw.panel(ctx, x1, y, x2 - x1, h);
        } finally {
            Theme.hudStyle = style;
        }
        for (int i = 0; i < rows.size(); i++) {
            String[] r = rows.get(i);
            int ty = y + 5 + i * 12;
            if (!r[0].isEmpty()) HudDraw.text(ctx, mc.font, label(r[0], font), x1 + 6, ty, 0xFFB4BAC6, false);
            HudDraw.text(ctx, mc.font, HudDraw.num(r[1], true), x2 - 6 - HudDraw.numWidth(r[1], true), ty, colors.get(i), false);
        }
    }

    private static Component label(String s, Style font) { return Component.literal(s).setStyle(font); }

    /**
     * A little above the middle; where the server's sidebar or one of the player's own widgets (a Minimap on the right)
     * already is, right above or else below them.
     */
    private static int top(int screenW, int screenH, int h, int x1) {
        int y = Math.max(2, screenH / 2 - 34 - h / 2);
        if (EvadeClient.modules == null) return lastTop = y;
        float k = Hud.scale();
        int hudW = Math.round(screenW / k), hudH = Math.round(screenH / k);
        List<int[]> taken = new ArrayList<>(); // top and bottom of everything in this column
        var board = EvadeClient.modules.get(Scoreboard.class);
        int[] o = board == null ? null : board.flowObstacle();
        if (o != null && Math.round((o[0] + o[2]) * k) > x1) taken.add(new int[]{Math.round(o[1] * k), Math.round((o[1] + o[3]) * k)});
        for (HudElementModule e : EvadeClient.modules.hudElements()) {
            if (e == board || !e.isShowing() || e.drewNothing()) continue;
            int left = e.resolveX(hudW) + e.flowDx, t = e.resolveY(hudH) + e.flowDy;
            if (Math.round((left + e.scaledWidth()) * k) > x1) taken.add(new int[]{Math.round(t * k), Math.round((t + e.scaledHeight()) * k)});
        }
        return lastTop = freeSpot(y, h, screenH, taken);
    }

    /** The free place for {@code h} units nearest to {@code y}, or {@code y} itself when the column is full. */
    static int freeSpot(int y, int h, int screenH, List<int[]> taken) {
        int best = -1;
        for (int i = -1; i < taken.size() * 2; i++) {
            int at = i < 0 ? y : (i & 1) == 0 ? taken.get(i / 2)[0] - 4 - h : taken.get(i / 2)[1] + 4;
            if (at < 2 || at + h > screenH - 2 || best >= 0 && Math.abs(at - y) >= Math.abs(best - y)) continue;
            boolean free = true;
            for (int[] t : taken) if (at < t[1] + 4 && at + h > t[0] - 4) { free = false; break; }
            if (free) best = at;
        }
        return best < 0 ? y : best;
    }

    private static int lastTop;

    /** Where the widgets were last drawn (for tests). */
    public static int lastTop() { return lastTop; }

    static void clear() {
        balances.clear();
        timers.clear();
        meters.clear();
    }
}
