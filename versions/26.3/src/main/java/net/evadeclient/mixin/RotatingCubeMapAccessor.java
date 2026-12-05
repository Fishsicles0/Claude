package net.evadeclient.mixin;

import net.minecraft.client.renderer.Panorama;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The Title Screen's parallax panorama keeps the game's panorama turn in step, so it doesn't jump when another menu
 * takes over. 26.x: the cube map belongs to the GUI renderer, the panorama only keeps the turn.
 */
@Mixin(Panorama.class)
public interface RotatingCubeMapAccessor {
    /** The panorama's turn in degrees. */
    @Accessor("spin")
    float evade$turn();

    @Accessor("spin")
    void evade$setTurn(float turn);
}
