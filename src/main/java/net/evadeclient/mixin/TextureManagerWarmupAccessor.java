package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/** Texture warm-up: whether a texture is loaded already, without loading it. */
@Mixin(TextureManager.class)
public interface TextureManagerWarmupAccessor {
    @Accessor("byPath")
    Map<Identifier, AbstractTexture> evade$textures();
}
