package net.evadeclient.older;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.evadeclient.gui.title.OwnPanorama;

/** My Panorama: the picture being taken stands in for the window's, for mods (Iris) that put drawing back on the window. */
public final class PanoramaTarget {
    private PanoramaTarget() {}

    public static RenderTarget now;

    public static RenderTarget instead(RenderTarget main) { return now != null && OwnPanorama.taking() ? now : main; }
}
