package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/** Texture warm-up: whether a texture is known already, without loading it (its entries are private in 26.4). */
@Mixin(TextureManager.class)
public interface TextureManagerWarmupAccessor {
    @Accessor("byPath")
    Map<Identifier, ?> evade$textures();
}
