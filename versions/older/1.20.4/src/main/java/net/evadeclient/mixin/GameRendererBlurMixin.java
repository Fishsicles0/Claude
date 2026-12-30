package net.evadeclient.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

/** Nothing to hook here: this version has no menu blur, so {@link net.evadeclient.older.MenuBlurFx} reads the strength itself. */
@Mixin(GameRenderer.class)
public abstract class GameRendererBlurMixin {}
