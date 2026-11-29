package net.evadeclient.replay;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The replay editor: a timeline (scrub, markers, camera and speed keyframes) and three tabs:
 * <ul>
 *   <li><b>Camera</b>: keyframes for a smooth camera path, field of view and roll, look at / orbit a player or
 *       mob, speed keyframes for slow motion and time-lapse</li>
 *   <li><b>Scene</b>: time of day, weather, fog, name tags, hide players and mobs, green screen</li>
 *   <li><b>Render</b>: resolution, frame rate, quality, and render to video</li>
 * </ul>
 * The world keeps playing behind it. Close it (Esc / E) to fly the camera; K adds a keyframe while flying.
 */
public final class ReplayEditorScreen extends Screen {
    private static final MinecraftClient mc = MinecraftClient.getInstance();
    private static String tab = "Camera";
    private static int selectedKey = -1;
    private static float nextFov = 70, nextRoll = 0;
    private static double nextSpeed = 0.5;
    private final ReplayPlayer player;
    private boolean dragging;
    private int dragTick = -1;

    public ReplayEditorScreen() {
        super(Text.literal("Replay editor"));
        this.player = ReplayPlayer.current();
    }

    private ReplayProject project() { return player.project; }

    /** Opens on this tab next time ("Camera", "Scene" or "Render"). */
    public static void showTab(String name) { tab = name; }

    // ------------------------------------------------------------------ layout (design px, see PanelFit)

    private final Kit kit = new Kit();
    /** GUI px per design px; the screen's size in design px. */
    private float vs = 1f;
    private int W, H;
    private boolean compact;
    /** The playback dock under everything and the side sheet above its right end (8 apart, so they never overlap). */
    private static final int DOCK_H = 84, GAP = 8;
    private int sheetW() { return compact ? Math.min(300, W / 2) : 320; }
    private int sheetX() { return W - GAP - sheetW(); }
    private int dockY() { return H - GAP - DOCK_H; }
    private int trackX0() { return GAP + 16; }
    private int trackX1() { return W - GAP - 16; }
    private int trackY() { return dockY() + 52; }
    private static Boolean hudBefore;

    /** The sheet's scroll (design px) and its content height last frame. */
    private float sheetScroll;
    private int sheetContent;

    @Override
    protected void init() {
        if (player == null) { close(); return; }
        if (hudBefore == null) { hudBefore = mc.options.hudHidden; mc.options.hudHidden = true; }
    }

    // ------------------------------------------------------------------ the sheet's rows (immediate mode, per frame)

    private int rx, rw, ry;

    private void section(String title) {
        ry += 6;
        ry = Surface.section(kit, title, null, rx, ry) - 4;
    }

    /** A row: the label (with its explanation as a tooltip) on the left, the control's slot on the right. */
    private int rowLabel(String id, String label, String tip, int controlW) {
        int cy = ry + 15;
        kit.textCentredY(kit.ellipsize(label, Role.BODY, rw - controlW - 12), rx, cy, Tokens.N900, Role.BODY);
        if (tip != null) kit.tooltip(id + "#l", tip, null, rx, ry + 4, rx + rw - controlW - 8, ry + 26);
        return cy;
    }

    private void rowDropdown(String id, String label, String tip, List<String> options, String selected, Consumer<String> pick) {
        int dw = compact ? 124 : 150;
        rowLabel(id, label, tip, dw);
        Dropdown.draw(kit, id, rx + rw - dw, ry + 15 - Dropdown.H / 2, dw, options, selected, true, o -> { pick.accept(o); save(); });
        ry += 32;
    }

    private void rowToggle(String id, String label, String tip, boolean on, Runnable flip) {
        int cy = rowLabel(id, label, tip, Toggle.LG_W);
        Toggle.draw(kit, id, rx + rw - Toggle.LG_W, cy - Toggle.LG_H / 2, true, on, true, () -> { flip.run(); save(); });
        ry += 32;
    }

    /** One or two buttons across the row. */
    private void rowButtons(Object... spec) {
        int n = spec.length / 4, gap = 8, bw = (rw - gap * (n - 1)) / n, bx = rx;
        for (int i = 0; i < n; i++) {
            String id = (String) spec[i * 4], label = (String) spec[i * 4 + 1];
            Button.Variant v = (Button.Variant) spec[i * 4 + 2];
            Runnable run = (Runnable) spec[i * 4 + 3];
            Button.draw(kit, id, bx, ry + 3, bw, Button.Size.SM, v, kit.ellipsize(label, Role.LABEL, bw - 12), null, true, () -> { run.run(); save(); });
            bx += bw + gap;
        }
        ry += 30;
    }

    private void tip(String id, String text) {
        // the tooltip of the button drawn last with this id
        kit.tooltip(id, text, null, rx, ry - 27, rx + rw, ry - 3);
    }

    private static List<String> names(List<? extends Entity> list, String none) {
        List<String> out = new ArrayList<>();
        out.add(none);
        for (Entity e : list) {
            String n = e.getName().getString();
            while (out.contains(n)) n += " ·";
            out.add(n);
        }
        return out;
    }

    private void cameraTab() {
        ReplayProject pr = project();
        section("VIEW");
        List<String> povs = new ArrayList<>();
        povs.add("Free camera");
        for (var e : ReplayOverrides.povCandidates(player)) povs.add(e.getName().getString() + "'s eyes");
        rowDropdown("pov", "Watch from", "Watch through a player's eyes (V while watching). Renders use it too", povs, ReplayOverrides.povName(player), o -> {
            for (int i = 0; i <= povs.size() && !ReplayOverrides.povName(player).equals(o); i++) ReplayOverrides.cyclePov(player);
        });
        rowToggle("path", "Play camera path", "While playing, the camera follows the path. Off: fly freely", pr.previewPath, () -> pr.previewPath = !pr.previewPath);
        section("KEYFRAMES");
        boolean sel = selectedKey >= 0 && selectedKey < pr.camera.size();
        rowButtons("addkey", "Add keyframe", Button.Variant.SECONDARY, (Runnable) () -> addKeyframe(player),
                "delkey", "Delete keyframe", sel ? Button.Variant.SECONDARY : Button.Variant.GHOST,
                (Runnable) () -> { if (selectedKey >= 0 && selectedKey < pr.camera.size()) pr.camera.remove(selectedKey); selectedKey = -1; });
        rowDropdown("fov", "Field of view", "Of the selected keyframe (or the next one you add)", List.of("30°", "50°", "70°", "90°", "110°"),
                Math.round(fovNow()) + "°", o -> setFov(Float.parseFloat(o.replace("°", ""))));
        rowDropdown("roll", "Roll", "Tilt the camera", List.of("−30°", "−15°", "0°", "15°", "30°"),
                (Math.round(rollNow()) < 0 ? "−" + Math.abs(Math.round(rollNow())) : String.valueOf(Math.round(rollNow()))) + "°",
                o -> setRoll(Float.parseFloat(o.replace("°", "").replace("−", "-"))));
        section("TARGET");
        List<Entity> c = candidates();
        List<String> look = names(c, "Nothing");
        rowDropdown("look", "Look at", "Keep the camera pointed at a player or mob (works with a path or flying)", look,
                lookIndex(c, pr.lookAt) >= 0 ? look.get(lookIndex(c, pr.lookAt) + 1) : "Nothing",
                o -> { int i = look.indexOf(o) - 1; pr.lookAt = i >= 0 ? c.get(i).getUuidAsString() : ""; });
        List<String> fol = names(c, "Off");
        rowDropdown("follow", "Follow", "Ride along with a player or mob at the distance the camera has now. With Look at, a chase camera", fol,
                lookIndex(c, pr.follow) >= 0 ? fol.get(lookIndex(c, pr.follow) + 1) : "Off",
                o -> { int i = fol.indexOf(o) - 1; ReplayOverrides.follow(pr, i >= 0 ? c.get(i) : null); });
        rowButtons("orbit", "Orbit 8 s around " + orbitName(), Button.Variant.SECONDARY, (Runnable) this::orbit);
        tip("orbit", "Keyframes for one smooth turn around them, starting now");
        section("SPEED");
        rowDropdown("speed", "Next speed key", "Slow motion or time-lapse from the playhead: speed eases between speed keyframes",
                List.of("0.1×", "0.25×", "0.5×", "1×", "2×", "4×", "8×"), Replays.trim(nextSpeed) + "×",
                o -> nextSpeed = Double.parseDouble(o.replace("×", "")));
        rowButtons("addspeed", "Add speed keyframe", Button.Variant.SECONDARY, (Runnable) () -> {
            pr.speeds.removeIf(k -> Math.abs(k.tick - player.tick()) < 2);
            pr.speeds.add(new ReplayProject.SpeedKey(player.tick(), nextSpeed));
            pr.sort();
        });
        section("CLEAR");
        rowButtons("clearpath", "Clear path", Button.Variant.GHOST, (Runnable) () -> { pr.camera.clear(); selectedKey = -1; },
                "clearspeeds", "Clear speeds", Button.Variant.GHOST, (Runnable) () -> pr.speeds.clear());
    }

    private static int lookIndex(List<Entity> c, String uuid) {
        if (uuid == null || uuid.isBlank()) return -1;
        for (int i = 0; i < c.size(); i++) if (c.get(i).getUuidAsString().equals(uuid)) return i;
        return -1;
    }

    private void sceneTab() {
        ReplayProject.Scene s = project().scene;
        String[] times = {"Recorded", "Morning", "Noon", "Sunset", "Night", "Midnight"};
        int[] values = {-1, 1000, 6000, 12500, 14000, 18000};
        section("WORLD");
        rowDropdown("time", "Time of day", null, List.of(times), times[indexOf(values, s.timeOfDay)],
                o -> s.timeOfDay = values[Math.max(0, List.of(times).indexOf(o))]);
        rowButtons("timekey", "Add time keyframe", Button.Variant.SECONDARY, (Runnable) () -> {
            int now = s.timeOfDay >= 0 ? s.timeOfDay : (int) (mc.world.getTimeOfDay() % 24000);
            s.timeKeys.removeIf(k -> Math.abs(k.tick - player.tick()) < 2);
            s.timeKeys.add(new ReplayProject.TimeKey(player.tick(), now));
        }, "timeclear", "Clear time keys", Button.Variant.GHOST, (Runnable) () -> s.timeKeys.clear());
        rowToggle("weather", "Clear weather", null, s.clearWeather, () -> s.clearWeather = !s.clearWeather);
        rowToggle("fog", "No fog", null, s.noFog, () -> s.noFog = !s.noFog);
        rowToggle("green", "Green screen", "Replace the sky with pure green, for keying in an editor", s.greenScreen, () -> s.greenScreen = !s.greenScreen);
        section("PEOPLE");
        rowToggle("names", "Name tags", "Name tags above players and mobs", !s.hideNametags, () -> s.hideNametags = !s.hideNametags);
        rowToggle("self", "Show " + player.meta.playerName, "Who recorded", !s.hideSelf, () -> s.hideSelf = !s.hideSelf);
        rowButtons("hide", "Hide target", Button.Variant.SECONDARY, (Runnable) this::hideTargeted,
                "unhide", s.hidden.isEmpty() ? "Nobody hidden" : "Unhide " + s.hidden.size(), Button.Variant.GHOST, (Runnable) () -> s.hidden.clear());
        section("HUD");
        rowButtons("hudmods", s.hiddenHud.isEmpty() ? "HUD mods in this replay…" : "HUD mods · " + s.hiddenHud.size() + " hidden", Button.Variant.SECONDARY,
                (Runnable) () -> client.setScreen(new ReplayHudScreen(this, project())));
        tip("hudmods", "Choose which HUD mods show while watching and in videos of this replay");
    }

    private void renderTab() {
        ReplayProject.Render r = project().render;
        int[][] sizes = {{0, 0}, {1280, 720}, {1920, 1080}, {2560, 1440}, {3840, 2160}, {1080, 1920}};
        String[] names = {"Window size", "720p", "1080p", "1440p", "4K", "Vertical 1080×1920"};
        section("VIDEO");
        rowDropdown("size", "Size", "Renders at this size whatever your window is", List.of(names), names[sizeIndex(sizes, r)], o -> {
            int i = Math.max(0, List.of(names).indexOf(o));
            r.width = sizes[i][0]; r.height = sizes[i][1];
        });
        rowDropdown("fps", "Frame rate", null, List.of("30 fps", "60 fps", "120 fps"), r.fps + " fps", o -> r.fps = Integer.parseInt(o.replace(" fps", "")));
        rowDropdown("quality", "Quality", "Higher quality makes bigger files", List.of("High", "Good", "Small"),
                r.quality <= 16 ? "High" : r.quality <= 21 ? "Good" : "Small", o -> r.quality = o.equals("High") ? 16 : o.equals("Good") ? 20 : 26);
        String all = project().hasPath() ? "Camera path" : "Whole replay";
        rowDropdown("range", "Range", "Camera path: its first to its last keyframe. From playhead: from where the playhead is now to the end",
                List.of(all, "From playhead"), r.from < 0 ? all : "From playhead",
                o -> { if (o.equals(all)) { r.from = -1; r.to = -1; } else { r.from = player.tick(); r.to = player.endTick(); } });
        rowToggle("hud", "HUD in the video", null, !project().scene.hideHud, () -> project().scene.hideHud = !project().scene.hideHud);
        section("SOUND");
        String a = r.audio == null ? "sounds" : r.audio;
        rowDropdown("audio", "Sound", "Game sounds and voice chat as heard from the camera, in sync with the video. You won't hear it while it renders",
                List.of("Game", "Game + music", "Off"), switch (a) { case "music" -> "Game + music"; case "off" -> "Off"; default -> "Game"; },
                o -> r.audio = switch (o) { case "Game + music" -> "music"; case "Off" -> "off"; default -> "sounds"; });
        rowToggle("deep", "Deep slow motion", "In slow motion, sounds slow down too (lower and longer, like slowed-down tape)", r.slowSound, () -> r.slowSound = !r.slowSound);
        ry += 6;
        // The one primary action on this sheet.
        rowButtons("render", "Render video", Button.Variant.PRIMARY, (Runnable) () -> { save(); ReplayRender.start(); });
        tip("render", "Renders frame by frame (smooth whatever your FPS) to an MP4 in .minecraft/evade/renders");
        rowButtons("queue", "Add to render queue", Button.Variant.GHOST, (Runnable) () -> {
            ReplayPlayer p = ReplayPlayer.current();
            if (p == null) return;
            RenderQueue.add(p.file, RenderQueue.shareNew);
            net.evadeclient.util.Notifications.push("Render queue", RenderQueue.jobs().size() + " in the queue. Run it from Replays on the title screen", true);
        });
        ReplayRender rr = ReplayRender.current();
        if (rr != null) { Progress.linear(kit, rx, ry + 4, rw, (float) rr.progress(), "Rendering"); ry += 30; }
        if (ReplayRender.lastResult != null) {
            kit.text(kit.ellipsize("Last render: " + ReplayRender.lastResult.getFileName(), Role.SMALL, rw), rx, ry + 4, Tokens.N700, Role.SMALL);
            ry += 20;
        }
    }

    // ------------------------------------------------------------------ camera actions

    /** A keyframe where the camera is now (replaces one at the same moment). */
    public static void addKeyframe(ReplayPlayer p) {
        if (mc.player == null) return;
        ReplayProject pr = p.project;
        double t = p.tick();
        Vec3d eye = mc.player.getEyePos();
        pr.camera.removeIf(k -> Math.abs(k.tick - t) < 2);
        pr.camera.add(new ReplayProject.CamKey(t, eye.x, eye.y, eye.z, mc.player.getYaw(), mc.player.getPitch(), nextRoll, nextFov));
        pr.sort();
        for (int i = 0; i < pr.camera.size(); i++) if (Math.abs(pr.camera.get(i).tick - t) < 1e-6) selectedKey = i;
        p.saveProject();
    }

    private float fovNow() { return selectedKey >= 0 && selectedKey < project().camera.size() ? project().camera.get(selectedKey).fov : nextFov; }
    private float rollNow() { return selectedKey >= 0 && selectedKey < project().camera.size() ? project().camera.get(selectedKey).roll : nextRoll; }
    private void setFov(float f) { if (selectedKey >= 0 && selectedKey < project().camera.size()) project().camera.get(selectedKey).fov = f; else nextFov = f; }
    private void setRoll(float r) { if (selectedKey >= 0 && selectedKey < project().camera.size()) project().camera.get(selectedKey).roll = r; else nextRoll = r; }

    private List<Entity> candidates() {
        List<Entity> out = new ArrayList<>();
        if (mc.world == null || mc.player == null) return out;
        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player || !(e instanceof LivingEntity) || e.squaredDistanceTo(mc.player) > 96 * 96) continue;
            out.add(e);
        }
        out.sort(Comparator.comparing((Entity e) -> !(e instanceof PlayerEntity)).thenComparingDouble(e -> e.squaredDistanceTo(mc.player)));
        return out.size() > 12 ? out.subList(0, 12) : out;
    }

    private Entity byUuid(String uuid) {
        if (uuid == null || uuid.isBlank() || mc.world == null) return null;
        for (Entity e : mc.world.getEntities()) if (e.getUuidAsString().equals(uuid)) return e;
        return null;
    }

    private String lookAtName() {
        Entity e = byUuid(project().lookAt);
        return e == null ? (project().lookAt.isBlank() ? "nothing" : "(not here)") : e.getName().getString();
    }

    private String followName() {
        Entity e = byUuid(project().follow);
        return e == null ? (project().follow.isBlank() ? "off" : "(not here)") : e.getName().getString();
    }

    private void cycleFollow() {
        List<Entity> c = candidates();
        String cur = project().follow;
        int i = -1;
        for (int k = 0; k < c.size(); k++) if (c.get(k).getUuidAsString().equals(cur)) i = k;
        ReplayOverrides.follow(project(), i + 1 < c.size() ? c.get(i + 1) : null);
    }

    private void cycleLookAt() {
        List<Entity> c = candidates();
        String cur = project().lookAt;
        int i = -1;
        for (int k = 0; k < c.size(); k++) if (c.get(k).getUuidAsString().equals(cur)) i = k;
        project().lookAt = i + 1 < c.size() ? c.get(i + 1).getUuidAsString() : "";
    }

    private Entity orbitTarget() {
        Entity e = byUuid(project().lookAt);
        return e != null ? e : player.self();
    }

    private String orbitName() {
        Entity e = orbitTarget();
        return e == null ? "the camera's view" : e.getName().getString();
    }

    private void orbit() {
        if (mc.player == null) return;
        Entity e = orbitTarget();
        Vec3d c = e != null ? e.getEntityPos().add(0, e.getStandingEyeHeight() * 0.6, 0) : mc.player.getEyePos().add(mc.player.getRotationVector().multiply(6));
        Vec3d cam = mc.player.getEyePos();
        double r = Math.max(3, Math.min(12, Math.hypot(cam.x - c.x, cam.z - c.z)));
        float start = (float) Math.toDegrees(Math.atan2(-(cam.x - c.x), cam.z - c.z));
        project().orbit(c, r, 1.5, player.tick(), 160, 360, start, nextFov);
        project().previewPath = true;
    }

    private void hideTargeted() {
        Entity t = mc.targetedEntity;
        if (t == null && mc.player != null) {
            // the nearest entity close to where the camera points
            Vec3d eye = mc.player.getEyePos(), dir = mc.player.getRotationVector();
            double best = 0.97;
            for (Entity e : candidates()) {
                Vec3d to = e.getEntityPos().add(0, e.getHeight() / 2, 0).subtract(eye).normalize();
                double dot = to.dotProduct(dir);
                if (dot > best) { best = dot; t = e; }
            }
        }
        if (t == null) { net.evadeclient.util.Notifications.push("Replay", "Look at a player or mob first", false); return; }
        if (t == player.self()) { project().scene.hideSelf = true; return; }
        if (!project().scene.hidden.contains(t.getUuidAsString())) project().scene.hidden.add(t.getUuidAsString());
        net.evadeclient.util.Notifications.push("Replay", "Hidden: " + t.getName().getString(), true);
    }

    private void nextMarker() {
        for (var m : player.meta.markers) if (m.tick() > player.tick() + 2) { player.seek(m.tick()); return; }
        if (!player.meta.markers.isEmpty()) player.seek(player.meta.markers.get(0).tick());
    }

    private void save() { player.saveProject(); }

    // ------------------------------------------------------------------ timeline

    private int tickAt(double mx) {
        int x0 = 10, x1 = panelX() - 10;
        double f = Math.max(0, Math.min(1, (mx - x0) / (x1 - x0)));
        return player.startTick() + (int) Math.round(f * (player.endTick() - player.startTick()));
    }

    private double xAt(double tick) {
        int x0 = 10, x1 = panelX() - 10;
        return x0 + (x1 - x0) * (tick - player.startTick()) / Math.max(1.0, player.endTick() - player.startTick());
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (kit.mouseClicked(click.x(), click.y(), click.button())) return true;
        if (super.mouseClicked(click, doubled)) return true;
        int by = barY();
        if (click.x() < panelX() - 4 && click.y() >= by - 6 && click.y() <= by + 22) {
            // a keyframe diamond?
            for (int i = 0; i < project().camera.size(); i++) {
                double kx = xAt(project().camera.get(i).tick);
                if (Math.abs(click.x() - kx) <= 4 && click.y() >= by + 10) {
                    selectedKey = i;
                    player.seek((int) Math.round(project().camera.get(i).tick));
                    clearAndInit();
                    return true;
                }
            }
            dragging = true;
            dragTick = tickAt(click.x());
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (dragging) { dragTick = tickAt(click.x()); return true; }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (dragging) {
            dragging = false;
            player.seek(tickAt(click.x()));
            dragTick = -1;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
        int k = input.key();
        if (k == GLFW.GLFW_KEY_E) { close(); return true; }
        if (k == GLFW.GLFW_KEY_P || k == GLFW.GLFW_KEY_SPACE) { player.togglePlay(); clearAndInit(); return true; }
        if (k == GLFW.GLFW_KEY_K) { addKeyframe(player); clearAndInit(); return true; }
        if ((k == GLFW.GLFW_KEY_DELETE || k == GLFW.GLFW_KEY_BACKSPACE) && selectedKey >= 0 && selectedKey < project().camera.size()) {
            project().camera.remove(selectedKey);
            selectedKey = -1;
            save();
            clearAndInit();
            return true;
        }
        if (k == GLFW.GLFW_KEY_LEFT) { player.seek(player.tick() - 100); return true; }
        if (k == GLFW.GLFW_KEY_RIGHT) { player.seek(player.tick() + 100); return true; }
        return super.keyPressed(input);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // no blur: the world is the point
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        kit.begin(ctx, mouseX, mouseY);
        // The side panel and the timeline bar: glass over the world (no blur: the world is the point).
        net.evadeclient.gui.kit.Paint.surface(ctx, panelX() - 8, 4, width - 4, height - 4, net.evadeclient.util.Tokens.R_LG,
                net.evadeclient.util.Tokens.E1.withFill(net.evadeclient.util.Theme.alpha(net.evadeclient.util.Tokens.N100, 0.86f)), 0, Float.NaN);
        net.evadeclient.gui.kit.Paint.surface(ctx, 4, height - 74, panelX() - 14, height - 4, net.evadeclient.util.Tokens.R_LG,
                net.evadeclient.util.Tokens.E1.withFill(net.evadeclient.util.Theme.alpha(net.evadeclient.util.Tokens.N100, 0.86f)), 0, Float.NaN);
        super.render(ctx, mouseX, mouseY, delta);
        net.evadeclient.gui.kit.Tabs.draw(kit, "tabs", panelX(), 10, 188, List.of("Camera", "Scene", "Render"), tab, t -> {
            if (!t.equals(tab)) { tab = t; clearAndInit(); }
        });
        drawButtons();
        int by = barY(), x0 = 10, x1 = panelX() - 10;
        // header: time
        double now = player.seconds(player.tick()), total = player.seconds(player.endTick());
        String head = (player.seeking() ? "Loading... " : player.playing() ? "Playing " : "Paused ") + Replays.time(now) + " / " + Replays.time(total)
                + "   " + Replays.trim(player.speed()) + "x";
        kit.text(head, 12, height - 68, net.evadeclient.util.Tokens.N950, net.evadeclient.util.UiFont.Role.STRONG);
        // ruler
        net.evadeclient.gui.kit.Paint.sunken(ctx, x0, by + 2, x1, by + 6, 2);
        int span = Math.max(1, player.endTick() - player.startTick());
        int stepSecs = span / 20 > 300 ? 60 : span / 20 > 60 ? 10 : 5;
        for (int s = 0; s * 20 <= span; s += stepSecs) {
            int tx = (int) xAt(player.startTick() + s * 20);
            ctx.fill(tx, by - 2, tx + 1, by + 2, 0xFF6A6A76);
            if (s % (stepSecs * 2) == 0) kit.text(Replays.time(s), tx + 2, by - 11, net.evadeclient.util.Tokens.N600, net.evadeclient.util.UiFont.Role.TINY);
        }
        // render range
        ReplayProject.Render r = project().render;
        if (r.from >= 0) ctx.fill((int) xAt(r.from), by + 2, (int) xAt(r.to), by + 6, 0x8834C759);
        // played part
        float playedTo = (float) xAt(player.tick());
        if (playedTo > x0 + 1) net.evadeclient.gui.kit.Paint.hgradient(ctx, x0, by + 2, playedTo, by + 6, 2, net.evadeclient.util.Tokens.A700, net.evadeclient.util.Tokens.A500);
        // markers
        for (var m : player.meta.markers) {
            int mx = (int) xAt(m.tick());
            ctx.fill(mx - 1, by - 4, mx + 1, by + 8, 0xFFFFC04D);
            if (mouseX >= mx - 3 && mouseX <= mx + 3 && mouseY >= by - 6 && mouseY <= by + 8)
                ctx.drawTooltip(textRenderer, Text.literal(m.label()), mouseX, mouseY);
        }
        // camera keyframes (and the path between them)
        var keys = project().camera;
        if (keys.size() >= 2) ctx.fill((int) xAt(keys.get(0).tick), by + 14, (int) xAt(keys.get(keys.size() - 1).tick), by + 15, 0x664C8DFF);
        for (int i = 0; i < keys.size(); i++) {
            int kx = (int) xAt(keys.get(i).tick);
            int c = i == selectedKey ? 0xFFFFFFFF : 0xFF4C8DFF;
            ctx.fill(kx - 3, by + 11, kx + 3, by + 18, c);
        }
        // speed keyframes
        for (var s : project().speeds) {
            int sx = (int) xAt(s.tick);
            ctx.fill(sx - 2, by + 19, sx + 2, by + 23, 0xFFFF4FA3);
        }
        // playhead (or where a drag will land)
        int ph = (int) xAt(dragTick >= 0 ? dragTick : player.tick());
        net.evadeclient.gui.kit.Paint.rect(ctx, ph - 1, by - 6, ph + 1, by + 24, 1, 0xFFFFFFFF);
        net.evadeclient.gui.kit.Paint.circle(ctx, ph, by + 4, 8, 0xFFFFFFFF);
        // help
        String help = keys.isEmpty() ? "Close (E), fly to a spot, press K; move on in time, fly somewhere else, K again. That's a camera path."
                : keys.size() + " camera keyframes · click one to select it · Delete removes it · E closes to fly";
        String shown = kit.ellipsize(help, net.evadeclient.util.UiFont.Role.SMALL, panelX() - 40);
        int hw = kit.width(shown, net.evadeclient.util.UiFont.Role.SMALL);
        net.evadeclient.gui.kit.Paint.pill(ctx, 6, 6, 26 + hw, 22, net.evadeclient.util.Theme.alpha(net.evadeclient.util.Tokens.N300, 0.88f));
        kit.textCentredY(shown, 16, 14, net.evadeclient.util.Tokens.N900, net.evadeclient.util.UiFont.Role.SMALL);
        ReplayRender rr = ReplayRender.current();
        if (ReplayRender.lastResult != null && tab.equals("Render"))
            kit.text(kit.ellipsize("Last render: " + ReplayRender.lastResult.getFileName(), net.evadeclient.util.UiFont.Role.SMALL, 188), panelX(), height - 18,
                    net.evadeclient.util.Tokens.N800, net.evadeclient.util.UiFont.Role.SMALL);
        if (rr != null) net.evadeclient.gui.kit.Progress.linear(kit, panelX(), height - 44, 186, (float) rr.progress(), "Rendering");
        kit.end();
    }

    @Override public boolean shouldPause() { return false; }

    @Override public void close() { save(); super.close(); }

    @Override
    public void removed() {
        if (hudBefore != null) { mc.options.hudHidden = hudBefore; hudBefore = null; }
        super.removed();
    }

    // ------------------------------------------------------------------ small helpers

    private static float cycle(float[] values, float cur) {
        for (int i = 0; i < values.length; i++) if (Math.abs(values[i] - cur) < 0.5f) return values[(i + 1) % values.length];
        return values[0];
    }

    private static double cycle(double[] values, double cur) {
        for (int i = 0; i < values.length; i++) if (Math.abs(values[i] - cur) < 1e-3) return values[(i + 1) % values.length];
        return values[0];
    }

    private static int indexOf(int[] values, int v) {
        for (int i = 0; i < values.length; i++) if (values[i] == v) return i;
        return 0;
    }

    private static int sizeIndex(int[][] sizes, ReplayProject.Render r) {
        for (int i = 0; i < sizes.length; i++) if (sizes[i][0] == r.width && sizes[i][1] == r.height) return i;
        return 0;
    }
}
