package net.evadeclient.util;

import net.minecraft.client.Minecraft;

/** 26.4 no longer hands screens and widgets the frame's length in ticks: this is the value they used to get. */
public final class Frame {
    private Frame() {}

    public static float delta() { return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaTicks(); }
}
