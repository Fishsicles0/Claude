package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.module.visuals.OldAnimations;
import net.evadeclient.util.Guard;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 1.7 Animations "Red Armour": worn armour gets the same red hurt overlay as the body under it while the wearer is
 * hurt (vanilla leaves armour untinted). It reads only the hurt flash vanilla already shows on the body, so nothing
 * new is revealed; Hit Color and Damage Tint recolour it with the body.
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class RedArmorMixin {
    @ModifyArg(method = "renderLayers(Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;II)V",
            at = @At(value = "INVOKE",
    //#if MC26
    //$$                 target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"),
    //$$         index = 5)
    //$$ private int evade$redArmor(Model<?> model, Object state, PoseStack matrices, RenderType layer, int light, int overlay,
    //$$                            int tint, net.minecraft.client.renderer.texture.UvMapping uv, int outline) {
    //#else
                    target = "Lnet/minecraft/client/renderer/OrderedSubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;ILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"),
            index = 5)
    private int evade$redArmor(Model<?> model, Object state, PoseStack matrices, RenderType layer, int light, int overlay,
                               int tint, TextureAtlasSprite sprite, int outline, ModelFeatureRenderer.CrumblingOverlay crumbling) {
    //#endif
        return Guard.getInt(OldAnimations.class, "red armor", () -> {
            if (!(state instanceof LivingEntityRenderState s) || !s.hasRedOverlay) return overlay;
            if (OldAnimations.with(o -> o.redArmor) == null) return overlay;
            return OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(true));
        }, overlay);
    }
}
