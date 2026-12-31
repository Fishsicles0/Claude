package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;

/** Nothing to do here: this version keeps one picture per texture and fills it again when packs reload. */
@Mixin(net.minecraft.client.renderer.texture.TextureAtlas.class)
public abstract class ReloadedTextureMixin {}
