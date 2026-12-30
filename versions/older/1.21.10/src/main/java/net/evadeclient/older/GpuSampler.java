package net.evadeclient.older;

import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;

/**
 * How a texture is read. Minecraft 1.21.11 passes this next to the texture; in older versions it is a property of the
 * texture itself, so this sets it there ({@link Samplers}).
 */
public record GpuSampler(AddressMode u, AddressMode v, FilterMode min, FilterMode mag, boolean mipmaps) {
    public void applyTo(GpuTexture texture) {
        texture.setAddressMode(u, v);
        texture.setTextureFilter(min, mag, mipmaps);
    }
}
