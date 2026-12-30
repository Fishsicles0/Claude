package net.evadeclient.older;

import net.evadeclient.replay.ReplayPlayer;

/** How fast the world runs: always 20 ticks a second in this version, except in a replay, which can slow down, speed up or stop. */
public final class TickRate {
    public static final TickRate REPLAY = new TickRate();
    private float rate = 20;
    private boolean frozen;

    private TickRate() {}

    public void setTickRate(float rate) { this.rate = Math.max(1, rate); }

    public void setFrozen(boolean frozen) { this.frozen = frozen; }

    public static float msPerTick(float vanilla) { return ReplayPlayer.active() ? 1000f / REPLAY.rate : vanilla; }

    public static boolean isFrozen() { return ReplayPlayer.active() && REPLAY.frozen; }
}
