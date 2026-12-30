package net.evadeclient.older;

/** Motion Blur's last frame: see {@link PostFx}. */
public final class BlurTargets {
    private BlurTargets() {}

    /** Frees the kept frame (Motion Blur was switched off). */
    public static void release() { PostFx.release(); }
}
