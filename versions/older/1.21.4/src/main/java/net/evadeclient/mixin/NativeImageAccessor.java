package net.evadeclient.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a picture's pixels are in memory (newer versions have a getter for it). */
@Mixin(NativeImage.class)
public interface NativeImageAccessor {
    @Accessor("pixels") long evade$pixels();
}
