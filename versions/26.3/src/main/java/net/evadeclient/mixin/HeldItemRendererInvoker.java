package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla's eat/drink pose, for the 1.7 swing while eating (26.x signature). */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public interface HeldItemRendererInvoker {
    @Invoker("applyEatTransform")
    void evade$applyEatOrDrink(PoseStack poseStack, float partialTicks, HumanoidArm arm, float useItemRemainingTicks, int useDuration);
}
