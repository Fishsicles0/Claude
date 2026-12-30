package net.evadeclient.cosmetics;

/**
 * How much of another player's cosmetics is drawn, from how far away they are and how crowded it is. Your own are always
 * {@link #FULL}. A crowd pulls the distances in, so the number of players at full detail stays about the same in a
 * packed lobby as in a small fight; beyond them a player keeps the pieces that make their silhouette and stops animating.
 */
public enum CosmeticLod {
    /** Everything: springs, wing beats, glow, pets and auras. */
    FULL,
    /** Everything drawn; springs step 20 times a second and animated textures 12 times, instead of every frame. */
    LITE,
    /** Pose and texture held still, no glow pass, no pet or aura: cape, wings, hat, mask, back item and outfit only. */
    FROZEN;

    /** Where LITE and FROZEN begin, in blocks, with few people about. */
    static final float LITE_AT = 24f, FROZEN_AT = 32f;
    /** LITE players move an animated texture at most this often (12 times a second). */
    static final long LITE_TEXTURE_NANOS = 83_000_000L;
    /**
     * Texture frames written per rendered frame before other players' animations slow down, and the longest they rest.
     * Your own items never wait. This is what bounds the cost of a crowd: every different animated item in view would
     * otherwise be rewritten about 30 times a second.
     */
    static final int TEXTURE_BUDGET = 3;
    private static final long REST_MAX = 250_000_000L, REST_STEP = 8_000_000L;
    private static long rest, writtenAt;

    /** How long a texture rests between changes for a player at this level: 0 for you. */
    long textureRest(boolean self) {
        if (self || offForTest) return 0;
        return this == LITE ? Math.max(LITE_TEXTURE_NANOS, rest) : rest;
    }

    /** After each rendered frame: over budget, everyone rests longer; under it, detail comes back. */
    static void frameEnd() {
        long written = CosmeticsPerf.textureUploads - writtenAt;
        writtenAt += written;
        if (written > TEXTURE_BUDGET) rest = Math.min(REST_MAX, rest + REST_STEP * Math.min(4, written - TEXTURE_BUDGET));
        else rest = Math.max(0, rest - REST_STEP / 2);
    }

    /** Wearers in view before the distances shrink, and the closest they shrink to. */
    static final int CROWD = 24;
    static final float CLOSEST = 8f;
    /** A player has to come this much closer (blocks) to get detail back, so nobody flickers on the line. */
    static final float HOLD = 1.5f;

    /** Distances are multiplied by this: players stand on a plane, so their number grows with distance squared. */
    static float crowdScale(int wearers) {
        return wearers <= CROWD ? 1f : (float) Math.sqrt(CROWD / (double) wearers);
    }

    /** Tests: everyone at full detail, to measure what the levels save. */
    public static boolean offForTest;

    public static CosmeticLod of(CosmeticLod before, double distance, int wearers) {
        if (offForTest) return FULL;
        float k = crowdScale(wearers);
        float lite = Math.max(CLOSEST, LITE_AT * k), frozen = Math.max(CLOSEST + 4f, FROZEN_AT * k);
        if (distance > frozen - (before == FROZEN ? HOLD : 0)) return FROZEN;
        if (distance > lite - (before != FULL ? HOLD : 0)) return LITE;
        return FULL;
    }

    /** Whether the springs move this frame: every frame, 20 times a second, or not at all (once, to settle a new player). */
    boolean steps(RenderData d) {
        if (this == FULL || d.lastNanos == 0) return true;
        return this == LITE && net.minecraft.util.Util.getNanos() - d.lastNanos >= 50_000_000L;
    }

    /** Slots a FROZEN player still shows. */
    boolean draws(Slot s) {
        return this != FROZEN || s != Slot.PET && s != Slot.AURA;
    }
}
