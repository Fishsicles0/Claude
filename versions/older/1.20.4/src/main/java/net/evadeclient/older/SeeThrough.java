package net.evadeclient.older;

import com.mojang.blaze3d.vertex.VertexConsumer;

/** A model's faces at less than full opacity, which the game itself can't ask for here. */
public record SeeThrough(VertexConsumer to, float alpha) implements VertexConsumer {
    @Override public void vertex(float x, float y, float z, float r, float g, float b, float a, float u, float v, int overlay, int light, float nx, float ny, float nz) {
        to.vertex(x, y, z, r, g, b, a * alpha, u, v, overlay, light, nx, ny, nz);
    }

    @Override public VertexConsumer vertex(double x, double y, double z) { return to.vertex(x, y, z); }
    @Override public VertexConsumer color(int r, int g, int b, int a) { return to.color(r, g, b, Math.round(a * alpha)); }
    @Override public VertexConsumer uv(float u, float v) { return to.uv(u, v); }
    @Override public VertexConsumer overlayCoords(int u, int v) { return to.overlayCoords(u, v); }
    @Override public VertexConsumer uv2(int u, int v) { return to.uv2(u, v); }
    @Override public VertexConsumer normal(float x, float y, float z) { return to.normal(x, y, z); }
    @Override public void endVertex() { to.endVertex(); }
    @Override public void defaultColor(int r, int g, int b, int a) { to.defaultColor(r, g, b, a); }
    @Override public void unsetDefaultColor() { to.unsetDefaultColor(); }
}
