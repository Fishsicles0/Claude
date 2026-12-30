package net.evadeclient.render.tex;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * An image that lives in memory and on the graphics card. Minecraft had this class until 26.4, which only keeps
 * handles; Evade's textures (icons, skins, maps, animated cosmetics) still need the pixels, so 26.4 gets this copy
 * with the same methods.
 */
public class DynamicTexture implements TextureHandle, AutoCloseable {
    protected GpuTexture texture;
    protected GpuTextureView textureView;
    protected GpuSampler sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
    private NativeImage pixels;

    /** Uploads {@code image} now and keeps it: closing this closes the image. */
    public DynamicTexture(Supplier<String> label, NativeImage image) {
        pixels = image;
        create(label);
        upload();
    }

    /** An empty image of this size, uploaded at the first {@link #upload()}. */
    public DynamicTexture(Supplier<String> label, int width, int height, boolean zero) {
        pixels = new NativeImage(width, height, zero);
        create(label);
    }

    private void create(Supplier<String> label) {
        var device = RenderSystem.getDevice();
        texture = device.createTexture(label, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, pixels.getWidth(), pixels.getHeight(), 1, 1);
        textureView = device.createTextureView(texture);
    }

    public void upload() {
        if (pixels != null && texture != null) pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture);
    }

    public NativeImage getPixels() { return pixels; }

    public void setPixels(NativeImage image) {
        if (pixels != null && pixels != image) pixels.close();
        pixels = image;
    }

    public GpuTexture getTexture() { return texture; }
    public GpuTextureView getTextureView() { return textureView; }
    @Override public GpuTextureView textureView() { return textureView; }
    @Override public GpuSampler sampler() { return sampler; }

    @Override public void close() {
        if (pixels != null) { pixels.close(); pixels = null; }
        if (textureView != null) { textureView.close(); textureView = null; }
        if (texture != null) { texture.close(); texture = null; }
    }

    /** Puts {@code tex} under {@code id}. As before 26.4, releasing or replacing the id closes it; a reload keeps it. */
    public static void register(TextureManager manager, Identifier id, DynamicTexture tex) {
        manager.registerProvider(id, new Provider(tex));
    }

    /** What is registered under {@code id}. */
    public static TextureHandle of(TextureManager manager, Identifier id) { return manager.getTexture(id); }

    /**
     * The game releases a texture both when its id goes away and in the middle of a resource reload (just before it
     * makes the texture again). Only between {@link #prepareState} and the end of that remake is it a reload.
     */
    private static final class Provider implements TextureProvider<State, DynamicTexture> {
        private final DynamicTexture tex;
        private volatile State loading;

        Provider(DynamicTexture tex) { this.tex = tex; }

        @Override public State prepareState(ResourceManager resources, Identifier id) { return loading = new State(this); }
        @Override public State missingState() { return loading = new State(this); }
        @Override public DynamicTexture createTexture(State state, Identifier id) { return tex; }
        @Override public void dumpContents(Identifier id, Path dir, DynamicTexture t) {}
        @Override public void releaseTexture(DynamicTexture t) { if (loading == null) t.close(); }
    }

    private record State(Provider provider) implements TextureProvider.IntermediaryResources {
        @Override public void close() { if (provider.loading == this) provider.loading = null; }
    }
}
