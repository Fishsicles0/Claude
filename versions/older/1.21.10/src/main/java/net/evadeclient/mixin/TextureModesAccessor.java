package net.evadeclient.mixin;

import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How a texture is read right now, so a full-screen pass can put the game's own settings back (ScreenPass). */
@Mixin(GpuTexture.class)
public interface TextureModesAccessor {
    @Accessor("addressModeU") AddressMode evade$addressU();
    @Accessor("addressModeV") AddressMode evade$addressV();
    @Accessor("minFilter") FilterMode evade$min();
    @Accessor("magFilter") FilterMode evade$mag();
    @Accessor("useMipmaps") boolean evade$mipmaps();
}
