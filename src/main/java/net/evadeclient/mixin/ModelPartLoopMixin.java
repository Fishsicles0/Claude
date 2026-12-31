package net.evadeclient.mixin;

import net.evadeclient.module.mods.Performance;
import net.evadeclient.util.PartIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Performance: every model part of every entity walks its cubes and its child parts with a fresh iterator each frame,
 * a steady trickle of garbage in a crowd. On the render thread each part reuses one iterator over an array of its
 * cubes and one over its children instead. The arrays are rebuilt if a list changes size, and a part already being
 * walked (or any other thread) gets the normal iterator.
 */
// priority 500: another mod that takes over the same call wins, instead of failing to start.
@Mixin(value = ModelPart.class, priority = 500)
public abstract class ModelPartLoopMixin {
    @Shadow @Final private List<ModelPart.Cube> cubes;
    @Shadow @Final private Map<String, ModelPart> children;

    @Unique private PartIterator evade$cubeIt, evade$childIt;

    @Redirect(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Collection;iterator()Ljava/util/Iterator;"), require = 0)
    private Iterator<?> evade$children(Collection<?> values) {
        if (!evade$reuse()) return values.iterator();
        PartIterator it = evade$childIt;
        if (it == null) it = evade$childIt = new PartIterator();
        return it.busy() ? values.iterator() : it.start(values, children);
    }

    @Redirect(method = "compile", at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"), require = 0)
    private Iterator<?> evade$cubes(List<?> list) {
        if (!evade$reuse()) return list.iterator();
        PartIterator it = evade$cubeIt;
        if (it == null) it = evade$cubeIt = new PartIterator();
        return it.busy() ? list.iterator() : it.start(list, list);
    }

    @Unique
    private static boolean evade$reuse() {
        if (Performance.active() == null) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.isSameThread();
    }
}
