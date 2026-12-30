package net.evadeclient.mixin;

import net.minecraft.client.gui.screens.FaviconTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether a server icon was already thrown away (its screen closed while the picture was still loading). */
@Mixin(FaviconTexture.class)
public interface FaviconClosedAccessor {
    @Accessor("closed") boolean evade$closed();
}
