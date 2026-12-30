package net.evadeclient.cosmetics;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * The Wardrobe stage's camera, light and pose: what turns the preview into a small photo studio. The screen owns one,
 * calls {@link #step} once a frame, and passes it to {@link WardrobePreview#draw}. Everything glides: picking an angle,
 * a pose or a zoom sets a target and springs carry the view there, and a drag in between simply takes over.
 */
public final class StudioView {
    /** The light the figure stands in. {@code tint} multiplies everything but emissive art, so glow reads as it will in game. */
    public enum Light {
        DAY("Day", 0xFFFFFF, 0x8FB7E8, 0x1B2433), NIGHT("Night", 0x5A6A9C, 0x26345E, 0x07090F),
        NETHER("Nether", 0xE08A66, 0x6E1F14, 0x140605), END("End", 0xB9A6D6, 0x3A2A57, 0x0B0812);

        public final String label;
        final int tint;
        /** The stage behind the figure, top and bottom (RGB). */
        public final int skyTop, skyBottom;

        Light(String label, int tint, int skyTop, int skyBottom) { this.label = label; this.tint = tint; this.skyTop = skyTop; this.skyBottom = skyBottom; }
    }

    /** What the figure is doing, with the movement its cape, wings and tassels would feel. */
    public enum Pose {
        IDLE("Idle", 0f, 0f, 0f, 1f, 1f), SPRINT("Sprint", 1f, 58f, 4f, 1.8f, 1.3f), SNEAK("Sneak", 0f, 0f, 0f, 1f, 1f), FLY("Jump", 0.35f, 40f, 16f, 2.4f, 1.3f);

        public final String label;
        final float speed, swing, lift, beat, size;

        Pose(String label, float speed, float swing, float lift, float beat, float size) {
            this.label = label; this.speed = speed; this.swing = swing; this.lift = lift; this.beat = beat; this.size = size;
        }
    }

    /** One-tap camera angles: yaw in degrees, zoom, and the height (blocks) brought to the middle. */
    public enum Angle {
        FRONT("Front", 0f, 1f, 0f), SIDE("Side", 90f, 1f, 0f), BACK("Back", 180f, 1f, 0f), CAPE("Cape", 180f, 1.55f, 0.42f), HEAD("Head", 25f, 2.1f, 1.12f);

        public final String label;
        final float yaw, zoom, lift;

        Angle(String label, float yaw, float zoom, float lift) { this.label = label; this.yaw = yaw; this.zoom = zoom; this.lift = lift; }
    }

    public static final float MIN_ZOOM = 0.8f, MAX_ZOOM = 2.6f;

    private Light light = Light.DAY;
    private Pose pose = Pose.IDLE;
    private Angle angle = Angle.FRONT;
    private float sway;
    private float yaw, yawV, yawTo, zoom = 1f, zoomV, zoomTo = 1f, lift, liftV, liftTo;
    private float r = 1f, g = 1f, b = 1f;                       // the light, easing between presets
    private float speed, swing, up, beat = 1f, size = 1f, fold, wingClock, walk;

    public Light light() { return light; }
    public Pose pose() { return pose; }
    public float yaw() { return yaw; }
    /** The angle last picked, until a drag or the wheel moves the view away from it (then null). */
    public Angle angle() { return angle; }
    /** A small idle sway added on top of the angle, in degrees; it never moves the angle itself. */
    public void sway(float degrees) { sway = degrees; }
    float yawNow() { return yaw + sway; }
    public float zoom() { return zoom; }

    public void light(Light l) { light = l; }
    public void pose(Pose p) { pose = p; }

    /** Glides to an angle, the short way round from wherever a drag left the figure. */
    public void look(Angle a) {
        angle = a;
        yawTo = yaw + wrap(a.yaw - yaw);
        zoomTo = a.zoom;
        liftTo = a.lift;
    }

    /** A drag turns the figure at once and cancels any glide. */
    public void turn(float degrees) { yaw += degrees; yawTo = yaw; yawV = 0; angle = null; }

    /** One notch of the wheel: 12% nearer or further, about the figure's middle. */
    public void wheel(double notches) {
        angle = null;
        zoomTo = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoomTo * (float) Math.pow(1.12, notches)));
        if (zoomTo <= 1f) liftTo = 0f;
    }

    /** Once a frame, with the seconds since the last. {@code still}: reduced motion, so everything lands at once. */
    public void step(float dt, boolean still) {
        dt = Math.min(0.1f, Math.max(0f, dt));
        if (still) { yaw = yawTo; zoom = zoomTo; lift = liftTo; yawV = zoomV = liftV = 0; }
        for (float left = still ? 0 : dt; left > 1e-5f; ) {
            float h = Math.min(left, 1 / 120f), k = 170f, c = 24f;      // a touch under critical: settles in about 0.35 s
            left -= h;
            yawV += (k * (yawTo - yaw) - c * yawV) * h; yaw += yawV * h;
            zoomV += (k * (zoomTo - zoom) - c * zoomV) * h; zoom += zoomV * h;
            liftV += (k * (liftTo - lift) - c * liftV) * h; lift += liftV * h;
        }
        float e = still ? 1f : 1f - (float) Math.exp(-dt * 7f);
        r += ((light.tint >> 16 & 255) / 255f - r) * e;
        g += ((light.tint >> 8 & 255) / 255f - g) * e;
        b += ((light.tint & 255) / 255f - b) * e;
        speed += (pose.speed - speed) * e;
        swing += (pose.swing - swing) * e;
        up += (pose.lift - up) * e;
        beat += (pose.beat - beat) * e;
        size += (pose.size - size) * e;
        fold += ((pose == Pose.SNEAK ? 1f : 0f) - fold) * e;
        wingClock = (wingClock + dt * beat) % 10_000f;
        walk += dt * 20f * speed * 0.9f;
    }

    /** Puts this view's light and movement on the preview's render state. */
    void apply(AvatarRenderState s, RenderData d) {
        d.light = Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255);
        d.motion = true;
        d.speed = speed;
        d.capeSwing = swing;
        d.capeLift = up;
        d.wingClock = wingClock;
        d.wingAmp = size;
        d.fold = fold;
        d.danglePitch = speed * 22f;
        s.walkAnimationPos = walk;
        s.walkAnimationSpeed = Math.min(1f, speed);
        s.isCrouching = s.isDiscrete = pose == Pose.SNEAK;
    }

    float liftNow() { return lift; }

    private static float wrap(float d) { d %= 360f; return d >= 180f ? d - 360f : d < -180f ? d + 360f : d; }
}
