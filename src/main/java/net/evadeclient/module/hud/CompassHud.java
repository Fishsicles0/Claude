package net.evadeclient.module.hud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.evadeclient.EvadeClient;
import net.evadeclient.api.ApiTeamStatus;
import net.evadeclient.hud.HudDraw;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.visuals.Waypoints;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * A horizontal compass strip showing your heading (or the heading of the player you're spectating, or of the
 * camera), with your waypoints, last death and the world spawn marked on it. Centred at the top by default, below
 * any boss bars; steps aside while the tab list is open.
 */
public class CompassHud extends HudElementModule {
    /** Labels from yaw 0 (south) going clockwise, as Minecraft's yaw does. */
    private static final String[] LABELS_4 = {"S", "W", "N", "E"};
    private static final String[] LABELS_8 = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
    private static final String[] LABELS_16 = {"S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
            "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE"};
    private static final int DEFAULT_Y = 2, STRIP = 13, READOUT = 12;
    private static final int SPAWN_COLOR = 0xFF3BE37A;
    /** Pixels per degree of older versions' strip at Zoom 1 (for moving Zoom onto Field Of View). */
    private static final double LEGACY_PX_PER_DEG = 1.6;

    private final NumberSetting stripWidth = add(new NumberSetting("Width", 180, 100, 400, 10)
            .describe("Width of the strip."));
    private final NumberSetting fov = add(new NumberSetting("Field Of View", 110, 60, 360, 10)
            .describe("How many degrees the strip shows across its width."));
    private final ModeSetting minorTicks = add(new ModeSetting("Minor Ticks", "15°", "Off", "5°", "10°", "15°")
            .describe("Small marks between the labels, every this many degrees."));
    private final BooleanSetting edgeFade = add(new BooleanSetting("Edge Fade", true)
            .describe("Fade the labels and marks out towards the ends of the strip."));
    private final ModeSetting points = add(new ModeSetting("Points", "8 Points", "4 Points", "8 Points", "16 Points")
            .describe("Which directions are labelled: N E S W, with NE SE SW NW, or with NNE ENE and so on too."));
    private final BooleanSetting degreeNumbers = add(new BooleanSetting("Degree Numbers", false)
            .describe("Small bearings (30, 60, ...) between the labels."));
    private final ColorSetting northColor = add(new ColorSetting("North Color", 0xFFFF4D5E)
            .describe("Colour of the N label."));
    private final ColorSetting labelColor = add(new ColorSetting("Label Color", 0xFFFFFFFF)
            .describe("Colour of the other labels (in-between directions a little darker)."));
    private final ColorSetting pointerColor = add(new ColorSetting("Pointer Color", 0xFFE11D2E)
            .describe("Colour of the mark at the centre of the strip."));
    private final ModeSetting readout = add(new ModeSetting("Readout", "Degrees", "Off", "Degrees", "Degrees + Point", "Point + Axis")
            .describe("Your heading as text: in degrees (not where the server hides coordinates), with its compass point, or the point and the axis you face."));
    private final ModeSetting readoutPosition = add(new ModeSetting("Readout Position", "Below", "Below", "Above")
            .describe("Show the readout under the strip or over it."));
    private final ModeSetting headingSource = add(new ModeSetting("Heading Source", "Player", "Player", "Camera")
            .describe("Follow where you (or the player you spectate) face, or where the camera looks, e.g. while using Freelook."));
    private final BooleanSetting waypointMarkers = add(new BooleanSetting("Waypoint Markers", true)
            .describe("Mark your waypoints on the strip (needs Waypoints on)."));
    private final BooleanSetting deathMarker = add(new BooleanSetting("Death Marker", true)
            .describe("Mark where you last died."));
    private final BooleanSetting spawnMarker = add(new BooleanSetting("Spawn Marker", false)
            .describe("Mark the world spawn, while you’re in its dimension."));
    private final BooleanSetting teamMarkers = add(new BooleanSetting("Team Mates", true)
            .describe("Your team mates’ faces on the strip, on servers that share where they are."));
    private final BooleanSetting markerDistance = add(new BooleanSetting("Marker Distance", true)
            .describe("Show each marker’s distance next to it."));
    private final BooleanSetting pinOffScreen = add(new BooleanSetting("Pin Off-Screen", true)
            .describe("Keep markers outside the strip at its ends, pointing the way to turn."));

    @Override
    protected int extraPad() { return 2; }

    public CompassHud() {
        super("Direction HUD", "Compass strip with your heading.", CENTER, DEFAULT_Y);
        width = 180;
        height = STRIP + READOUT;
        // Off in a fresh install: the Coordinates widget already names the heading ("South (+Z)"), so the strip
        // repeated it at the top of the screen. Saved configs keep whatever they had; Survival/Building turn it on.
    }

    /** At its default height the strip sits just below vanilla's boss bars while there are any. */
    @Override
    public int resolveY(int screenH) {
        if (y == DEFAULT_Y) return clampY(DEFAULT_Y + HudDraw.bossBarBottom(), screenH);
        return super.resolveY(screenH);
    }

    /** Hidden while the tab player list is open, if the strip sits in the top third where the list is drawn. */
    @Override
    public boolean shouldShow() {
        if (!super.shouldShow()) return false;
        if (mc.gui != null && mc.gui.getTabList() instanceof net.evadeclient.mixin.PlayerListHudAccessor list
                && list.evade$isVisible() && !(mc.screen instanceof net.evadeclient.gui.HudEditorScreen)) {
            int sh = HudDraw.screenHeight();
            return sh <= 0 || resolveY(sh) >= sh / 3;
        }
        return true;
    }

    /**
     * Older builds had Zoom (pixels per degree), Show Degrees and Intercardinals. Map them onto Field Of View,
     * Readout and Points while those are still at their defaults (saving drops the old keys).
     */
    @Override
    public void onConfigLoaded(JsonObject settings) {
        if (settings.has("Zoom") && !settings.has(fov.getName()) && fov.isDefault()) {
            double zoom = number(settings, "Zoom");
            if (zoom > 0) fov.set(stripWidth.get() / (LEGACY_PX_PER_DEG * zoom));
        }
        if (isFalse(settings, "Show Degrees") && !settings.has(readout.getName()) && readout.isDefault()) readout.set("Off");
        if (isFalse(settings, "Intercardinals") && !settings.has(points.getName()) && points.isDefault()) points.set("4 Points");
    }

    private static double number(JsonObject o, String key) {
        try {
            JsonElement e = o.get(key);
            return e != null && e.isJsonPrimitive() ? e.getAsDouble() : Double.NaN;
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    private static boolean isFalse(JsonObject o, String key) {
        try {
            JsonElement e = o.get(key);
            return e != null && e.isJsonPrimitive() && !e.getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void render(GuiGraphics ctx, int left, int top, boolean preview) {
        Entity cam = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
        if (cam == null || mc.level == null) { empty = true; return; }
        float td = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        boolean camera = headingSource.is("Camera");
        var view = mc.gameRenderer.getMainCamera();
        float yaw = Mth.wrapDegrees(camera ? view.yRot() : cam.getViewYRot(td));
        Vec3 from = camera ? view.position() : cam.getPosition(td);

        boolean showReadout = !readout.is("Off");
        boolean above = showReadout && readoutPosition.is("Above");
        width = stripWidth.getInt();
        height = showReadout ? STRIP + READOUT : STRIP;
        int s = above ? top + READOUT : top; // top of the strip
        var tr = mc.font;
        if (background.get()) Theme.hudBox(ctx, left, top, width, height);

        float fovDeg = Math.max(1f, fov.getFloat());
        float half = fovDeg / 2f, pxPerDeg = width / fovDeg;
        int center = left + width / 2;
        int label = labelColor.get(), dim = Theme.lerpColor(label, 0xFF000000, 0.1f), faint = Theme.lerpColor(label, 0xFF000000, 0.5f);

        // Fewer labels when they'd run into each other on a narrow strip or a wide field of view.
        int n = points.is("16 Points") ? 16 : points.is("4 Points") ? 4 : 8;
        while (n > 4 && 360f / n * pxPerDeg < (n == 16 ? 24 : 16)) n /= 2;
        String[] labels = n == 16 ? LABELS_16 : n == 8 ? LABELS_8 : LABELS_4;
        float labelStep = 360f / n;
        // Room (px either side of a label's centre) that ticks and numbers keep clear of: half the widest label + 2.
        float labelClear = n == 16 ? 11 : n == 8 ? 8 : 6;
        boolean numbers = degreeNumbers.get() && 30 * pxPerDeg >= 12;

        java.util.List<Spot> team = teamMarkers.get() ? teamSpots(from, yaw, center, half, pxPerDeg, td) : java.util.List.of();
        ctx.enableScissor(left, s, left + width, s + STRIP);
        try {
            int step = switch (minorTicks.get()) {
                case "5°" -> 5;
                case "10°" -> 10;
                case "15°" -> 15;
                default -> 0;
            };
            while (step > 0 && step * pxPerDeg < 3) step = step * 2 > 45 ? 0 : step * 2;
            for (int deg = 0; step > 0 && deg < 360; deg += step) {
                if (labelGap(deg, labelStep, pxPerDeg) < labelClear || (numbers && deg % 30 == 0)) continue;
                float rel = Mth.wrapDegrees(deg - yaw);
                if (Math.abs(rel) > half) continue;
                int px = Math.round(center + rel * pxPerDeg);
                ctx.fill(px, s + 6, px + 1, s + 10, faded(faint, rel, half));
            }

            for (int i = 0; i < n; i++) {
                float rel = Mth.wrapDegrees(i * labelStep - yaw);
                if (Math.abs(rel) > half) continue;
                int px = Math.round(center + rel * pxPerDeg);
                String l = labels[i];
                int c = l.equals("N") ? northColor.get() : i % (n / 4) == 0 ? label : dim;
                Component t = styled(l);
                if (covered(team, px, tr.width(t) / 2)) continue; // half a letter beside a face reads as a glitch
                net.evadeclient.hud.HudDraw.shadowed(ctx, tr, t, px - tr.width(t) / 2, s + 4, faded(c, rel, half, 0.5f));
            }

            if (numbers) {
                var m = ctx.pose();
                for (int deg = 0; deg < 360; deg += 30) {
                    if (labelGap(deg, labelStep, pxPerDeg) < labelClear + 4) continue;
                    float rel = Mth.wrapDegrees(deg - yaw);
                    if (Math.abs(rel) > half) continue;
                    float px = center + rel * pxPerDeg;
                    Component t = styled(String.valueOf(Math.floorMod(deg + 180, 360)));
                    m.pushMatrix();
                    m.translate(px - tr.width(t) * 0.25f, s + 6);
                    m.scale(0.5f, 0.5f);
                    net.evadeclient.hud.HudDraw.shadowed(ctx, tr, t, 0, 0, faded(dim, rel, half));
                    m.popMatrix();
                }
            }

            drawMarkers(ctx, tr, from, yaw, left, s, center, half, pxPerDeg);
            drawTeam(ctx, team, s);
        } finally {
            ctx.disableScissor();
        }

        ctx.fill(center, s + 1, center + 1, s + 4, pointerColor.get());
        if (showReadout) {
            String text = readoutText(yaw, mc.player != null && mc.player.isReducedDebugInfo());
            Component t = styled(text);
            // Wholly outside the strip (never straddling its edge), 2 units off it, with 2 units free below it.
            net.evadeclient.hud.HudDraw.shadowed(ctx, tr, t, center - tr.width(t) / 2, above ? top + 1 : top + STRIP + 2, dim);
        }
    }

    /** Pixels from {@code deg} to the nearest of the {@code labelStep}-apart labels (0 on a label). */
    private static float labelGap(float deg, float labelStep, float pxPerDeg) {
        float k = deg / labelStep;
        return Math.abs(k - Math.round(k)) * labelStep * pxPerDeg;
    }

    /** {@code color} faded towards the ends of the strip (Edge Fade). */
    private int faded(int color, float rel, float half) { return faded(color, rel, half, 0.85f); }

    /** {@code color} faded towards the strip's ends by up to {@code depth}; labels fade less than ticks so SE/SW stay
     *  legible (CRITIQUE5: about 2.6:1 against the bar). */
    private int faded(int color, float rel, float half, float depth) {
        if (!edgeFade.get() || half <= 0) return color;
        float f = rel / half;
        return Theme.alpha(color, 1f - depth * f * f);
    }

    /** "247°", "247° SW" or "SW (-X)"; degrees give way to the point where the server hides coordinates. */
    private String readoutText(float yaw, boolean reduced) {
        int heading = Math.floorMod(Math.round(yaw + 180), 360);
        String point = LABELS_8[Math.floorMod(Math.round(yaw / 45f), 8)];
        return switch (readout.get()) {
            case "Degrees + Point" -> reduced ? point : heading + "° " + point;
            case "Point + Axis" -> point + " (" + axis(Direction.fromYRot(yaw)) + ")";
            default -> reduced ? point : heading + "°";
        };
    }

    private static String axis(Direction d) {
        return switch (d) {
            case NORTH -> "-Z";
            case SOUTH -> "+Z";
            case WEST -> "-X";
            default -> "+X";
        };
    }

    // ------------------------------------------------------------------ markers

    /**
     * Waypoints (from the Waypoints mod's per-tick list), your last death, the world spawn and your target, each
     * as a small triangle at the top of the strip. Never entities.
     */
    private void drawMarkers(GuiGraphics ctx, Font tr, Vec3 from, float yaw, int left, int s, int center,
                             float half, float pxPerDeg) {
        boolean wpOn = waypointMarkers.get(), deathOn = deathMarker.get();
        Waypoints wp = EvadeClient.modules == null ? null : EvadeClient.modules.get(Waypoints.class);
        boolean fromWaypoints = wp != null && wp.isEnabled() && wp.compassMarkers();
        Waypoints.Shown target = null;
        pinned[0] = pinned[1] = null;
        if (fromWaypoints) {
            for (Waypoints.Shown sh : wp.visible()) {
                if (sh.target()) { target = sh; continue; } // drawn last, on top
                if (Waypoints.isDeath(sh.point()) ? !deathOn : !wpOn) continue;
                int c = sh.converted() ? Theme.alpha(sh.color(), 0.6f) : sh.color();
                marker(ctx, tr, from, sh.x() + 0.5, sh.z() + 0.5, sh.distance(), yaw, left, s, center, half, pxPerDeg, c, null);
            }
        }
        // Where Waypoints keeps no death points, the death the server told the client about (as a recovery compass).
        if (deathOn && mc.player != null && (!fromWaypoints || !wp.recordsDeaths())) {
            GlobalPos death = mc.player.getLastDeathLocation().orElse(null);
            if (death != null && death.dimension() == mc.level.dimension())
                marker(ctx, tr, from, death.pos().getX() + 0.5, death.pos().getZ() + 0.5, -1, yaw, left, s, center,
                        half, pxPerDeg, Waypoints.deathColor(), "Death");
        }
        if (spawnMarker.get()) {
            GlobalPos spawn = mc.level.getRespawnData().globalPos();
            if (spawn.dimension() == mc.level.dimension())
                marker(ctx, tr, from, spawn.pos().getX() + 0.5, spawn.pos().getZ() + 0.5, -1, yaw, left, s, center,
                        half, pxPerDeg, SPAWN_COLOR, "Spawn");
        }
        if (target != null) {
            int c = target.converted() ? Theme.alpha(target.color(), 0.6f) : target.color();
            marker(ctx, tr, from, target.x() + 0.5, target.z() + 0.5, target.distance(), yaw, left, s, center, half,
                    pxPerDeg, c, target.point().name());
        }
        // One pinned arrow per end: several points past the same end drew their labels over each other ("3Q9m",
        // CRITIQUE7). The named one (target, death, spawn) wins, else the nearest.
        for (Pin p : pinned) if (p != null) pinLabel(ctx, tr, p, left, s);
    }

    /** A team mate's face on the strip: where its middle goes, and how far away they are (squared). */
    private record Spot(ApiTeamStatus.Mate mate, double dist, int px) {}

    /** Team mates as a server shares them, nearest last (on top); the ones past the strip's ends stay off it. */
    private java.util.List<Spot> teamSpots(Vec3 from, float yaw, int center, float half, float pxPerDeg, float td) {
        java.util.List<ApiTeamStatus.Mate> mates = ApiTeamStatus.mates();
        if (mates.isEmpty()) return java.util.List.of();
        java.util.List<Spot> spots = new java.util.ArrayList<>();
        int reach = width / 2 - 7; // a whole face, inside the strip's rounded ends
        for (ApiTeamStatus.Mate m : mates) {
            Vec3 at = m.health() == 0 ? null : ApiTeamStatus.position(m, td);
            if (at == null) continue;
            double dx = at.x - from.x, dz = at.z - from.z, d = dx * dx + dz * dz;
            float rel = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - yaw);
            if (d >= 1 && Math.abs(rel) <= half)
                spots.add(new Spot(m, d, Mth.clamp(Math.round(center + rel * pxPerDeg), center - reach, center + reach)));
        }
        spots.sort((a, b) -> Double.compare(b.dist(), a.dist()));
        return spots;
    }

    private static boolean covered(java.util.List<Spot> team, int px, int halfWidth) {
        for (Spot spot : team) if (Math.abs(spot.px() - px) < halfWidth + 6) return true;
        return false;
    }

    private static void drawTeam(GuiGraphics ctx, java.util.List<Spot> team, int s) {
        for (Spot spot : team) {
            int px = spot.px();
            boolean danger = spot.mate().part() <= 0.25f && spot.mate().health() > 0;
            Theme.round(ctx, px - 5, s + 2, px + 5, s + 12, danger ? Tokens.DANGER : ApiTeamStatus.color(), 2);
            TeamHud.face(ctx, spot.mate(), px - 4, s + 3, 8, false);
        }
    }

    /** How many team mates' faces the strip would show now (for the tests). */
    public int teamOnStrip() {
        if (mc.player == null || !teamMarkers.get()) return 0;
        float fovDeg = Math.max(1f, fov.getFloat());
        return teamSpots(mc.player.position(), Mth.wrapDegrees(mc.player.getYRot()), 0, fovDeg / 2f, width / fovDeg, 1f).size();
    }

    /** A point past one end of the strip, waiting to be drawn: only the best one per end is. */
    private record Pin(int side, int color, String name, double dist) {}
    private final Pin[] pinned = new Pin[2];

    private void pinLabel(GuiGraphics ctx, Font tr, Pin p, int left, int s) {
        int side = p.side(), color = p.color();
        int px = side > 0 ? left + width - 6 : left + 6; // inside the strip's padding, clear of the rounded corner
        // Tip pointing out of the strip, towards the way to turn.
        ctx.fill(px - side, s + 1, px - side + 1, s + 6, color);
        ctx.fill(px, s + 2, px + 1, s + 5, color);
        ctx.fill(px + side, s + 3, px + side + 1, s + 4, color);
        label(ctx, tr, p.name(), p.dist(), color, side, px, left, s);
    }

    /**
     * One marker: a down-pointing triangle where the point's bearing is on the strip, or (Pin Off-Screen) a side
     * arrow at the end of the strip it is past. Beside it, on the side away from the pointer, its name (target,
     * death, spawn) and distance at half size. {@code dist} below 0 means "work it out from {@code from}".
     */
    private void marker(GuiGraphics ctx, Font tr, Vec3 from, double x, double z, double dist, float yaw,
                        int left, int s, int center, float half, float pxPerDeg, int color, String name) {
        double dx = x - from.x, dz = z - from.z;
        if (dx * dx + dz * dz < 0.25) return; // standing on it: no bearing to show
        float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float rel = Mth.wrapDegrees(bearing - yaw);
        int px, side = 0;
        if (Math.abs(rel) <= half) {
            px = Math.round(center + rel * pxPerDeg);
            ctx.fill(px - 2, s + 1, px + 3, s + 2, color);
            ctx.fill(px - 1, s + 2, px + 2, s + 3, color);
            ctx.fill(px, s + 3, px + 1, s + 4, color);
        } else {
            if (!pinOffScreen.get()) return;
            side = rel > 0 ? 1 : -1;
            if (dist < 0) dist = Math.sqrt(dx * dx + dz * dz);
            int i = side > 0 ? 1 : 0;
            Pin was = pinned[i];
            boolean better = was == null || (name != null && was.name() == null)
                    || ((name != null) == (was.name() != null) && dist < was.dist());
            if (better) pinned[i] = new Pin(side, color, name, dist);
            return;
        }
        if (dist < 0) dist = Math.sqrt(dx * dx + dz * dz);
        label(ctx, tr, name, dist, color, side, px, left, s);
    }

    private void label(GuiGraphics ctx, Font tr, String name, double dist, int color, int side, int px, int left, int s) {
        int center = left + width / 2;
        boolean showDist = markerDistance.get();
        if (name == null && !showDist) return;
        String d = showDist ? distance(dist) : null;
        String text = name == null ? d : d == null ? name : name + " " + d;
        // The marker label in the smooth UI font's smallest role, rasterised for this scale (CRITIQUE5: the scaled
        // pixel font with its offset shadow read as a doubled red ghost over the ticks), kept inside the strip.
        var role = net.evadeclient.util.UiFont.Role.TINY;
        float w = net.evadeclient.util.UiFont.width(ctx, tr, text, role, true);
        boolean right = side != 0 ? side < 0 : px >= center;
        float tx = right ? px + 4 : px - 3 - w;
        tx = Math.max(left + 4, Math.min(tx, left + width - 4 - w));
        net.evadeclient.util.UiFont.draw(ctx, tr, text, Math.round(tx), s + 1, color | 0xFF000000, role, true);
    }

    /** "85m", "1.2km". */
    private static String distance(double blocks) {
        long m = Math.round(blocks);
        if (m < 1000) return m + "m";
        return String.format(java.util.Locale.ROOT, "%.1fkm", m / 1000.0);
    }
}
