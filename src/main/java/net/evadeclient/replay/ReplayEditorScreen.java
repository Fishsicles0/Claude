package net.evadeclient.replay;

import net.evadeclient.util.WorldTime;

import net.evadeclient.util.GameUi;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import net.evadeclient.gui.PanelFit;
import net.evadeclient.gui.PanelGlyphs;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Dropdown;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Progress;
import net.evadeclient.gui.kit.Scrollbar;
import net.evadeclient.gui.kit.Surface;
import net.evadeclient.gui.kit.Tabs;
import net.evadeclient.gui.kit.Toggle;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The replay editor: a timeline (scrub, markers, camera and speed keyframes) and three tabs:
 * <ul>
 *   <li><b>Camera</b>: keyframes for a smooth camera path, field of view and roll, look at / orbit a player or
 *       mob, speed keyframes for slow motion and time-lapse</li>
 *   <li><b>Scene</b>: time of day, weather, fog, ambient lighting, name tags, hide players and mobs, green screen</li>
 *   <li><b>Render</b>: normal, 360° or VR 3D 360° view, resolution, frame rate, quality, video or image sequence,
 *       depth map, and render</li>
 * </ul>
 * The world keeps playing behind it. Close it (Esc / E) to fly the camera; K adds a keyframe while flying.
 */
public final class ReplayEditorScreen extends Screen {
    private static final Minecraft mc = Minecraft.getInstance();
    private static String tab = "Camera";
    private static int selectedKey = -1;
    private static float nextFov = 70, nextRoll = 0;
    private static double nextSpeed = 0.5;
    private final ReplayPlayer player;
    private boolean dragging;
    private int dragTick = -1;

    public ReplayEditorScreen() {
        super(Component.literal("Replay editor"));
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
        if (player == null) { onClose(); return; }
        if (hudBefore == null) { hudBefore = GameUi.hudHidden(); GameUi.setHudHidden(true); }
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
                o -> { int i = look.indexOf(o) - 1; pr.lookAt = i >= 0 ? c.get(i).getStringUUID() : ""; });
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
        for (int i = 0; i < c.size(); i++) if (c.get(i).getStringUUID().equals(uuid)) return i;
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
            int now = s.timeOfDay >= 0 ? s.timeOfDay : (int) (WorldTime.dayTime(mc.level) % 24000);
            s.timeKeys.removeIf(k -> Math.abs(k.tick - player.tick()) < 2);
            s.timeKeys.add(new ReplayProject.TimeKey(player.tick(), now));
        }, "timeclear", "Clear time keys", Button.Variant.GHOST, (Runnable) () -> s.timeKeys.clear());
        rowToggle("weather", "Clear weather", null, s.clearWeather, () -> s.clearWeather = !s.clearWeather);
        rowToggle("fog", "No fog", null, s.noFog, () -> s.noFog = !s.noFog);
        rowToggle("ambient", "Ambient lighting", "Light up caves and night so you can see everything, while watching and in videos",
                s.ambientLight, () -> s.ambientLight = !s.ambientLight);
        rowToggle("green", "Green screen", "Replace the sky with pure green, for keying in an editor", s.greenScreen, () -> s.greenScreen = !s.greenScreen);
        section("PEOPLE");
        rowToggle("names", "Name tags", "Name tags above players and mobs", !s.hideNametags, () -> s.hideNametags = !s.hideNametags);
        rowToggle("self", "Show " + player.meta.playerName, "Who recorded", !s.hideSelf, () -> s.hideSelf = !s.hideSelf);
        rowButtons("hide", "Hide target", Button.Variant.SECONDARY, (Runnable) this::hideTargeted,
                "unhide", s.hidden.isEmpty() ? "Nobody hidden" : "Unhide " + s.hidden.size(), Button.Variant.GHOST, (Runnable) () -> s.hidden.clear());
        section("HUD");
        rowButtons("hudmods", s.hiddenHud.isEmpty() ? "HUD mods in this replay…" : "HUD mods · " + s.hiddenHud.size() + " hidden", Button.Variant.SECONDARY,
                (Runnable) () -> minecraft.setScreen(new ReplayHudScreen(this, project())));
        tip("hudmods", "Choose which HUD mods show while watching and in videos of this replay");
    }

    private void renderTab() {
        ReplayProject.Render r = project().render;
        int[][] sizes = {{0, 0}, {1280, 720}, {1920, 1080}, {2560, 1440}, {3840, 2160}, {1080, 1920}};
        String[] names = {"Window size", "720p", "1080p", "1440p", "4K", "Vertical 1080×1920"};
        section("VIDEO");
        String proj = r.stereo() ? "360° VR (3D)" : r.sphere() ? "360°" : "Normal";
        rowDropdown("projection", "View", "360°: the whole sphere around the camera, for YouTube 360 and VR. VR (3D): one sphere per eye, for headsets",
                List.of("Normal", "360°", "360° VR (3D)"), proj,
                o -> r.projection = switch (o) { case "360°" -> "360"; case "360° VR (3D)" -> "360-3d"; default -> "flat"; });
        rowDropdown("size", "Size", r.sphere() ? "360°: the video's width (4K when it's the window size); 6 views are drawn per frame, so it takes longer"
                : "Renders at this size whatever your window is", List.of(names), names[sizeIndex(sizes, r)], o -> {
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
        rowDropdown("format", "Save as", "Image sequence: one PNG per frame in a folder (the sound as a WAV beside them), for video editors",
                List.of("Video (MP4)", "Image sequence (PNG)"), r.png() ? "Image sequence (PNG)" : "Video (MP4)",
                o -> r.format = o.startsWith("Image") ? "png" : "mp4");
        if (!r.sphere())
            rowToggle("depth", "Depth map", "Also saves a depth map in step with the video (white near, black far), for blur, fog and 3D effects in an editor",
                    r.depth, () -> r.depth = !r.depth);
        section("SOUND");
        String a = r.audio == null ? "sounds" : r.audio;
        rowDropdown("audio", "Sound", "Game sounds and voice chat as heard from the camera, in sync with the video. You won't hear it while it renders",
                List.of("Game", "Game + music", "Off"), switch (a) { case "music" -> "Game + music"; case "off" -> "Off"; default -> "Game"; },
                o -> r.audio = switch (o) { case "Game + music" -> "music"; case "Off" -> "off"; default -> "sounds"; });
        rowToggle("deep", "Deep slow motion", "In slow motion, sounds slow down too (lower and longer, like slowed-down tape)", r.slowSound, () -> r.slowSound = !r.slowSound);
        ry += 6;
        // The one primary action on this sheet.
        rowButtons("render", "Render video", Button.Variant.PRIMARY, (Runnable) () -> { save(); ReplayRender.start(); });
        tip("render", "Renders frame by frame (smooth whatever your FPS) to .minecraft/evade/renders");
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
            if (ReplayRender.lastDepth != null) {
                kit.text(kit.ellipsize("Depth map: " + ReplayRender.lastDepth.getFileName(), Role.SMALL, rw), rx, ry + 4, Tokens.N700, Role.SMALL);
                ry += 20;
            }
        }
    }

    // ------------------------------------------------------------------ camera actions

    /** A keyframe where the camera is now (replaces one at the same moment). */
    public static void addKeyframe(ReplayPlayer p) {
        if (mc.player == null) return;
        ReplayProject pr = p.project;
        double t = p.tick();
        Vec3 eye = mc.player.getEyePosition();
        pr.camera.removeIf(k -> Math.abs(k.tick - t) < 2);
        pr.camera.add(new ReplayProject.CamKey(t, eye.x, eye.y, eye.z, mc.player.getYRot(), mc.player.getXRot(), nextRoll, nextFov));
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
        if (mc.level == null || mc.player == null) return out;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player || !(e instanceof LivingEntity) || e.distanceToSqr(mc.player) > 96 * 96) continue;
            out.add(e);
        }
        out.sort(Comparator.comparing((Entity e) -> !(e instanceof Player)).thenComparingDouble(e -> e.distanceToSqr(mc.player)));
        return out.size() > 12 ? out.subList(0, 12) : out;
    }

    private Entity byUuid(String uuid) {
        if (uuid == null || uuid.isBlank() || mc.level == null) return null;
        for (Entity e : mc.level.entitiesForRendering()) if (e.getStringUUID().equals(uuid)) return e;
        return null;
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
        Vec3 c = e != null ? e.position().add(0, e.getEyeHeight() * 0.6, 0) : mc.player.getEyePosition().add(mc.player.getLookAngle().scale(6));
        Vec3 cam = mc.player.getEyePosition();
        double r = Math.max(3, Math.min(12, Math.hypot(cam.x - c.x, cam.z - c.z)));
        float start = (float) Math.toDegrees(Math.atan2(-(cam.x - c.x), cam.z - c.z));
        project().orbit(c, r, 1.5, player.tick(), 160, 360, start, nextFov);
        project().previewPath = true;
    }

    private void hideTargeted() {
        Entity t = mc.crosshairPickEntity;
        if (t == null && mc.player != null) {
            // the nearest entity close to where the camera points
            Vec3 eye = mc.player.getEyePosition(), dir = mc.player.getLookAngle();
            double best = 0.97;
            for (Entity e : candidates()) {
                Vec3 to = e.position().add(0, e.getBbHeight() / 2, 0).subtract(eye).normalize();
                double dot = to.dot(dir);
                if (dot > best) { best = dot; t = e; }
            }
        }
        if (t == null) { net.evadeclient.util.Notifications.push("Replay", "Look at a player or mob first", false); return; }
        if (t == player.self()) { project().scene.hideSelf = true; return; }
        if (!project().scene.hidden.contains(t.getStringUUID())) project().scene.hidden.add(t.getStringUUID());
        net.evadeclient.util.Notifications.push("Replay", "Hidden: " + t.getName().getString(), true);
    }

    private void nextMarker() {
        for (var m : player.meta.markers) if (m.tick() > player.tick() + 2) { player.seek(m.tick()); return; }
        if (!player.meta.markers.isEmpty()) player.seek(player.meta.markers.get(0).tick());
    }

    private void save() { player.saveProject(); }

    // ------------------------------------------------------------------ timeline

    private int tickAt(double mx) {
        int x0 = trackX0(), x1 = trackX1();
        double f = Math.max(0, Math.min(1, (mx - x0) / (x1 - x0)));
        return player.startTick() + (int) Math.round(f * (player.endTick() - player.startTick()));
    }

    private double xAt(double tick) {
        int x0 = trackX0(), x1 = trackX1();
        return x0 + (x1 - x0) * (tick - player.startTick()) / Math.max(1.0, player.endTick() - player.startTick());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        double mx = click.x() / vs, my = click.y() / vs;
        if (kit.mouseClicked(mx, my, click.button())) return true;
        int by = trackY();
        if (mx >= trackX0() - 6 && mx <= trackX1() + 6 && my >= by - 10 && my <= by + 22) {
            // a keyframe diamond?
            for (int i = 0; i < project().camera.size(); i++) {
                double kx = xAt(project().camera.get(i).tick);
                if (Math.abs(mx - kx) <= 5 && my >= by + 6) {
                    selectedKey = i;
                    player.seek((int) Math.round(project().camera.get(i).tick));
                    return true;
                }
            }
            dragging = true;
            dragTick = tickAt(mx);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (dragging) { dragTick = tickAt(click.x() / vs); return true; }
        return kit.mouseDragged(click.x() / vs, click.y() / vs, click.button()) || super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (dragging) {
            dragging = false;
            player.seek(tickAt(click.x() / vs));
            dragTick = -1;
            return true;
        }
        return kit.mouseReleased(click.x() / vs, click.y() / vs, click.button()) || super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (kit.mouseScrolled(x / vs, y / vs, v)) return true;
        if (x / vs >= sheetX()) { sheetScroll -= (float) v * 32; return true; }
        return false;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent input) {
        int k = input.key();
        if (kit.keyPressed(k, input.modifiers())) return true;
        if (k == InputConstants.KEY_E) { onClose(); return true; }
        if (k == InputConstants.KEY_P || k == InputConstants.KEY_SPACE) { player.togglePlay(); return true; }
        if (k == InputConstants.KEY_K) { addKeyframe(player); return true; }
        if ((k == InputConstants.KEY_DELETE || k == InputConstants.KEY_BACKSPACE) && selectedKey >= 0 && selectedKey < project().camera.size()) {
            project().camera.remove(selectedKey);
            selectedKey = -1;
            save();
            return true;
        }
        if (k == InputConstants.KEY_LEFT) { player.seek(player.tick() - 100); return true; }
        if (k == InputConstants.KEY_RIGHT) { player.seek(player.tick() + 100); return true; }
        return super.keyPressed(input);
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        // no blur: the world is the point
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        PanelFit fit = PanelFit.of(minecraft);
        vs = (float) fit.vs();
        compact = fit.compact();
        W = Math.round(width / vs);
        H = Math.round(height / vs);
        var m = ctx.pose();
        m.pushMatrix();
        m.scale(vs, vs);
        UiFont.designG = fit.fontG();
        kit.boundsW = W;
        kit.boundsH = H;
        int mx = (int) Math.floor(mouseX / vs), my = (int) Math.floor(mouseY / vs);
        kit.begin(ctx, mx, my);
        try {
            drawSheet(ctx);
            drawDock(ctx, mx, my);
            drawHint(ctx);
            kit.end();
        } finally {
            UiFont.designG = 0;
            m.popMatrix();
        }
    }

    /** The side sheet: tabs, then the tab's rows (scrolling when they don't fit), its bottom 8 above the dock. */
    private void drawSheet(GuiGraphics ctx) {
        int x1 = sheetX(), y1 = GAP, x2 = W - GAP, y2 = dockY() - GAP;
        panel(ctx, x1, y1, x2, y2);
        int pad = 16;
        Tabs.draw(kit, "tabs", x1 + pad, y1 + 10, x2 - x1 - 2 * pad, List.of("Camera", "Scene", "Render"), tab, t -> {
            if (!t.equals(tab)) { tab = t; sheetScroll = 0; }
        });
        int top = y1 + 10 + Tabs.H + 4, bottom = y2 - 8;
        int max = Math.max(0, sheetContent - (bottom - top));
        sheetScroll = Math.max(0, Math.min(max, sheetScroll));
        float sc = kit.anim("sheet#scroll", sheetScroll, net.evadeclient.gui.Motion.SMOOTH);
        rx = x1 + pad;
        rw = x2 - x1 - 2 * pad - (max > 0 ? 6 : 0);
        ry = top - Math.round(sc);
        ctx.enableScissor(x1, top, x2, bottom);
        kit.clipHits(x1, top, x2, bottom);
        try {
            switch (tab) {
                case "Scene" -> sceneTab();
                case "Render" -> renderTab();
                default -> cameraTab();
            }
        } finally {
            kit.unclipHits();
            ctx.disableScissor();
        }
        sheetContent = ry + Math.round(sc) - top + 6;
        if (max > 0) {
            Scrollbar.edgeFades(kit, x1 + 2, top, x2 - 2, bottom, Theme.alpha(Tokens.N100, 0.9f), sc > 1, sc < max - 1);
            Scrollbar.draw(kit, "sheet#bar", x2 - 6, top, bottom, sc, max, v -> { sheetScroll = v; kit.snapAnim("sheet#scroll", v); });
        }
    }

    private void panel(GuiGraphics ctx, int x1, int y1, int x2, int y2) {
        if (net.evadeclient.render.ui.Glass.on())
            Paint.glass(ctx, x1, y1, x2, y2, Tokens.R_LG, net.evadeclient.gui.kit.GlassStyle.SHEET, 0, -1, -1, 0, 0);
        else Paint.surface(ctx, x1, y1, x2, y2, Tokens.R_LG, Tokens.E4.withFill(Theme.alpha(Tokens.N100, 0.94f)), 0, Float.NaN);
    }

    /** The playback dock: transport, the time and speed, then the timeline with its ruler, markers and keyframes. */
    private void drawDock(GuiGraphics ctx, int mx, int my) {
        int x1 = GAP, x2 = W - GAP, y1 = dockY(), y2 = H - GAP;
        panel(ctx, x1, y1, x2, y2);
        int cy = y1 + 20, x = x1 + 12;
        PanelGlyphs.button(kit, "t:start", x, cy - 12, 24, "skip_start", "To the start", true, false, b -> player.seek(player.startTick()));
        x += 26;
        Button.draw(kit, "t:back", x, cy - 10, 44, Button.Size.SM, Button.Variant.GHOST, "−5 s", null, true, () -> player.seek(player.tick() - 100));
        kit.tooltip("t:back", "Back 5 seconds", "←", x, cy - 10, x + 44, cy + 10);
        x += 46;
        PanelGlyphs.button(kit, "t:play", x, cy - 12, 24, player.playing() ? "pause" : "play", "Play / pause (P)", true, false, b -> player.togglePlay());
        x += 26;
        Button.draw(kit, "t:fwd", x, cy - 10, 44, Button.Size.SM, Button.Variant.GHOST, "+5 s", null, true, () -> player.seek(player.tick() + 100));
        kit.tooltip("t:fwd", "On 5 seconds", "→", x, cy - 10, x + 44, cy + 10);
        x += 56;
        // time
        String now = player.seeking() ? "Loading…" : Replays.time(player.seconds(player.tick()));
        String total = " / " + Replays.time(player.seconds(player.endTick()));
        int ty = Math.round(UiFont.centredY(Role.STRONG, cy, kit.smooth));
        UiFont.drawTabular(ctx, font, now, x, ty, Tokens.N950, Role.STRONG, kit.smooth);
        x += UiFont.tabularWidth(font, now, Role.STRONG, kit.smooth);
        UiFont.drawTabular(ctx, font, total, x, ty, Tokens.N700, Role.STRONG, kit.smooth);
        x += UiFont.tabularWidth(font, total, Role.STRONG, kit.smooth) + 12;
        // speed: − [1×] +
        PanelGlyphs.button(kit, "t:slower", x, cy - 10, 20, "chev_down", "Slower", true, false, b -> player.setSpeed(player.speed() / 2));
        x += 22;
        String sp = Replays.trim(player.speed()) + "×";
        int sw = Math.max(34, kit.width(sp, Role.LABEL) + 12);
        Paint.surface(ctx, x, cy - 9, x + sw, cy + 9, Tokens.R_XS, Tokens.SUNKEN.withFill(Tokens.N150), 0, Float.NaN);
        kit.textCentredY(sp, x + (sw - kit.width(sp, Role.LABEL)) / 2, cy, Tokens.N950, Role.LABEL);
        x += sw + 2;
        PanelGlyphs.button(kit, "t:faster", x, cy - 10, 20, "chev_up", "Faster", true, false, b -> player.setSpeed(player.speed() * 2));
        x += 30;
        if (!player.meta.markers.isEmpty() && x + 120 < x2 - 12) {
            int bw = Button.width(kit, "Next marker", Button.Size.SM, null, false);
            Button.draw(kit, "t:marker", x2 - 12 - bw, cy - 10, bw, Button.Size.SM, Button.Variant.GHOST, "Next marker", null, true, this::nextMarker);
        }
        // timeline: ruler ticks and times, render range, played part, markers, keyframes, speed keys, playhead
        int by = trackY(), x0 = trackX0(), xe = trackX1();
        int span = Math.max(1, player.endTick() - player.startTick());
        int stepSecs = span / 20 > 300 ? 60 : span / 20 > 60 ? 10 : 5;
        for (int s = 0; s * 20 <= span; s += stepSecs) {
            float tx = (float) xAt(player.startTick() + s * 20);
            Paint.rect(ctx, tx, by - 8, tx + 1, by - 4, 0, Tokens.N500);
            if (s % (stepSecs * 2) == 0 && tx + 30 < xe) kit.text(Replays.time(s), Math.round(tx) + 3, by - 13, Tokens.N600, Role.TINY);
        }
        Paint.rect(ctx, x0, by - 2, xe, by + 2, 2, Theme.alpha(Tokens.N400, 0.9f));
        ReplayProject.Render r = project().render;
        if (r.from >= 0) Paint.rect(ctx, (float) xAt(r.from), by - 2, (float) xAt(r.to), by + 2, 2, Theme.alpha(Tokens.OK, 0.55f));
        float played = (float) xAt(player.tick());
        if (played > x0 + 1) Paint.rect(ctx, x0, by - 2, played, by + 2, 2, Tokens.N800);
        for (var mk : player.meta.markers) {
            float kx = (float) xAt(mk.tick());
            Paint.rect(ctx, kx - 1, by - 6, kx + 1, by + 6, 1, Tokens.WARN);
            kit.tooltip("mk" + mk.tick(), mk.label(), null, Math.round(kx) - 4, by - 8, Math.round(kx) + 4, by + 8);
        }
        var keys = project().camera;
        if (keys.size() >= 2) Paint.rect(ctx, (float) xAt(keys.get(0).tick), by + 10, (float) xAt(keys.get(keys.size() - 1).tick), by + 11, 0, Theme.alpha(Tokens.INFO, 0.45f));
        for (int i = 0; i < keys.size(); i++) {
            float kx = (float) xAt(keys.get(i).tick);
            boolean sel = i == selectedKey;
            var mm = ctx.pose();
            mm.pushMatrix();
            mm.translate(kx, by + 10.5f);
            mm.rotate((float) Math.toRadians(45));
            Paint.rect(ctx, -3.5f, -3.5f, 3.5f, 3.5f, 1, sel ? 0xFFFFFFFF : Tokens.INFO);
            mm.popMatrix();
        }
        for (var s : project().speeds) {
            float sx = (float) xAt(s.tick);
            Paint.rect(ctx, sx - 2, by + 16, sx + 2, by + 20, 1, Tokens.N800);
        }
        float ph = (float) xAt(dragTick >= 0 ? dragTick : player.tick());
        Paint.rect(ctx, ph - 0.75f, by - 9, ph + 0.75f, by + 9, 0, 0xFFFFFFFF);
        Paint.circle(ctx, ph, by, 10, Theme.alpha(Tokens.N0, 0.35f));
        Paint.circle(ctx, ph, by, 8, 0xFFFFFFFF);
    }

    /** The how-to chip at the top left: up to 2 lines, never over the sheet. */
    private void drawHint(GuiGraphics ctx) {
        var keys = project().camera;
        String help = keys.isEmpty() ? "Close (E), fly to a spot and press K. Move on in time, fly somewhere else, K again: that's a camera path."
                : keys.size() + " camera keyframes · click one on the timeline to select it · Delete removes it · E closes to fly";
        int maxW = Math.min(520, sheetX() - GAP - 24 - 20);
        List<String> lines = kit.wrap(help, Role.SMALL, maxW, 2);
        int w = 0;
        for (String l : lines) w = Math.max(w, kit.width(l, Role.SMALL));
        int h = 10 + lines.size() * 12;
        Paint.surface(ctx, GAP, GAP, GAP + w + 20, GAP + h, Tokens.R_SM, Tokens.E3.withFill(Theme.alpha(Tokens.N200, 0.92f)), 0, Float.NaN);
        int y = GAP + 5;
        for (String l : lines) { kit.text(l, GAP + 10, y + 1, Tokens.N900, Role.SMALL); y += 12; }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { save(); super.onClose(); }

    @Override
    public void removed() {
        if (hudBefore != null) { GameUi.setHudHidden(hudBefore); hudBefore = null; }
        super.removed();
    }

    // ------------------------------------------------------------------ small helpers

    private static int indexOf(int[] values, int v) {
        for (int i = 0; i < values.length; i++) if (values[i] == v) return i;
        return 0;
    }

    private static int sizeIndex(int[][] sizes, ReplayProject.Render r) {
        for (int i = 0; i < sizes.length; i++) if (sizes[i][0] == r.width && sizes[i][1] == r.height) return i;
        return 0;
    }
}
