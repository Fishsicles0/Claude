package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.module.mods.WeatherChanger;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 
 * Weather Changer's precipitation type and rain volume. Whether rain or snow falls on a column is asked for drawing it
 * and for splashes and rain sounds; nothing here plays by the server's rules. Dry biomes stay dry.
  */
@Mixin(LevelRenderer.class)
public abstract class WeatherChangerRenderingMixin {
    @ModifyExpressionValue(method = {"renderSnowAndRain", "tickRain"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation evade$precipitation(Biome.Precipitation original) {
        return Guard.get(WeatherChanger.class, "precipitation", () -> WeatherChanger.precipitation(Minecraft.getInstance().level, original), original);
    }

    /** Rain Volume: both rain sounds (on you, and on a roof above you) are scaled, and not played at all at 0%. */
    @WrapOperation(method = "tickRain", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;playLocalSound(Lnet/minecraft/core/BlockPos;Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V"))
    private void evade$rainVolume(ClientLevel world, BlockPos pos, SoundEvent sound, SoundSource category, float volume,
                                  float pitch, boolean useDistance, Operation<Void> original) {
        float v = WeatherChanger.rainVolume(volume);
        if (v > 0f) original.call(world, pos, sound, category, v, pitch, useDistance);
    }
}
