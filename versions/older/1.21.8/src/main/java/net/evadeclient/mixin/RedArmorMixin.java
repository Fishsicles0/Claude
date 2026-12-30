package net.evadeclient.mixin;

import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.older.DrawnMob;
import net.evadeclient.util.Guard;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 1.7 Animations "Red Armour": worn armour gets the same red hurt overlay as the body under it while the wearer is
 * hurt. It reads only the hurt flash vanilla already shows on the body, so nothing new is revealed.
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class RedArmorMixin {
    private static final String RENDER_LAYERS = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/resources/ResourceLocation;)V";

    @ModifyArg(method = RENDER_LAYERS, index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private int evade$redArmor(int overlay) { return evade$hurt(overlay); }

    @ModifyArg(method = RENDER_LAYERS, index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
    private int evade$redTrim(int overlay) { return evade$hurt(overlay); }

    @Unique
    private static int evade$hurt(int overlay) {
        return Guard.getInt(OldAnimations.class, "red armor", () -> {
            if (!(DrawnMob.now instanceof LivingEntityRenderState s) || !s.hasRedOverlay) return overlay;
            if (OldAnimations.with(o -> o.redArmor) == null) return overlay;
            return OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(true));
        }, overlay);
    }
}
