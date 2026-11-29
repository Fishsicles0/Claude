package net.evadeclient.replay;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;

/** Wires replays into the game: clocks, keys, the playback bar, and the buttons in the menus. */
public final class Replays {
    private static final MinecraftClient mc = MinecraftClient.getInstance();
    private static final boolean[] down = new boolean[GLFW.GLFW_KEY_LAST + 1];

    private Replays() {}

    public static void init() {
        ReplayRecorder.cleanUp();
        ClientTickEvents.START_CLIENT_TICK.register(c -> {
            ReplayPlayer.clientTick();
            // P and E are the replay's play and editor keys: keep Social Interactions and the inventory from opening too
            if (ReplayPlayer.active() && c.currentScreen == null) {
                while (c.options.socialInteractionsKey.wasPressed()) {}
                while (c.options.inventoryKey.wasPressed()) {}
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            ReplayRecorder.tick();
            RenderQueue.tick();
            ReplayAudio.onTick(ReplayPlayer.current());
            if (ReplayPlayer.active()) {
                ReplayOverrides.applyPov(ReplayPlayer.current());
                ReplayOverrides.onTick();
                keys();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ReplayPlayer.onDisconnect(handler.getConnection());
            if (!ReplayPlayer.isReplayConnection(handler.getConnection())) {
                var r = net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.misc.Replay.class);
                ReplayRecorder.end(r != null && r.saveOnLeave());
            }
        });
        HudElementRegistry.addLast(Identifier.of("evade", "replay_bar"), (ctx, tc) -> drawBar(ctx));
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof TitleScreen) {
                Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("Replays"), b -> client.setScreen(new ReplayBrowserScreen(screen)))
                        .dimensions(6, 6, 70, 20).tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal("Watch your 3D replays, make camera paths and render video"))).build());
            }
            if (screen instanceof GameMenuScreen) addPauseButtons(screen, w);
        });
    }

    // ------------------------------------------------------------------ pause menu

    private static void addPauseButtons(net.minecraft.client.gui.screen.Screen screen, int w) {
        var buttons = Screens.getButtons(screen);
        if (ReplayPlayer.active()) {
            buttons.add(ButtonWidget.builder(Text.literal("Replay editor"), b -> mc.setScreen(new ReplayEditorScreen()))
                    .dimensions(6, 6, 100, 20).build());
            return;
        }
        if (!ReplayRecorder.active()) return;
        boolean rec = ReplayRecorder.recording();
        buttons.add(ButtonWidget.builder(Text.literal(rec ? "■ Save replay" : "● Start recording"), b -> {
            net.evadeclient.module.misc.Replay.toggleRecording();
            mc.setScreen(null);
        }).dimensions(6, 6, 110, 20).tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal(rec
                ? "Save what you've recorded as a 3D replay (Title screen → Replays to watch it)"
                : "Record the world in 3D from now on, to fly through it and render video later"))).build());
        if (rec) {
            buttons.add(ButtonWidget.builder(Text.literal(ReplayRecorder.paused() ? "Resume" : "Pause"), b -> {
                ReplayRecorder.togglePause();
                mc.setScreen(null);
            }).dimensions(120, 6, 60, 20).build());
            buttons.add(ButtonWidget.builder(Text.literal("Marker"), b -> {
                ReplayRecorder.marker("Marker");
                net.evadeclient.util.Notifications.push("Replay", "Marker added", true);
                mc.setScreen(null);
            }).dimensions(184, 6, 60, 20).build());
        }
    }

    // ------------------------------------------------------------------ keys while watching

    private static boolean pressed(int key) {
        boolean now = GLFW.glfwGetKey(mc.getWindow().getHandle(), key) == GLFW.GLFW_PRESS;
        boolean edge = now && !down[key];
        down[key] = now;
        return edge;
    }

    private static void keys() {
        ReplayPlayer p = ReplayPlayer.current();
        if (p == null || mc.currentScreen != null || ReplayRender.rendering()) {
            // keep edge state in sync so a key held while a screen closes doesn't fire
            for (int k : new int[]{GLFW.GLFW_KEY_P, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_K, GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_V})
                down[k] = GLFW.glfwGetKey(mc.getWindow().getHandle(), k) == GLFW.GLFW_PRESS;
            return;
        }
        if (pressed(GLFW.GLFW_KEY_P)) p.togglePlay();
        if (pressed(GLFW.GLFW_KEY_LEFT)) p.seek(p.tick() - 100);
        if (pressed(GLFW.GLFW_KEY_RIGHT)) p.seek(p.tick() + 100);
        if (pressed(GLFW.GLFW_KEY_UP)) p.setSpeed(p.speed() * 2);
        if (pressed(GLFW.GLFW_KEY_DOWN)) p.setSpeed(p.speed() / 2);
        if (pressed(GLFW.GLFW_KEY_K)) {
            ReplayEditorScreen.addKeyframe(p);
            net.evadeclient.util.Notifications.push("Camera", p.project.camera.size() + " keyframes", true);
        }
        if (pressed(GLFW.GLFW_KEY_E)) mc.setScreen(new ReplayEditorScreen());
        if (pressed(GLFW.GLFW_KEY_V)) net.evadeclient.util.Notifications.push("View", ReplayOverrides.cyclePov(p), true);
    }

    // ------------------------------------------------------------------ the playback bar

    static String time(double seconds) {
        int s = (int) Math.floor(seconds);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** The playback dock's kit (text, shapes, springs); it draws in design px like the panels. */
    private static final net.evadeclient.gui.kit.Kit BAR_KIT = new net.evadeclient.gui.kit.Kit();
    /** Design px: the dock's height and its gap to the screen's bottom edge. */
    static final int BAR_H = 56, BAR_GAP = 8;
    private static boolean barShown;
    private static float barVs = 1f;

    /** Whether the playback dock is on screen. */
    static boolean barVisible() {
        ReplayPlayer p = ReplayPlayer.current();
        return p != null && !ReplayRender.rendering() && !(mc.currentScreen instanceof ReplayEditorScreen) && !mc.options.hudHidden;
    }

    /** How far (GUI px) chat moves up while the playback dock is shown: the dock's height plus 8, so nothing prints over it. */
    public static int chatLift() {
        return barShown && barVisible() ? Math.max(0, Math.round((BAR_H + BAR_GAP + 8) * barVs) - 40) : 0; // chat's bottom sits 40 GUI px up
    }

    /** One key hint: the keycaps, then what they do. */
    private record Hint(String[] keys, String label) {}

    private static final Hint[] HINTS = {
            new Hint(new String[]{"P"}, "Play"), new Hint(new String[]{"←", "→"}, "5 s"), new Hint(new String[]{"↑", "↓"}, "Speed"),
            new Hint(new String[]{"V"}, "View"), new Hint(new String[]{"K"}, "Keyframe"), new Hint(new String[]{"E"}, "Editor")};

    /**
     * The playback dock (a kit dock, spec 7.13): 56 design px, Evade Glass, smooth font. Top row: play state, the time
     * in tabular figures and the speed; the keys as keycaps on the right (the ones that don't fit drop from the end,
     * labels first). Bottom: the timeline with markers (warn) and camera keyframes (info) and a white playhead.
     */
    private static void drawBar(DrawContext ctx) {
        barShown = false;
        ReplayPlayer p = ReplayPlayer.current();
        if (!barVisible()) return;
        barShown = true;
        var fit = net.evadeclient.gui.PanelFit.of(mc);
        float vs = barVs = (float) fit.vs();
        int W = Math.round(ctx.getScaledWindowWidth() / vs), H = Math.round(ctx.getScaledWindowHeight() / vs);
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.scale(vs, vs);
        net.evadeclient.util.UiFont.designG = fit.fontG();
        var k = BAR_KIT;
        k.boundsW = W;
        k.boundsH = H;
        k.begin(ctx, -1000, -1000);
        try {
            int bw = Math.min(W - 24, 960);
            int x1 = (W - bw) / 2, x2 = x1 + bw, y2 = H - BAR_GAP, y1 = y2 - BAR_H;
            if (net.evadeclient.render.ui.Glass.on())
                net.evadeclient.gui.kit.Paint.glass(ctx, x1, y1, x2, y2, 12, net.evadeclient.gui.kit.GlassStyle.DOCK, 0, -1, -1, 0, 0);
            else net.evadeclient.gui.kit.Paint.surface(ctx, x1, y1, x2, y2, 12, Tokens.E4.withFill(Theme.alpha(Tokens.N100, 0.94f)), 0, Float.NaN);
            int cy = y1 + 19, x = x1 + 14;
            // play state + time + speed
            if (p.seeking()) {
                k.textCentredY("Loading…", x, cy, Tokens.N800, Role.STRONG);
                x += k.width("Loading…", Role.STRONG);
            } else {
                net.evadeclient.gui.PanelGlyphs.draw(ctx, p.playing() ? "pause" : "play", x, cy - 7, 14, Tokens.N950);
                x += 22;
                String now = time(p.seconds(p.tick())), total = " / " + time(p.seconds(p.endTick()));
                int ty = Math.round(net.evadeclient.util.UiFont.centredY(Role.STRONG, cy, k.smooth));
                net.evadeclient.util.UiFont.drawTabular(ctx, mc.textRenderer, now, x, ty, Tokens.N950, Role.STRONG, k.smooth);
                x += net.evadeclient.util.UiFont.tabularWidth(mc.textRenderer, now, Role.STRONG, k.smooth);
                net.evadeclient.util.UiFont.drawTabular(ctx, mc.textRenderer, total, x, ty, Tokens.N700, Role.STRONG, k.smooth);
                x += net.evadeclient.util.UiFont.tabularWidth(mc.textRenderer, total, Role.STRONG, k.smooth);
                if (Math.abs(p.speed() - 1) > 1e-3) {
                    x += 8;
                    x += net.evadeclient.gui.kit.Badge.draw(k, x, cy - net.evadeclient.gui.kit.Badge.H / 2, trim(p.speed()) + "×", net.evadeclient.gui.kit.Badge.Tone.NEUTRAL);
                }
            }
            // key hints, right-aligned; what doesn't fit drops (labels first, then whole hints from the end)
            int room = x2 - 14 - (x + 24);
            boolean labels = hintsWidth(k, HINTS.length, true) <= room;
            int n = HINTS.length;
            if (!labels) while (n > 0 && hintsWidth(k, n, false) > room) n--;
            int hx = x2 - 14 - hintsWidth(k, n, labels);
            for (int i = 0; i < n; i++) {
                Hint h = HINTS[i];
                for (String key : h.keys()) hx += keycap(k, key, hx, cy) + 3;
                if (labels) { hx += 2; k.textCentredY(h.label(), hx, cy, Tokens.N800, Role.SMALL); hx += k.width(h.label(), Role.SMALL); }
                hx += i < n - 1 ? 12 : 0;
            }
            // timeline
            int tx1 = x1 + 14, tx2 = x2 - 14, ty = y1 + 40;
            int span = Math.max(1, p.endTick() - p.startTick());
            float pos = Math.max(0, Math.min(1, (float) (p.tick() - p.startTick()) / span));
            float px = tx1 + (tx2 - tx1) * pos;
            net.evadeclient.gui.kit.Paint.rect(ctx, tx1, ty - 2, tx2, ty + 2, 2, Theme.alpha(Tokens.N400, 0.9f));
            net.evadeclient.gui.kit.Paint.rect(ctx, tx1, ty - 2, px, ty + 2, 2, Tokens.N800);
            for (var mk : p.meta.markers) {
                float mx = tx1 + (tx2 - tx1) * (float) (mk.tick() - p.startTick()) / span;
                net.evadeclient.gui.kit.Paint.rect(ctx, mx - 1, ty - 6, mx + 1, ty + 6, 1, Tokens.WARN);
            }
            for (var kf : p.project.camera) {
                float kx = tx1 + (tx2 - tx1) * (float) (kf.tick - p.startTick()) / span;
                net.evadeclient.gui.kit.Paint.rect(ctx, kx - 2.5f, ty + 5, kx + 2.5f, ty + 10, 1, Tokens.INFO);
            }
            net.evadeclient.gui.kit.Paint.circle(ctx, px, ty, 10, Theme.alpha(Tokens.N0, 0.35f));
            net.evadeclient.gui.kit.Paint.circle(ctx, px, ty, 8, 0xFFFFFFFF);
            k.end();
        } finally {
            net.evadeclient.util.UiFont.designG = 0;
            m.popMatrix();
        }
    }

    private static int hintsWidth(net.evadeclient.gui.kit.Kit k, int n, boolean labels) {
        int w = 0;
        for (int i = 0; i < n; i++) {
            Hint h = HINTS[i];
            for (String key : h.keys()) w += keycapWidth(k, key) + 3;
            if (labels) w += 2 + k.width(h.label(), Role.SMALL);
            if (i < n - 1) w += 12;
        }
        return w;
    }

    private static int keycapWidth(net.evadeclient.gui.kit.Kit k, String key) { return Math.max(16, k.width(key, Role.LABEL) + 10); }

    /** A small keycap (sunken, like the kit's key chips), centred on {@code cy}; returns its width. */
    private static int keycap(net.evadeclient.gui.kit.Kit k, String key, int x, int cy) {
        int w = keycapWidth(k, key), h = 16;
        net.evadeclient.gui.kit.Paint.surface(k.ctx, x, cy - h / 2f, x + w, cy + h / 2f, Tokens.R_XS, Tokens.SUNKEN.withFill(Tokens.N200), 0, Float.NaN);
        k.textCentredY(key, x + (w - k.width(key, Role.LABEL)) / 2, cy, Tokens.N900, Role.LABEL);
        return w;
    }

    static String trim(double v) {
        String s = String.format(Locale.ROOT, "%.2f", v);
        return s.replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
