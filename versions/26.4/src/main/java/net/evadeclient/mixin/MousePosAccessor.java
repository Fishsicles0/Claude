package net.evadeclient.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The mouse position in window pixels (26.4 only gives it scaled). */
@Mixin(MouseHandler.class)
public interface MousePosAccessor {
    @Accessor("xpos") double evade$xpos();
    @Accessor("ypos") double evade$ypos();
}
