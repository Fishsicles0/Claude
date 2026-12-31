package net.evadeclient.older;

/** One line box of the F3+B view and its colour. */
public record HitboxRenderState(double x0, double y0, double z0, double x1, double y1, double z1, float offsetX, float offsetY, float offsetZ,
                                float red, float green, float blue) {}
