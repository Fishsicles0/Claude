package net.evadeclient.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** How long a swing lasts with Haste and Mining Fatigue applied (26.x: per swing animation). */
@Mixin(LivingEntity.class)
public interface LivingEntitySwingInvoker {
    @Invoker("getModifiedSwingDuration")
    int evade$swingDuration(SwingAnimation animation);
}
