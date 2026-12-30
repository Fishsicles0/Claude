package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.evadeclient.module.mods.Performance;
import net.evadeclient.module.visuals.ItemPhysics;
import net.evadeclient.older.state.ItemEntityRenderState;
import net.evadeclient.older.state.States;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

/**
 * Item Physics' drawing of dropped items, and Performance's "one item per stack".
 *
 * Only the item model itself is re-posed: vanilla's render(...) still runs from start to end (push, the item, pop,
 * then name tag and leash through EntityRenderer.render), so labels and other mods' hooks keep working.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ItemEntityRendererMixin {
    /** How far vanilla scatters the copies of a block-like stack, each way on every axis. */
    @Unique private static final float SCATTER = 0.15f;
    /** Gap between a flat item and the ground, so it doesn't flicker into the block below. */
    @Unique private static final float GROUND_GAP = 0.02f;

    @Shadow @Final private RandomSource random;

    /** Scratch rotation (render thread only). */
    @Unique private final ItemEntityRenderState evade$state = new ItemEntityRenderState();
    @Unique private final Quaternionf evade$rotation = new Quaternionf();

    /**
     * Item Physics: the item model is drawn in our pose instead of vanilla's bobbing, spinning one. Vanilla pushed a
     * matrix and moved it before this call; going back one level and pushing again gives a clean copy of the
     * entity's own frame (vanilla's pop right after still matches).
     */
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemEntityRenderer;renderMultipleFromCount(Lnet/minecraft/client/renderer/entity/ItemRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/resources/model/BakedModel;ZLnet/minecraft/util/RandomSource;)V"))
    private void evade$physics(ItemRenderer items, PoseStack matrices, MultiBufferSource queue, int light, ItemStack stack, BakedModel model, boolean solid,
                               RandomSource rng, Operation<Void> original, @Local(argsOnly = true) ItemEntity entity,
                               @Local(argsOnly = true, ordinal = 1) float tickDelta) {
        ItemPhysics physics = ItemPhysics.active();
        if (physics == null) {
            original.call(items, matrices, queue, light, stack, model, solid, rng);
            return;
        }
        ItemEntityRenderState state = evade$state;
        States.entity(entity, state, tickDelta);
        state.item = stack;
        state.bobOffset = entity.bobOffs;
        state.seed = ItemEntityRenderer.getSeedForItemStack(stack);
        state.count = evade$copies(stack.getCount());
        state.evade$setItemMotion(null);
        ItemPhysics.update(entity, state, tickDelta);
        AABB box = net.evadeclient.older.Items.box(stack);
        matrices.popPose();
        matrices.pushPose();

        ItemPhysics.Motion motion = state.evade$itemMotion() instanceof ItemPhysics.Motion m ? m : null;
        float size = physics.size();
        float yaw = physics.yaw(state);
        int copies = Math.max(1, state.count);
        float thickness = (float) box.getZsize();
        boolean flat = thickness <= ItemPhysics.FLAT_MAX_THICKNESS;

        // Half extents of the model in its resting frame (where the tumble and the yaw apply). A flat item lies down:
        // its pile of copies (vanilla stacks them along Z, centred, 1.5 thicknesses apart) becomes its height.
        float hx = (float) box.getXsize() / 2f, hy, hz;
        float base;
        if (flat) {
            hy = thickness * 1.5f * (copies - 1) / 2f + thickness / 2f;
            hz = (float) box.getYsize() / 2f;
            base = GROUND_GAP;
        } else {
            hy = (float) box.getYsize() / 2f;
            hz = thickness / 2f;
            base = -lowestCopyOffset(state.seed, copies);
        }

        // Lift the model so its lowest point (as it is turned right now) rests on the ground, scaled with it.
        Quaternionf full = evade$rotation.rotationY(yaw);
        boolean tumbling = motion != null && Math.abs(motion.orientation.w) < 0.9999999f;
        if (tumbling) full.premul(motion.orientation);
        matrices.translate(0f, (base + verticalHalfExtent(full, hx, hy, hz)) * size, 0f);

        if (motion != null && motion.floating) {
            float t = state.ageInTicks, off = state.bobOffset;
            matrices.translate(0f, Mth.sin(t / 10f + off) * 0.04f, 0f);
            matrices.mulPose(Axis.YP.rotationDegrees(Mth.sin(t / 40f + off) * 10f));
            matrices.mulPose(Axis.ZP.rotationDegrees(Mth.sin(t / 30f) * 6f));
        }
        if (tumbling) matrices.mulPose(motion.orientation);
        matrices.mulPose(Axis.YP.rotation(yaw));
        matrices.scale(size, size, size);
        if (flat) matrices.mulPose(Axis.XP.rotationDegrees(90));
        // Turn about the model's centre (the ground pose sits a flat item 1/8 block up, which lying down is sideways).
        matrices.translate(-(float) ((box.minX + box.maxX) / 2), -(float) ((box.minY + box.maxY) / 2), -(float) ((box.minZ + box.maxZ) / 2));
        original.call(items, matrices, queue, light, stack, model, solid, rng);
    }

    /** Half the height of a box with these half extents, turned by {@code q} (unit): row Y of its rotation matrix. */
    @Unique
    private static float verticalHalfExtent(Quaternionf q, float hx, float hy, float hz) {
        float r10 = 2f * (q.x * q.y + q.w * q.z);
        float r11 = 1f - 2f * (q.x * q.x + q.z * q.z);
        float r12 = 2f * (q.y * q.z - q.w * q.x);
        return Math.abs(r10) * hx + Math.abs(r11) * hy + Math.abs(r12) * hz;
    }

    /**
     * How far below the first copy vanilla will scatter the lowest extra copy of a block-like stack (0 or negative).
     * Replays vanilla's random offsets: ItemEntityRenderer.render re-seeds with the same seed before drawing.
     */
    @Unique
    private float lowestCopyOffset(long seed, int copies) {
        if (copies <= 1) return 0;
        random.setSeed(seed);
        float lowest = 0;
        for (int i = 1; i < copies; i++) {
            random.nextFloat();
            float dy = (random.nextFloat() * 2.0f - 1.0f) * SCATTER;
            random.nextFloat();
            lowest = Math.min(lowest, dy);
        }
        return lowest;
    }

    /** How many copies the game draws for a stack of this size. */
    @Unique
    private static int evade$copies(int stack) {
        Performance p = Performance.active();
        return p != null && p.singleItems.get() || stack <= 1 ? 1 : stack <= 16 ? 2 : stack <= 32 ? 3 : stack <= 48 ? 4 : 5;
    }

    /** Performance: draw one item for a dropped stack instead of a pile of copies. */
    @ModifyExpressionValue(method = "renderMultipleFromCount(Lnet/minecraft/client/renderer/entity/ItemRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/resources/model/BakedModel;ZLnet/minecraft/util/RandomSource;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/ItemEntityRenderer;getRenderedAmount(I)I"))
    private static int evade$singleItem(int copies) {
        Performance p = Performance.active();
        return p != null && p.singleItems.get() ? 1 : copies;
    }
}
