package net.evadeclient.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Presses one key binding without touching the others on the same key (Voice Chat opens Simple Voice Chat's menu
 * this way). {@code KeyBinding.onKeyPressed(key)} would press every binding on that key.
 */
@Mixin(KeyMapping.class)
public interface KeyBindingAccessor {
    @Accessor("clickCount")
    int evade$getTimesPressed();

    @Accessor("clickCount")
    void evade$setTimesPressed(int timesPressed);
}
