package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.evadeclient.util.Fast;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Sodium asks for the thread's scratch memory again for every face of every held item: the render thread's is kept. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.immediate.model.BakedModelEncoder", remap = false)
public abstract class SodiumItemStackMixin {
    @WrapOperation(method = "writeQuadVertices", at = @At(value = "INVOKE", target = "Lorg/lwjgl/system/MemoryStack;stackPush()Lorg/lwjgl/system/MemoryStack;"), require = 0)
    private static MemoryStack evade$scratch(Operation<MemoryStack> original) {
        MemoryStack s = Fast.scratch();
        return s != null ? s.push() : original.call();
    }
}
