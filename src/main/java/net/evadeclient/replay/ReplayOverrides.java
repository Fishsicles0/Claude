package net.evadeclient.replay;

import net.evadeclient.util.Swing;
import net.evadeclient.util.WorldTime;

import net.evadeclient.util.GameUi;
import net.evadeclient.EvadeClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Everything a replay changes about how the world looks, read by the render hooks: the camera path (position,
 * rotation, roll, field of view), who the camera looks at, and the scene overrides (time, weather, fog, name
 * tags, HUD, hidden players and mobs, green screen).
 */
public final class ReplayOverrides {
    private static final Minecraft mc = Minecraft.getInstance();
    private ReplayOverrides() {}

    /** Set while a camera path is driving the camera this frame. */
    private static volatile float roll, fov;
    private static volatile boolean pathActive;
    private static Boolean hudBefore;
    private static Boolean noFogBefore;

    private static ReplayProject project() {
        ReplayPlayer p = ReplayPlayer.current();
        return p == null ? null : p.project;
    }

    public static boolean active() { return ReplayPlayer.active() && mc.level != null; }

    // ------------------------------------------------------------------ per frame

    /** Every frame, before the world is drawn: move the camera along the path, then apply look-at. */
    public static void onFrame(DeltaTracker counter) {
        pathActive = false;
        roll = 0;
        fov = 0;
        ReplayPlayer p = ReplayPlayer.current();
        if (p == null || mc.player == null || mc.level == null || p.seeking()) return;
        boolean sphere = ReplayRender.sphereView();
        if (!sphere && sphereStarted) {
            // a 360° render ended: the free camera goes back to where it stood, facing the way it was heading
            if (sphereEye != null) {
                setCamera(sphereEye.x, sphereEye.y, sphereEye.z);
                mc.player.setYRot(sphereYaw);
                mc.player.setXRot(0);
                mc.player.yRotO = sphereYaw;
                mc.player.xRotO = 0;
            }
            sphereEye = null;
            sphereStarted = false;
        }
        // Player POV: the camera is that player, so it goes where they went and looks where they looked
        // (a 360° render turns the free camera instead, from where that player's eyes are)
        if (!sphere && applyPov(p) != null) { flyPos = null; return; }
        if (sphere && mc.getCameraEntity() != mc.player) { mc.setCameraEntity(mc.player); if (handsMirrored) clearHands(); }
        ReplayProject pr = p.project;
        float delta = counter.getGameTimeDeltaPartialTick(true);
        double t = p.tick() - 1 + delta;
        boolean usePath = pr.hasPath() && (ReplayRender.rendering() || (pr.previewPath && p.playing()));
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
        // the free camera flies at normal speed whatever the replay's speed (the game's own movement slows with it)
        if (!usePath && !ReplayRender.rendering() && Math.abs(p.speed() - 1) > 1e-3) flyCamera();
        else flyPos = null;
        if (usePath) {
            ReplayProject.CamKey k = pr.sample(t);
            setCamera(k.x, k.y, k.z);
            yaw = k.yaw;
            pitch = k.pitch;
            roll = k.roll;
            fov = k.fov;
            pathActive = true;
        }
        // track entity: the camera rides along at the offset it had when following started (a path still wins)
        Entity tracked = usePath ? null : byUuid(pr.follow);
        if (tracked != null) {
            Vec3 at = tracked.getPosition(delta);
            setCamera(at.x + pr.followX, at.y + pr.followY, at.z + pr.followZ);
            flyPos = null;
        }
        Entity target = lookTarget(pr);
        if (target != null) {
            Vec3 eye = target.getPosition(delta).add(0, target.getEyeHeight() * 0.85, 0);
            Vec3 cam = mc.player.getPosition(delta).add(0, mc.player.getEyeHeight(), 0);
            Vec3 d = eye.subtract(cam);
            yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
            pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        }
        if (sphere) {
            sphereView(p, delta, usePath || tracked != null, usePath || target != null, yaw);
            return;
        }
        if (usePath || target != null) {
            mc.player.setYRot(yaw);
            mc.player.setXRot(Mth.clamp(pitch, -90, 90));
            mc.player.yRotO = yaw;
            mc.player.xRotO = mc.player.getXRot();
            mc.player.setYHeadRot(yaw);
        }
    }

    // ------------------------------------------------------------------ 360° renders

    /** Where the 360° camera is and which way it heads, kept for all the views of one video frame. */
    private static Vec3 sphereEye;
    private static float sphereYaw;
    /** Distance between the eyes for VR 3D, in blocks (a block is a metre): 64 mm. */
    private static final double IPD = 0.064;

    /**
     * 360° renders: each game frame is one face of a cube around the camera (90° field of view, level with the
     * horizon, turned from the camera's heading), and for VR 3D each eye's cube is drawn from a little to that side.
     */
    private static boolean sphereStarted;

    private static void sphereView(ReplayPlayer p, float delta, boolean placed, boolean aimed, float yaw) {
        if (ReplayRender.firstView() || sphereEye == null) {
            // the first view of a video frame: where the camera is this frame (on the path, following someone, or
            // through a player's eyes); a camera left standing keeps its spot, not the last view's eye offset
            Entity pov = povTarget(p);
            if (pov != null) {
                sphereEye = pov.getEyePosition(delta);
                sphereYaw = pov.getViewYRot(delta);
            } else {
                if (placed || sphereEye == null) sphereEye = mc.player.getEyePosition(delta);
                if (aimed || !sphereStarted) sphereYaw = yaw;
            }
            sphereStarted = true;
        }
        int face = ReplayRender.sphereFace(), eye = ReplayRender.sphereEye();
        float y = sphereYaw + Sphere.FACE_YAW[face], pitch = Sphere.FACE_PITCH[face];
        Vec3 at = sphereEye;
        if (eye != 0) {
            // each eye sits to the side of the way this face looks (up and down: of the heading)
            double side = Math.toRadians(face >= 4 ? sphereYaw : y);
            double s = eye * IPD / 2;
            at = at.add(-Math.cos(side) * s, 0, -Math.sin(side) * s);
        }
        setCamera(at.x, at.y, at.z);
        mc.player.setYRot(y);
        mc.player.setXRot(pitch);
        mc.player.yRotO = y;
        mc.player.xRotO = pitch;
        mc.player.setYHeadRot(y);
        mc.player.yHeadRotO = y;
    }

    // ------------------------------------------------------------------ player POV

    /** The player the camera sees through, if POV is on and they're in the world right now. */
    public static net.minecraft.world.entity.player.Player povTarget(ReplayPlayer p) {
        String id = p == null ? null : p.project.pov;
        if (id == null || id.isBlank() || mc.level == null) return null;
        for (var e : mc.level.players()) if (e != mc.player && e.getStringUUID().equals(id)) return e;
        return null;
    }

    /**
     * Makes the game's camera entity the POV player (or the free camera again), and returns the POV player. Re-run
     * every frame and tick: seeking back rebuilds the world, so the player is found again by UUID.
     */
    static Entity applyPov(ReplayPlayer p) {
        if (mc.player == null) return null;
        Entity target = p == null || p.seeking() ? null : povTarget(p);
        Entity want = target != null ? target : mc.player;
        if (mc.getCameraEntity() != want) mc.setCameraEntity(want);
        if (target instanceof net.minecraft.world.entity.player.Player t) mirrorHands(t);
        else if (handsMirrored) clearHands();
        return target;
    }

    private static boolean handsMirrored;

    /**
     * The first-person hand is drawn from the game's own player (the replay camera), so in POV it takes on the watched
     * player's held items, swing and where they look; their skin comes from ReplayPovSkinMixin.
     */
    private static void mirrorHands(net.minecraft.world.entity.player.Player t) {
        var me = mc.player;
        for (var slot : new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.entity.EquipmentSlot.OFFHAND}) {
            var want = t.getItemBySlot(slot);
            if (!net.minecraft.world.item.ItemStack.matches(me.getItemBySlot(slot), want)) me.setItemSlot(slot, want.copy());
        }
        Swing.copy(t, me);
        me.setYRot(t.getYRot());
        me.setXRot(t.getXRot());
        me.yRotO = t.yRotO;
        me.xRotO = t.xRotO;
        me.yBob = me.yBobO = t.getYRot();
        me.xBob = me.xBobO = t.getXRot();
        // the hand is lit by the light where the player stands
        me.setPos(t.getX(), t.getY(), t.getZ());
        handsMirrored = true;
    }

    private static void clearHands() {
        if (mc.player != null) {
            mc.player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
            mc.player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.item.ItemStack.EMPTY);
        }
        handsMirrored = false;
    }

    /** The player watched through in first person (hands drawn), or null. */
    public static net.minecraft.client.player.AbstractClientPlayer povPlayer() {
        if (!active() || !mc.options.getCameraType().isFirstPerson()) return null;
        return povTarget(ReplayPlayer.current()) instanceof net.minecraft.client.player.AbstractClientPlayer a ? a : null;
    }

    /** The players you can watch through: whoever recorded first, then everyone else by name. */
    static java.util.List<net.minecraft.world.entity.player.Player> povCandidates(ReplayPlayer p) {
        java.util.List<net.minecraft.world.entity.player.Player> list = new java.util.ArrayList<>();
        if (mc.level == null) return list;
        for (var e : mc.level.players()) if (e != mc.player) list.add(e);
        Entity self = p.self();
        list.sort(java.util.Comparator.<net.minecraft.world.entity.player.Player>comparingInt(e -> e == self ? 0 : 1)
                .thenComparing(e -> e.getName().getString(), String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    /** Next view: the recorded player's eyes, then each other player's, then back to the free camera. Returns its name. */
    public static String cyclePov(ReplayPlayer p) {
        var list = povCandidates(p);
        int at = -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i).getStringUUID().equals(p.project.pov)) at = i;
        if (at + 1 < list.size()) {
            var next = list.get(at + 1);
            // the camera starts where they are, so leaving POV later carries on from their view
            p.project.pov = next.getStringUUID();
            mc.player.snapTo(next.getX(), next.getY(), next.getZ(), next.getYRot(), next.getXRot());
        } else {
            p.project.pov = "";
        }
        applyPov(p);
        return povName(p);
    }

    /** "Steve's eyes", or "Free camera". */
    public static String povName(ReplayPlayer p) {
        if (p == null || p.project.pov == null || p.project.pov.isBlank()) return "Free camera";
        var t = povTarget(p);
        return (t != null ? t.getName().getString() : "Player") + "'s eyes";
    }

    // ------------------------------------------------------------------ free camera

    private static Vec3 flyPos, flyVel = Vec3.ZERO;
    private static long flyLast;

    /** Spectator-style flying, moved by real time each frame instead of by (slowed or sped-up) game ticks. */
    private static void flyCamera() {
        long now = System.nanoTime();
        if (flyPos == null) {
            flyPos = mc.player.getEyePosition();
            flyVel = Vec3.ZERO;
            flyLast = now;
        }
        double dt = Math.min(0.1, (now - flyLast) / 1e9);
        flyLast = now;
        var o = mc.options;
        boolean keys = mc.screen == null;
        double f = keys ? (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0) : 0;
        double s = keys ? (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0) : 0;
        double u = keys ? (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0) : 0;
        double yaw = Math.toRadians(mc.player.getYRot()), sin = Math.sin(yaw), cos = Math.cos(yaw);
        double dx = s * cos - f * sin, dz = f * cos + s * sin;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len > 1) { dx /= len; dz /= len; }
        // the game's spectator speed: ~11 blocks/s at the default fly speed (scroll changes it), double when sprinting
        // sprinting as the game sees it, so it flies as fast as it does at normal speed. Not the sprint input: Toggle
        // Sprint holds that down whether or not the game lets the camera sprint, which doubled the speed
        boolean sprint = keys && (o.keySprint.isDown() || mc.player.isSprinting());
        double speed = mc.player.getAbilities().getFlyingSpeed() / 0.05 * 10.9 * (sprint ? 2 : 1);
        Vec3 target = new Vec3(dx * speed, u * speed * 0.7, dz * speed);
        flyVel = flyVel.lerp(target, 1 - Math.exp(-dt * 10));
        flyPos = flyPos.add(flyVel.scale(dt));
        setCamera(flyPos.x, flyPos.y, flyPos.z);
    }

    /** Puts the camera exactly at a point this frame (no interpolation from last tick). */
    private static void setCamera(double x, double y, double z) {
        double eye = mc.player.getEyeHeight();
        mc.player.setPos(x, y - eye, z);
        mc.player.xo = x; mc.player.yo = y - eye; mc.player.zo = z;
        mc.player.xOld = x; mc.player.yOld = y - eye; mc.player.zOld = z;
        mc.player.setDeltaMovement(Vec3.ZERO);
    }

    private static Entity byUuid(String id) {
        if (id == null || id.isBlank() || mc.level == null) return null;
        for (Entity e : mc.level.entitiesForRendering()) if (e != mc.player && e.getStringUUID().equals(id)) return e;
        return null;
    }

    /** Starts following {@code e} from where the camera is now (or stops, for null). */
    public static void follow(ReplayProject pr, Entity e) {
        if (e == null || mc.player == null) { pr.follow = ""; return; }
        Vec3 eye = mc.player.getEyePosition(), at = e.position();
        pr.follow = e.getStringUUID();
        pr.followX = eye.x - at.x;
        pr.followY = eye.y - at.y;
        pr.followZ = eye.z - at.z;
    }

    private static Entity lookTarget(ReplayProject pr) {
        if (pr.lookAt == null || pr.lookAt.isBlank() || mc.level == null) return null;
        for (Entity e : mc.level.entitiesForRendering()) if (e.getStringUUID().equals(pr.lookAt)) return e;
        return null;
    }

    /** Roll in radians for the camera (0 without a path; a 360° video is always level). */
    public static float roll() { return pathActive && !ReplayRender.sphereView() ? (float) Math.toRadians(roll) : 0; }

    /** Field of view from the path, or 0 to leave it alone (a 360° render's cube faces are exactly 90°). */
    public static float fov() { return ReplayRender.sphereView() ? 90 : pathActive ? fov : 0; }

    /** Ambient lighting: the replay being watched or rendered is drawn fully lit. */
    public static boolean ambientLight() { ReplayProject pr = active() ? project() : null; return pr != null && pr.scene.ambientLight; }

    // ------------------------------------------------------------------ per tick

    /** After each replay tick: time of day, weather, fog, HUD. */
    public static void onTick() {
        ReplayProject pr = project();
        if (pr == null || mc.level == null) return;
        ReplayProject.Scene s = pr.scene;
        ReplayPlayer rp = ReplayPlayer.current();
        double keyed = rp == null ? -1 : s.timeAt(rp.tick());
        if (keyed >= 0) WorldTime.setDayTime(mc.level, (long) keyed);
        else if (s.timeOfDay >= 0) WorldTime.setDayTime(mc.level, s.timeOfDay);
        if (s.clearWeather) { mc.level.setRainLevel(0); mc.level.setThunderLevel(0); }
        // the HUD stays while watching (the playback bar lives there); renders leave it out unless asked
        if (ReplayRender.rendering()) {
            if (hudBefore == null) hudBefore = GameUi.hudHidden();
            // a 360° video has no HUD: it would be drawn on every side of the sphere
            GameUi.setHudHidden(s.hideHud || ReplayRender.sphereView());
        } else if (hudBefore != null) {
            GameUi.setHudHidden(hudBefore);
            hudBefore = null;
        }
        var noFog = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.visuals.NoFog.class);
        if (noFog != null) {
            if (noFogBefore == null) noFogBefore = noFog.isEnabled();
            boolean want = s.noFog || noFogBefore;
            if (noFog.isEnabled() != want) noFog.setEnabled(want);
        }
    }

    /** Whether a replay's scene has {@code m} switched on for the moment: the player has it off, so it's saved as off. */
    public static boolean borrowed(net.evadeclient.module.Module m) {
        return noFogBefore != null && !noFogBefore && m instanceof net.evadeclient.module.visuals.NoFog;
    }

    /** Leaving the replay: put the player's own settings back. */
    public static void reset() {
        if (mc.player != null && mc.getCameraEntity() != mc.player) mc.setCameraEntity(mc.player);
        if (hudBefore != null) { GameUi.setHudHidden(hudBefore); hudBefore = null; }
        var noFog = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.visuals.NoFog.class);
        if (noFog != null && noFogBefore != null && noFog.isEnabled() != noFogBefore) noFog.setEnabled(noFogBefore);
        noFogBefore = null;
        pathActive = false;
    }

    // ------------------------------------------------------------------ read by render hooks

    /** Whether the HUD mod {@code name} is hidden in the replay being watched or rendered. */
    public static boolean hudHidden(String name) {
        ReplayProject pr = active() ? project() : null;
        return pr != null && pr.scene.hiddenHud != null && pr.scene.hiddenHud.contains(name);
    }

    public static boolean hideNametags() { ReplayProject pr = active() ? project() : null; return pr != null && pr.scene.hideNametags; }
    public static boolean greenScreen() { ReplayProject pr = active() ? project() : null; return pr != null && pr.scene.greenScreen; }

    public static boolean hidden(Entity e) {
        if (!active()) return false;
        ReplayPlayer p = ReplayPlayer.current();
        if (p == null) return false;
        if (p.project.scene.hideSelf && e == p.self()) return true;
        return !p.project.scene.hidden.isEmpty() && p.project.scene.hidden.contains(e.getStringUUID());
    }
}
