package net.evadeclient.older;

import com.mojang.blaze3d.textures.GpuTexture;

/** The textures one GUI element reads ("Sampler0", "Sampler1"), as 1.21.6 and newer describe them. */
public record TextureSetup(GpuTexture first, GpuTexture second) {
    private static final TextureSetup NONE = new TextureSetup(null, null);

    public static TextureSetup noTexture() { return NONE; }
    public static TextureSetup singleTexture(GpuTexture t) { return new TextureSetup(t, null); }
    public static TextureSetup doubleTexture(GpuTexture a, GpuTexture b) { return new TextureSetup(a, b); }
}
