package net.evadeclient.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.BitSet;
import net.minecraft.client.gui.components.toasts.ToastManager;

/** Which of the five 32 px toast slots in the top-right corner are taken, so Evade's corner HUD can make room. */
@Mixin(ToastManager.class)
public interface ToastManagerAccessor {
    @Accessor("occupiedSlots")
    BitSet evade$occupiedSpaces();
}
