package net.evadeclient.gui;

import net.evadeclient.util.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.evadeclient.EvadeClient;
import net.evadeclient.api.ApiTeams;
import net.evadeclient.api.ApiWaypoints;
import net.evadeclient.map.MapDraw;
import net.evadeclient.map.MapShading;
import net.evadeclient.map.MapStore;
import net.evadeclient.map.MapTextures;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.module.misc.StreamerMode;
import net.evadeclient.module.visuals.Waypoints;
import net.evadeclient.module.visuals.Waypoints.Point;
import net.evadeclient.module.visuals.WorldMap;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.ServerRules;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * The World Map: the ground you've explored in this dimension, full screen. Drag to move, scroll to zoom (around the
 * cursor), click to add a waypoint, right-click a waypoint to edit it, make it your target or delete it. Shows your
 * position arrow, your waypoints (and the server's), the team mates a server shares that are loaded near you, and
 * under the cursor its coordinates (not where the server hides coordinates from F3, nor in Streamer Mode) and, for
 * chunks loaded right now, its biome. Never anything you haven't loaded, nothing underground, no other players.
 */
public final class WorldMapScreen extends Screen {
    private static final int BG = 0xFF0C0C0F, BAR_H = 26;
    private static final float MIN_ZOOM_ABS = 0.0625f, MAX_ZOOM = 16f;
    /** The view kept between openings in the same session (world, dimension): position and zoom. */
    private static double savedX, savedZ;
    private static float savedZoom = 1f;
    private static String savedFor;

    private final Screen parent;
    private final MapTextures textures = new MapTextures();
    private double camX, camZ;
    private float zoom;
    private boolean smooth = true;
    private boolean followPlayer;

    // input
    private boolean pressed, dragged;
    private double pressX, pressY;
    private final List<Hit> hits = new ArrayList<>();
    private record Hit(int x1, int y1, int x2, int y2, IntConsumer action) {}

    // right-click menu on a waypoint
    private Point menuPoint;
    private int menuX, menuY;

    // what the cursor info said last frame (tests)
    private List<String> lastInfo = List.of();

    private WorldMapScreen(Screen parent) {
        super(Component.literal("World Map"));
        this.parent = parent;
    }

    /** Opens the map (key, command, menu), or says why it can't. */
    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        WorldMap wm = EvadeClient.modules == null ? null : EvadeClient.modules.get(WorldMap.class);
        if (mc.level == null || mc.player == null) { Notifications.push("World Map", "Join a world to see its map", false); return; }
        if (wm == null || ServerRules.isDisabled(wm)) { Notifications.push("World Map", "Disabled by this server", false); return; }
        if (!wm.isEnabled()) { Notifications.push("World Map", "Turn on World Map (Visuals) to use it", false); return; }
        mc.setScreen(new WorldMapScreen(parent));
    }

    /** From the menu's sidebar. */
    public static void openFromMenu() { open(Minecraft.getInstance().screen); }

    private static WorldMap wm() { return EvadeClient.modules == null ? null : EvadeClient.modules.get(WorldMap.class); }
    private static Waypoints wp() { return EvadeClient.modules == null ? null : EvadeClient.modules.get(Waypoints.class); }

    @Override
    protected void init() {
        ClientSettings s = EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class);
        smooth = s == null || s.smoothFont.get();
        if (zoom == 0) {
            String here = MapStore.dimension() + "|" + (minecraft.level == null ? "" : minecraft.level.hashCode());
            if (here.equals(savedFor)) { camX = savedX; camZ = savedZ; zoom = savedZoom; }
            else centre();
        }
    }

    private void centre() {
        LocalPlayer p = minecraft.player;
        if (p != null) { camX = p.getX(); camZ = p.getZ(); }
        if (zoom == 0) zoom = 1f;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        savedX = camX; savedZ = camZ; savedZoom = zoom;
        savedFor = MapStore.dimension() + "|" + (minecraft.level == null ? "" : minecraft.level.hashCode());
        textures.close();
        super.removed();
    }

    @Override
    public void tick() {
        WorldMap w = wm();
        // The server switched the map off (or you left): close.
        if (minecraft.level == null || w == null || !w.isEnabled() || ServerRules.isDisabled(w)) onClose();
    }

    // ================================================================== maths

    private float sx(double wx) { return (float) ((wx - camX) * zoom + width / 2.0); }
    private float sy(double wz) { return (float) ((wz - camZ) * zoom + height / 2.0); }
    private double wx(double sx) { return (sx - width / 2.0) / zoom + camX; }
    private double wz(double sy) { return (sy - height / 2.0) / zoom + camZ; }

    /** Zoomed out no further than a screenful of regions fits in the map's memory. */
    private float minZoom() {
        int cap = Math.max(4, (int) (MapStore.capacity() * 0.75));
        float z = MIN_ZOOM_ABS;
        while (z < 1f) {
            double cols = width / (512.0 * z) + 2, rows = height / (512.0 * z) + 2;
            if (cols * rows <= cap) break;
            z *= 1.25f;
        }
        return z;
    }

    private int shadeMode() { WorldMap w = wm(); return w == null ? MapShading.SMOOTH : MapShading.mode(w.shading.get()); }
    private boolean waterDepth() { WorldMap w = wm(); return w == null || w.waterDepth.get(); }

    private boolean coordsHidden() {
        return (minecraft.player != null && minecraft.player.isReducedDebugInfo()) || StreamerMode.hidesCoordinates();
    }

    // ================================================================== render

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, Tokens.N25 | 0xFF000000);
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        hits.clear();
        LocalPlayer p = minecraft.player;
        if (p == null || minecraft.level == null) return;
        zoom = Mth.clamp(zoom, minZoom(), MAX_ZOOM);
        float td = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        double px = Mth.lerp(td, p.xo, p.getX()), pz = Mth.lerp(td, p.zo, p.getZ());
        if (followPlayer) { camX = px; camZ = pz; }

        boolean ceiling = minecraft.level.dimensionType().hasCeiling();
        // GUI elements in one layer are batched by pipeline, not drawn in order: each stage gets its own layer.
        ctx.nextStratum();
        int mode = shadeMode();
        boolean wd = waterDepth();
        if (!ceiling && textures.begin(mode, wd)) {
            drawTerrain(ctx, mode, wd);
            ctx.nextStratum();
            WorldMap w = wm();
            if (w == null || w.showWaypoints.get()) drawWaypoints(ctx, mx, my);
            if (w == null || w.showTeammates.get()) drawTeammates(ctx, td);
            ctx.nextStratum();
            drawArrow(ctx, sx(px), sy(pz), p.getViewYRot(td));
        } else {
            String a = ceiling && minecraft.level.dimension() == Level.NETHER ? "No map in the Nether" : ceiling ? "No map in this dimension" : "Nothing mapped here yet";
            String b = ceiling ? "Its ground is under a solid roof: mapping below it would show caves, so Evade doesn’t."
                    : "Walk around: the ground you load is mapped as you go.";
            net.evadeclient.gui.kit.Paint.circle(ctx, width / 2f, height / 2f - 44, 56, Tokens.N200);
            net.evadeclient.util.Icons.draw(ctx, "map", width / 2 - 14, height / 2 - 58, 28, Tokens.N600);
            centred(ctx, a, height / 2 - 4, Tokens.N900, Role.TITLE);
            centred(ctx, b, height / 2 + 16, Tokens.N700, Role.BODY);
        }

        ctx.nextStratum();
        drawBar(ctx, mx, my, ceiling);
        if (!ceiling) drawInfo(ctx, mx, my);
        if (menuPoint != null) { ctx.nextStratum(); drawMenu(ctx, mx, my); }
        textures.trim(Math.max(16, MapStore.capacity() / 2));
    }

    private void drawTerrain(GuiGraphics ctx, int mode, boolean wd) {
        drawnRegions = 0;
        int rx0 = Mth.floor(wx(0)) >> 9, rx1 = Mth.floor(wx(width)) >> 9;
        int rz0 = Mth.floor(wz(0)) >> 9, rz1 = Mth.floor(wz(height)) >> 9;
        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) {
                GpuTextureView v = textures.view(rx, rz, mode, wd);
                if (v == null) continue;
                drawnRegions++;
                MapDraw.texture(ctx, v, sx(rx * 512.0), sy(rz * 512.0), sx((rx + 1) * 512.0), sy((rz + 1) * 512.0), 0xFFFFFFFF);
            }
        }
    }

    /** Waypoints of this dimension (yours, then the server's), with names when there's room. */
    private void drawWaypoints(GuiGraphics ctx, int mx, int my) {
        Waypoints w = wp();
        if (w == null) return;
        String dim = w.currentDim();
        Point target = w.target();
        boolean labels = zoom >= 0.35f;
        for (Point pt : w.allInWorld()) {
            if (!pt.dim().equals(dim) || (pt.hidden() && !pt.equals(target))) continue;
            drawPoint(ctx, pt.x(), pt.z(), Waypoints.color(pt), pt.name(), pt.equals(target), labels || near(pt.x(), pt.z(), mx, my));
        }
        for (ApiWaypoints.ServerWaypoint s : ApiWaypoints.all()) {
            if (s.dim() != null && !s.dim().equals(dim)) continue;
            drawPoint(ctx, s.x(), s.z(), s.color(), s.name(), false, labels || near(s.x(), s.z(), mx, my));
        }
    }

    private boolean near(int x, int z, double mx, double my) {
        float dx = sx(x + 0.5) - (float) mx, dy = sy(z + 0.5) - (float) my;
        return dx * dx + dy * dy <= 36;
    }

    private void drawPoint(GuiGraphics ctx, int x, int z, int color, String name, boolean target, boolean label) {
        float cx = sx(x + 0.5), cy = sy(z + 0.5);
        if (cx < -40 || cy < -20 || cx > width + 40 || cy > height + 20) return;
        int d = target ? 8 : 6;
        int ix = Math.round(cx - d / 2f), iy = Math.round(cy - d / 2f);
        if (target) Theme.disc(ctx, ix - 3, iy - 3, d + 6, Theme.alpha(0xFFFFFFFF, 0.5f));
        Theme.disc(ctx, ix - 1, iy - 1, d + 2, 0xC0000000);
        Theme.disc(ctx, ix, iy, d, color | 0xFF000000);
        if (label && name != null) {
            int tw = UiFont.width(font, name, Role.SMALL, smooth);
            int tx = Math.round(cx - tw / 2f), ty = iy + d + 3;
            Theme.round(ctx, tx - 3, ty - 2, tx + tw + 3, ty + 8, 0xA0000000, 2);
            UiFont.draw(ctx, font, name, tx, ty, Tokens.N950, Role.SMALL, smooth);
        }
    }

    /** Team mates the server shared, only those already loaded near you (as on the Minimap). */
    private void drawTeammates(GuiGraphics ctx, float td) {
        for (var m : net.evadeclient.api.ApiTeamStatus.mates()) {
            var at = net.evadeclient.api.ApiTeamStatus.position(m, td);
            if (at != null && m.health() != 0) drawPoint(ctx, Mth.floor(at.x), Mth.floor(at.z), net.evadeclient.api.ApiTeamStatus.color(), m.name(), false, true);
        }
        if (!ApiTeams.any()) return;
        for (ApiTeams.Member m : ApiTeams.loaded()) {
            var o = m.player();
            float cx = sx(Mth.lerp(td, o.xo, o.getX())), cy = sy(Mth.lerp(td, o.zo, o.getZ()));
            int ix = Math.round(cx - 2.5f), iy = Math.round(cy - 2.5f);
            Theme.disc(ctx, ix - 1, iy - 1, 7, 0xC0000000);
            Theme.disc(ctx, ix, iy, 5, m.color());
        }
    }

    private void drawArrow(GuiGraphics ctx, float cx, float cy, float yaw) {
        float dx = -Mth.sin(yaw * Mth.DEG_TO_RAD), dy = Mth.cos(yaw * Mth.DEG_TO_RAD);
        float qx = -dy, qy = dx;
        dart(ctx, cx, cy, dx, dy, qx, qy, 1.9f, 0xC0000000);
        dart(ctx, cx, cy, dx, dy, qx, qy, 1.35f, 0xFFFFFFFF);
    }

    private static void dart(GuiGraphics ctx, float cx, float cy, float dx, float dy, float qx, float qy, float k, int color) {
        float tip = 5f * k, back = 3.5f * k, side = 3.5f * k, notch = 1.2f * k;
        MapDraw.quad(ctx, cx + dx * tip, cy + dy * tip, cx - dx * back + qx * side, cy - dy * back + qy * side,
                cx - dx * notch, cy - dy * notch, cx - dx * back - qx * side, cy - dy * back - qy * side, color);
    }

    private void drawBar(GuiGraphics ctx, int mx, int my, boolean ceiling) {
        // A dithered scrim under the chrome (no hard band), then the title and the actions.
        net.evadeclient.gui.kit.Paint.vgradient(ctx, 0, 0, width, BAR_H + 22, 0, Theme.alpha(Tokens.N0, 0.78f), Theme.alpha(Tokens.N0, 0f));
        net.evadeclient.gui.kit.Paint.rect(ctx, 10, 5, 30, 25, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.9f));
        net.evadeclient.util.Icons.draw(ctx, "map", 13, 8, 14, Tokens.N900);
        float ty = UiFont.centredY(Role.TITLE, 15, smooth);
        text(ctx, "World Map", 38, Math.round(ty), Tokens.N950, Role.TITLE);
        String dim = Waypoints.dimensionName(minecraft.level.dimension().identifier().toString());
        int x = iconButton(ctx, "close", width - 8, 5, mx, my, b -> onClose());
        x = button(ctx, "Waypoints", x - 6, 6, mx, my, false, b -> minecraft.setScreen(new WaypointManagerScreen(this)));
        if (!ceiling) {
            x = button(ctx, followPlayer ? "Following" : "Follow", x - 6, 6, mx, my, followPlayer, b -> followPlayer = !followPlayer);
            x = button(ctx, "Centre", x - 6, 6, mx, my, false, b -> { followPlayer = false; centre(); });
        }
        // The dimension, and what the map shows, as far as the buttons leave room for them.
        int sx = 38 + UiFont.width(font, "World Map", Role.TITLE, smooth) + 10;
        for (String sub : new String[]{dim + " · explored ground only", dim}) {
            if (sx + UiFont.width(font, sub, Role.SMALL, smooth) > x - 8) continue;
            text(ctx, sub, sx, Math.round(UiFont.centredY(Role.SMALL, 15.5f, smooth)), Tokens.N800, Role.SMALL);
            break;
        }
    }

    /** Bottom-left: the cursor's coordinates and biome, and the controls. */
    private void drawInfo(GuiGraphics ctx, int mx, int my) {
        List<String> lines = cursorInfo(mx, my);
        lastInfo = lines;
        int w = 0;
        for (String s : lines) w = Math.max(w, UiFont.tabularWidth(font, s, Role.LABEL, smooth));
        String hint = "Drag to move · Scroll to zoom · Click: add waypoint · Right-click a waypoint: edit";
        int hw = UiFont.width(font, hint, Role.SMALL, smooth);
        // On a narrow window the box stands above the controls instead of beside them.
        int up = 6 + w + 14 > width - hw - 24 ? 16 : 0;
        int y = height - 10 - 11 * lines.size() - up;
        if (!lines.isEmpty()) {
            net.evadeclient.gui.kit.Paint.surface(ctx, 6, y - 6, 6 + w + 14, height - 6 - up, Tokens.R_MD,
                    Tokens.E4.withFill(Theme.alpha(Tokens.N300, 0.9f)), 0, Float.NaN);
            for (String s : lines) { net.evadeclient.util.UiFont.drawTabular(ctx, font, s, 13, y, Tokens.N950, Role.LABEL, smooth); y += 11; }
        }
        net.evadeclient.gui.kit.Paint.pill(ctx, width - hw - 18, height - 18, width - 6, height - 4, Theme.alpha(Tokens.N0, 0.55f));
        text(ctx, hint, width - hw - 12, Math.round(UiFont.centredY(Role.SMALL, height - 11, smooth)), Tokens.N800, Role.SMALL);
    }

    /**
     * What the info box says about screen point (mx, my): "X 120  Y 64  Z -40" (hidden where the server hides
     * coordinates, or in Streamer Mode) and the biome, only for a chunk loaded right now.
     */
    public List<String> cursorInfo(double mx, double my) {
        List<String> out = new ArrayList<>();
        if (minecraft.level == null || my < BAR_H) return out;
        int x = Mth.floor(wx(mx)), z = Mth.floor(wz(my));
        LevelChunk chunk = minecraft.level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        boolean explored = MapStore.column(x, z) != 0;
        if (!explored && chunk == null) return out;
        boolean hidden = coordsHidden();
        if (hidden) out.add("Coordinates hidden");
        else if (chunk != null) out.add("X " + x + "  Y " + chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + "  Z " + z);
        else out.add("X " + x + "  Z " + z);
        if (chunk != null && !hidden) {
            int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
            minecraft.level.getBiome(new BlockPos(x, y, z)).unwrapKey().ifPresent(k ->
                    out.add(Component.translatable(Util.makeDescriptionId("biome", k.identifier())).getString()));
        }
        return out;
    }

    /** Test hook: the info box's lines last frame. */
    public List<String> infoForTest() { return lastInfo; }

    /** Test hook: world block under screen point (x, y). */
    public double[] worldAtForTest(double x, double y) { return new double[]{wx(x), wz(y)}; }

    /** Test hook: screen point of world block (x, z). */
    public float[] screenAtForTest(double x, double z) { return new float[]{sx(x), sy(z)}; }

    // ================================================================== right-click menu

    private void drawMenu(GuiGraphics ctx, int mx, int my) {
        Waypoints w = wp();
        if (w == null) { menuPoint = null; return; }
        String[] items = {"Edit", w.target() != null && w.target().equals(menuPoint) ? "Clear target" : "Set as target", "Delete"};
        int mw = 0;
        for (String s : items) mw = Math.max(mw, UiFont.width(font, s, Role.LABEL, smooth));
        mw = Math.max(mw, UiFont.width(font, menuPoint.name(), Role.SMALL, smooth)) + 20;
        int x1 = Math.min(menuX, width - mw - 4), y1 = Math.min(menuY, height - 18 - items.length * 16);
        int y2 = y1 + 16 + items.length * 16;
        net.evadeclient.gui.kit.Paint.surface(ctx, x1, y1, x1 + mw, y2, Tokens.R_MD, Tokens.E4, 0, Float.NaN);
        text(ctx, menuPoint.name(), x1 + 8, y1 + 5, Tokens.N700, Role.SMALL);
        Point pt = menuPoint;
        for (int i = 0; i < items.length; i++) {
            int iy = y1 + 15 + i * 16;
            boolean hv = mx >= x1 && mx < x1 + mw && my >= iy && my < iy + 16;
            if (hv) net.evadeclient.gui.kit.Paint.rect(ctx, x1 + 3, iy, x1 + mw - 3, iy + 16, Tokens.R_SM,
                    i == 2 ? Theme.alpha(Tokens.DANGER, 0.14f) : Tokens.N350);
            text(ctx, items[i], x1 + 8, iy + 4, i == 2 ? Tokens.DANGER : Tokens.N950, Role.LABEL);
            int idx = i;
            hits.add(new Hit(x1, iy, x1 + mw, iy + 16, b -> menuAction(pt, idx)));
        }
        hits.add(new Hit(x1, y1, x1 + mw, y2, b -> {}));
    }

    private void menuAction(Point pt, int idx) {
        Waypoints w = wp();
        menuPoint = null;
        if (w == null) return;
        switch (idx) {
            case 0 -> minecraft.setScreen(WaypointManagerScreen.editing(this, pt));
            case 1 -> w.setTarget(pt.equals(w.target()) ? null : pt);
            case 2 -> { if (w.deletePoint(pt) >= 0) Notifications.push("Waypoints", "Deleted " + pt.name(), true); }
            default -> {}
        }
    }

    /** Your own waypoint (this dimension) under screen point (mx, my), or null. */
    private Point pointAt(double mx, double my) {
        Waypoints w = wp();
        if (w == null) return null;
        String dim = w.currentDim();
        Point best = null;
        float bestD = 49;
        for (Point pt : w.allInWorld()) {
            if (!pt.dim().equals(dim) || pt.hidden()) continue;
            float dx = sx(pt.x() + 0.5) - (float) mx, dy = sy(pt.z() + 0.5) - (float) my;
            float d = dx * dx + dy * dy;
            if (d < bestD) { bestD = d; best = pt; }
        }
        return best;
    }

    /** Opens the right-click menu for the waypoint under (mx, my); false if there is none. */
    public boolean openMenuAt(double mx, double my) {
        Point pt = pointAt(mx, my);
        if (pt == null) return false;
        menuPoint = pt;
        menuX = (int) mx;
        menuY = (int) my;
        return true;
    }

    /** Test hook: the waypoint whose menu is open. */
    public Point menuForTest() { return menuPoint; }

    /** A click on the map: a new waypoint there (on the ground if that chunk is loaded, else at your height). */
    public Point addWaypointAt(double mx, double my) {
        Waypoints w = wp();
        if (w == null || minecraft.level == null || minecraft.level.dimensionType().hasCeiling()) return null;
        int x = Mth.floor(wx(mx)), z = Mth.floor(wz(my));
        LevelChunk chunk = minecraft.level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk == null && MapStore.column(x, z) == 0) {
            Notifications.push("World Map", "You haven’t explored there", false);
            return null;
        }
        int y = chunk != null ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1 : minecraft.player.getBlockY();
        Point added = w.addAt(w.freeName("Waypoint"), null, new BlockPos(x, y, z));
        if (added != null) Notifications.push("Waypoints", net.evadeclient.util.Lang.fmt("Added {0} · right-click it to edit", added.name()), true);
        return added;
    }

    // ================================================================== input

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        double mx = click.x(), my = click.y();
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (mx >= h.x1 && mx < h.x2 && my >= h.y1 && my < h.y2) { h.action.accept(click.button()); return true; }
        }
        if (menuPoint != null) { menuPoint = null; return true; }
        if (minecraft.level == null || minecraft.level.dimensionType().hasCeiling()) return true;
        if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT) { openMenuAt(mx, my); return true; }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            pressed = true;
            dragged = false;
            pressX = mx;
            pressY = my;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (!pressed) return false;
        if (!dragged && Math.abs(click.x() - pressX) + Math.abs(click.y() - pressY) > 3) dragged = true;
        if (dragged) {
            followPlayer = false;
            camX -= dx / zoom;
            camZ -= dy / zoom;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (pressed && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            pressed = false;
            if (!dragged && click.y() >= BAR_H) addWaypointAt(click.x(), click.y());
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (v == 0) return false;
        double bx = wx(mx), bz = wz(my);
        zoom = Mth.clamp(zoom * (float) Math.pow(1.25, v), minZoom(), MAX_ZOOM);
        // Keep the block under the cursor where it is.
        camX = bx - (mx - width / 2.0) / zoom;
        camZ = bz - (my - height / 2.0) / zoom;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        WorldMap w = wm();
        if (key == InputConstants.KEY_ESCAPE && menuPoint != null) { menuPoint = null; return true; }
        if (key == InputConstants.KEY_ESCAPE || (w != null && key == w.openKey.get() && key != Keys.NONE)) {
            if (w != null && key == w.openKey.get()) w.holdOff();
            onClose();
            return true;
        }
        if (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_C) { followPlayer = false; centre(); return true; }
        return super.keyPressed(input);
    }

    private int drawnRegions;

    /** Test hook: what the last frame drew. */
    public String drawnForTest() {
        return "regions " + drawnRegions + ", zoom " + zoom + ", centre " + Math.round(camX) + "," + Math.round(camZ) + ", size " + width + "x" + height;
    }

    /** Test hook: region textures on the GPU. */
    public int texturesForTest() { return textures.count(); }

    /** Test hook: zoom and centre. */
    public void setViewForTest(double x, double z, float z0) { camX = x; camZ = z; zoom = z0; followPlayer = false; }

    // ================================================================== small UI helpers

    private void text(GuiGraphics ctx, String s, int x, int y, int color, Role r) {
        UiFont.draw(ctx, font, s, x, y, color, r, smooth);
    }

    private void centred(GuiGraphics ctx, String s, int y, int color, Role r) {
        int w = UiFont.width(font, s, r, smooth);
        text(ctx, s, (width - w) / 2, y, color, r);
    }

    /** A kit-style secondary button (18 tall) ending at {@code right}; {@code on}: switched on (accent surface). */
    private int button(GuiGraphics ctx, String label, int right, int y, int mx, int my, boolean on, IntConsumer action) {
        int w = UiFont.width(font, label, Role.LABEL, smooth) + 20;
        int x1 = right - w, h = 18;
        boolean hv = mx >= x1 && mx < right && my >= y && my < y + h;
        int fill = on ? Tokens.ACCENT_SURFACE : hv ? Tokens.N300 : Tokens.N250;
        net.evadeclient.gui.kit.Paint.surface(ctx, x1, y, right, y + h, Tokens.R_SM, Tokens.E3.noAmbient().withFill(fill), hv ? 1f : 0f, mx - x1);
        if (on) net.evadeclient.gui.kit.Paint.ring(ctx, x1, y, right, y + h, Tokens.R_SM, Theme.alpha(Tokens.A500, 0.55f), 1);
        text(ctx, label, x1 + 10, Math.round(UiFont.centredY(Role.LABEL, y + h / 2f, smooth)), hv || on ? Tokens.N950 : Tokens.N900, Role.LABEL);
        hits.add(new Hit(x1, y, right, y + h, action));
        return x1;
    }

    /** A 20 px ghost icon button ending at {@code right}. */
    private int iconButton(GuiGraphics ctx, String icon, int right, int y, int mx, int my, IntConsumer action) {
        int s = 20, x1 = right - s;
        boolean hv = mx >= x1 && mx < right && my >= y && my < y + s;
        if (hv) net.evadeclient.gui.kit.Paint.rect(ctx, x1, y, right, y + s, Tokens.R_SM, Theme.alpha(Tokens.N250, 0.85f));
        net.evadeclient.util.Icons.draw(ctx, icon, x1 + 4, y + 4, 12, hv ? Tokens.N950 : Tokens.N800);
        hits.add(new Hit(x1, y, right, y + s, action));
        return x1;
    }
}
