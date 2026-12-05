package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.module.mods.WeatherChanger;
import net.evadeclient.util.Guard;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Weather Changer: the client world reports the chosen weather only to the code that draws it (GameRendererMixin
 * marks those spans), so gameplay checks such as Riptide's "is it raining on me" keep the server's real weather.
 */
@Mixin(Level.class)
public abstract class WorldWeatherMixin {
    @ModifyReturnValue(method = "getRainLevel", at = @At("RETURN"))
    private float evade$rain(float value) {
        return Guard.getFloat(WeatherChanger.class, "rain", () -> WeatherChanger.rain((Level) (Object) this, value), value);
    }

    @ModifyReturnValue(method = "getThunderLevel", at = @At("RETURN"))
    private float evade$thunder(float value) {
        return Guard.getFloat(WeatherChanger.class, "thunder", () -> WeatherChanger.thunder((Level) (Object) this, value), value);
    }
}
