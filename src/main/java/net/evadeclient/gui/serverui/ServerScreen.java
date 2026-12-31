package net.evadeclient.gui.serverui;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.EvadePanelScreen;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Toggle;
import net.evadeclient.serverui.ServerUi;
import net.evadeclient.serverui.UiData;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.function.Consumer;

/**
 * A menu the server described ({@link ServerUi}). The window, header, balance, footer, live changes and the answer to
 * a click are shared here; the layouts draw what is in between.
 */
public abstract class ServerScreen extends EvadePanelScreen {
    protected final JsonObject data;
    private final long token;
    private long skew;
    private int seq;
    private boolean closed;
    /** Whether the last click is still waiting for the server (buttons look busy, not dead). */
    private long sentAt;
    private int noteSeen;
    private long noteAt;

    protected ServerScreen(long token, long skew, JsonObject data) {
        super(UiData.str(data, "title", 60), null);
        this.token = token;
        this.skew = skew;
        this.data = data;
    }

    public final long token() { return token; }

    /** Applies a live change from the server. */
    public void patch(JsonObject p, long serverNow) {
        if (serverNow > 0) skew = serverNow - System.currentTimeMillis();
        UiData.merge(data, p);
        UiData.forgetItems();
        sentAt = 0;
        JsonObject n = UiData.obj(data, "note");
        int id = (int) UiData.num(n, "n", 0);
        if (n != null && id != noteSeen) {
            noteSeen = id;
            noteAt = System.currentTimeMillis();
        }
        changed();
    }

    /** The data changed. */
    protected void changed() {}

    /** Sends a button press; the server decides what it does. */
    protected void act(String id, JsonObject args) {
        if (id == null || id.isEmpty()) return;
        sentAt = System.currentTimeMillis();
        ServerUi.action(token, ++seq, id, args);
    }

    protected boolean waiting() { return sentAt != 0 && System.currentTimeMillis() - sentAt < 1500; }

    /** Whole seconds until a server moment, never below 0. */
    protected long secsTo(double serverMs) { return Math.max(0, (long) Math.ceil((serverMs - skew - System.currentTimeMillis()) / 1000.0)); }

    /** Closes because the server said so (nothing to tell it). */
    public void closeQuietly() {
        closed = true;
        if (minecraft != null && minecraft.screen == this) minecraft.setScreen(null);
    }

    @Override public void onClose() { if (minecraft != null) minecraft.setScreen(null); }

    /** However it closes (Esc, death, another screen), the server hears about it once. */
    @Override
    public void removed() {
        super.removed();
        if (closed) return;
        closed = true;
        ServerUi.closed(token);
    }

    private boolean broken;

    /** What is drawn here came from a server: a menu that can't be drawn closes, it never takes the game down with it. */
    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        if (broken) return;
        float fade = Theme.fade;
        try {
            super.render(ctx, mx, my, delta);
        } catch (RuntimeException | StackOverflowError e) {
            broken = true;
            Theme.fade = fade;
            net.evadeclient.EvadeClient.LOG.warn("Server menus: closed a menu that couldn't be drawn", e);
            net.evadeclient.util.Notifications.push("Server menu", "This menu couldn’t be shown", false);
            Minecraft.getInstance().execute(this::onClose);
        }
    }

    /** Whether it was given up on (tests). */
    public boolean brokenForTest() { return broken; }

    // ------------------------------------------------------------------ chrome

    @Override protected String subtitle() { return UiData.str(data, "subtitle", 100); }
    @Override protected boolean shrinkToContent() { return false; }
    @Override protected int footerHeight() { return 40; }

    /** The balances, right to left: a quiet label over a number that never jitters. */
    @Override
    protected void renderHeaderRight(GuiGraphics ctx, int right, int y, int mx, int my) {
        List<JsonObject> bal = UiData.list(data, "balance");
        for (int i = Math.min(3, bal.size()) - 1; i >= 0; i--) {
            String label = UiData.str(bal.get(i), "label", 24), value = UiData.str(bal.get(i), "value", 16);
            int w = Math.max(kit.width(label, Role.TINY), UiFont.tabularWidth(font, value, Role.STRONG, smooth));
            int x = right - w;
            kit.textCentredY(label, right - kit.width(label, Role.TINY), y + 4, Tokens.N700, Role.TINY);
            mono(value, right - UiFont.tabularWidth(font, value, Role.STRONG, smooth), y + 15, Tokens.N950, Role.STRONG);
            headerReach(x);
            right = x - Tokens.S6;
        }
    }

    protected void mono(String s, int x, float centreY, int color, Role r) {
        UiFont.drawTabular(kit.ctx, font, s, x, Math.round(UiFont.centredY(r, centreY, smooth)), color, r, smooth);
    }

    protected int monoWidth(String s, Role r) { return UiFont.tabularWidth(font, s, r, smooth); }

    /** Switches on the left, links on the right, and where this menu comes from. */
    @Override
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {
        int mid = y + footerHeight() / 2, x = x1;
        for (JsonObject t : UiData.list(data, "toggles")) {
            String id = UiData.id(t, "id"), label = UiData.str(t, "label", 40);
            Toggle.draw(kit, "t#" + id, x, mid - Toggle.MD_H / 2, false, UiData.bool(t, "on", false), true, () -> act(id, null));
            x += Toggle.MD_W + Tokens.S3;
            kit.textCentredY(label, x, mid, Tokens.N800, Role.LABEL);
            x += kit.width(label, Role.LABEL) + Tokens.S6;
        }
        int right = x2;
        List<JsonObject> links = UiData.list(data, "links");
        for (int i = links.size() - 1; i >= 0; i--) {
            String id = UiData.id(links.get(i), "id");
            right = button("l#" + id, UiData.str(links.get(i), "label", 30), null, right, mid - 10, GHOST, b -> act(id, null)) - Tokens.S2;
        }
        String from = ServerUi.from();
        int fw = kit.width(from, Role.TINY);
        if (right - x > fw + Tokens.S5) kit.textCentredY(from, x == x1 ? x1 : right - fw - Tokens.S4, mid, Tokens.N600, Role.TINY);
    }

    /** What the server answered to the last click, where the click was made: the chat is behind this window. */
    @Override
    protected void renderOverlay(GuiGraphics ctx, int mx, int my) {
        JsonObject n = UiData.obj(data, "note");
        long age = System.currentTimeMillis() - noteAt;
        boolean on = n != null && noteAt != 0 && age < 3600;
        float a = Motion.clamp01(kit.anim("note", on ? 1 : 0));
        if (a < 0.02f || n == null) return;
        String text = kit.ellipsize(UiData.str(n, "text", 160), Role.LABEL, ww - 90);
        boolean ok = UiData.bool(n, "ok", true);
        int w = kit.width(text, Role.LABEL) + 34, h = 24, x = wx + (ww - w) / 2;
        float y = wy + wh - footerHeight() - h - 8 + (1 - a) * 6, f = Theme.fade;
        Theme.fade = f * a;
        Paint.surface(ctx, x, y, x + w, y + h, Tokens.R_MD, Tokens.E4, 0, Float.NaN);
        Icons.draw(ctx, ok ? "check" : "info_i", x + 9, Math.round(y + 6), 12, ok ? Tokens.OK : Tokens.WARN);
        kit.textCentredY(text, x + 25, y + h / 2f, Tokens.N950, Role.LABEL);
        Theme.fade = f;
    }

    // ------------------------------------------------------------------ parts the layouts share

    protected static Badge.Tone tone(String t) {
        return switch (t) {
            case "ok" -> Badge.Tone.OK;
            case "warn" -> Badge.Tone.WARN;
            case "danger" -> Badge.Tone.DANGER;
            case "info" -> Badge.Tone.INFO;
            case "accent" -> Badge.Tone.ACCENT;
            default -> Badge.Tone.NEUTRAL;
        };
    }

    protected static int toneColor(String t, int def) { return t.isEmpty() || t.equals("muted") ? def : Badge.color(tone(t)); }

    /** An item picture {@code size} px big; the game draws 16. */
    protected void icon(ItemStack s, float x, float y, float size) { icon(kit.ctx, s, x, y, size, false); }

    protected void icon(GuiGraphics ctx, ItemStack s, float x, float y, float size, boolean count) {
        if (s.isEmpty()) return;
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(size / 16f, size / 16f);
        ctx.renderFakeItem(s, 0, 0);
        m.popMatrix();
        if (count && s.getCount() > 1) {
            String n = String.valueOf(s.getCount());
            int w = monoWidth(n, Role.TINY);
            float nx = x + size - w + 2, ny = y + size - 3;
            Paint.rect(ctx, nx - 2, ny - 4, nx + w + 2, ny + 5, 2, Theme.alpha(Tokens.N0, 0.72f));
            mono(n, Math.round(nx), ny + 0.5f, Tokens.N950, Role.TINY);
        }
    }

    /** An item in a small well, with its name and lines on hover. */
    protected void itemWell(String id, JsonObject o, int x, int y, int size) {
        int st = kit.state(id, x, y, x + size, y + size, true);
        float h = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1 : 0);
        Paint.rect(kit.ctx, x, y, x + size, y + size, Tokens.R_XS, Theme.lerpColor(Tokens.N150, Tokens.N250, h));
        icon(kit.ctx, UiData.item(o), x + 2, y + 2, size - 4, true);
        contentHit(id, x, y, x + size, y + size, b -> { });
        kit.tooltip(id, UiData.itemName(o), String.join("\n", UiData.itemLines(o)), x, y, x + size, y + size);
    }

    /** "4:07", "1:02:09" or "2 d 4 h". */
    protected static String clock(long s) {
        if (s >= 86400) return s / 86400 + " d " + s % 86400 / 3600 + " h";
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60) : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** A thin neutral bar; {@code color} only where it means something. */
    protected void bar(int x, int y, int w, float v, int color) {
        Paint.sunken(kit.ctx, x, y, x + w, y + 3, 1.5f);
        float f = Motion.clamp01(v) * w;
        if (f >= 1) Paint.rect(kit.ctx, x, y, x + f, y + 3, 1.5f, color);
    }

    /**
     * A button that has to be held for 0.6 s (Enter: pressed twice), so a big purchase is never one stray click.
     */
    protected void holdButton(String id, int x, int y, int w, Button.Size size, String label, boolean enabled, Runnable run) {
        Button.draw(kit, id, x, y, w, size, Button.Variant.PRIMARY, label, null, enabled, () -> { });
        if (!enabled) return;
        boolean down = (kit.state(id, x, y, x + w, y + size.h, true) & Kit.PRESSED) != 0;
        float p = kit.mem(id + "#p", 0f);
        if (p < 0) { if (!down) kit.remember(id + "#p", 0f); return; } // fired: wait for the release
        p = down ? p + dt / 0.6f : Math.max(0, p - dt / 0.2f);
        if (p >= 1) { run.run(); p = -1; }
        kit.remember(id + "#p", p);
        if (p > 0.01f) Paint.rect(kit.ctx, x + 4, y + size.h - 4, x + 4 + (w - 8) * p, y + size.h - 2, 1, Theme.alpha(Tokens.WHITE, 0.9f));
    }

    protected static void click(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.25f));
    }

    protected static boolean isEnter(int key) { return key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER; }

    /** Tab moved the keyboard onto something: Enter then belongs to that, not to the main button. */
    protected boolean tabbed() { return kit.focused() != null && kit.speaking(kit.focused()); }

    /** Fuzzy match: 0 no match, higher is better. Whole words beat scattered letters. */
    protected static int match(String query, String name, String more) {
        String q = query.strip().toLowerCase(java.util.Locale.ROOT), n = name.toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty()) return 1;
        if (n.startsWith(q)) return 100;
        if (n.contains(q)) return 80;
        if (more.toLowerCase(java.util.Locale.ROOT).contains(q)) return 40;
        int i = 0, gaps = 0, last = -1;
        for (int j = 0; j < n.length() && i < q.length(); j++) if (n.charAt(j) == q.charAt(i)) {
            if (last >= 0 && j != last + 1) gaps++;
            last = j;
            i++;
        }
        return i == q.length() && gaps <= 2 ? 20 - gaps : 0;
    }

    /** Runs {@code f} on this screen's data for tests. */
    public void forTest(Consumer<JsonObject> f) { f.accept(data); }
}
