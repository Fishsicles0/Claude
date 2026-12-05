package net.evadeclient.mixin;

import net.minecraft.client.renderer.CubeMap;
import net.minecraft.client.renderer.PanoramaRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The Title Screen's parallax panorama: it draws the game's own cube map at its own angle and keeps the game's
 * rotation in step, so the panorama doesn't jump when another menu (Options, Singleplayer) takes over.
 */
@Mixin(PanoramaRenderer.class)
public interface RotatingCubeMapAccessor {
    @Accessor("cubeMap")
    CubeMap evade$cubeMap();

    /** The panorama's turn in degrees (vanilla calls it pitch; it is the yaw). */
    @Accessor("spin")
    float evade$turn();

    @Accessor("spin")
    void evade$setTurn(float turn);
}
